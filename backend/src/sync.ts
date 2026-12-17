import { HttpError } from "./util.ts";
import { parseHlc } from "./hlc.ts";
import { policyFor } from "./merge.ts";
import type { Auth, Env } from "./auth.ts";

const MAX_OPS = 100, MAX_CHANGES = 200, MAX_PAYLOAD = 4096, MAX_FUTURE_MS = 10 * 60 * 1000;
const MAX_OPS_PER_TRANSACTION = 40;
export const PROTOCOL_VERSION = 1;

type Op = { op_seq: number; module: string; kind: string; entity_id: string; hlc: string; deleted?: boolean; payload_version?: number; payload?: string | null };
type Row = { module: string; kind: string; entity_id: string; hlc: string; deleted: number; payload_version: number; payload: string | null; seq: number; device_id: string };

function upsertWinnerPredicate(policy: NonNullable<ReturnType<typeof policyFor>>): string {
  if (policy === "ADD_WINS") {
    const concurrentToggle =
      "(excluded.deleted != entities.deleted AND substr(excluded.hlc,1,13)=substr(entities.hlc,1,13) " +
      "AND substr(excluded.hlc,20) != substr(entities.hlc,20))";
    return `((${concurrentToggle} AND excluded.deleted=0) OR (NOT ${concurrentToggle} AND excluded.hlc > entities.hlc))`;
  }
  if (policy === "APPEND_ONLY") return "excluded.hlc < entities.hlc";
  return "excluded.hlc > entities.hlc";
}

export function validateSyncOps(
  candidates: unknown[],
  lastSequence: number,
  now: number,
  deviceId: string,
): { ops: Op[]; applied: number[]; rejected: { op_seq: number; reason: string }[]; lastSequence: number } {
  let last = lastSequence;
  const ops: Op[] = [];
  const applied = new Set<number>();
  const rejected: { op_seq: number; reason: string }[] = [];
  const sorted = [...candidates].sort((a, b) =>
    Number((a as Op | null)?.op_seq) - Number((b as Op | null)?.op_seq));
  const seen = new Set<number>();

  for (const candidate of sorted) {
    const op = candidate as Op | null;
    if (!op || !Number.isSafeInteger(op.op_seq) || op.op_seq < 1) {
      rejected.push({ op_seq: Number.isSafeInteger(op?.op_seq) ? op!.op_seq : -1, reason: "bad_op" });
      break;
    }
    if (seen.has(op.op_seq)) {
      rejected.push({ op_seq: op.op_seq, reason: "duplicate_op" });
      break;
    }
    seen.add(op.op_seq);
    if (op.op_seq <= last) {
      applied.add(op.op_seq);
      continue;
    }
    if (op.op_seq !== last + 1) {
      rejected.push({ op_seq: op.op_seq, reason: "sequence_gap" });
      break;
    }
    const parsedHlc = typeof op.hlc === "string" ? parseHlc(op.hlc) : null;
    const valid =
      typeof op.module === "string" && op.module.length > 0 && op.module.length <= 64 &&
      typeof op.kind === "string" && op.kind.length > 0 && op.kind.length <= 64 &&
      typeof op.entity_id === "string" && op.entity_id.length > 0 && op.entity_id.length <= 200 &&
      parsedHlc !== null &&
      (op.deleted === undefined || typeof op.deleted === "boolean") &&
      (op.payload_version === undefined || (Number.isSafeInteger(op.payload_version) && op.payload_version > 0)) &&
      (op.payload === undefined || op.payload === null || typeof op.payload === "string") &&
      typeof (op.payload ?? "") === "string" && (op.payload ?? "").length <= MAX_PAYLOAD;
    if (!valid) {
      rejected.push({ op_seq: op.op_seq, reason: "bad_op" });
      break;
    }
    if (parsedHlc!.deviceId !== deviceId) {
      rejected.push({ op_seq: op.op_seq, reason: "device_mismatch" });
      break;
    }
    if (!policyFor(op.module, op.kind)) {
      rejected.push({ op_seq: op.op_seq, reason: "unknown_kind" });
      break;
    }
    if (parseHlc(op.hlc)!.wallMs > now + MAX_FUTURE_MS) {
      rejected.push({ op_seq: op.op_seq, reason: "clock_skew" });
      break;
    }
    ops.push(op);
    applied.add(op.op_seq);
    last = op.op_seq;
  }
  return { ops, applied: [...applied], rejected, lastSequence: last };
}

export async function sync(env: Env, auth: Auth, body: { device_id?: string; protocol_version?: number; cursor?: string | number; ops?: Op[] }) {
  if (body.device_id !== auth.deviceId) throw new HttpError(403, "device_mismatch");
  if (body.protocol_version !== PROTOCOL_VERSION) throw new HttpError(426, "protocol_version");
  const ops = body.ops ?? [];
  if (!Array.isArray(ops)) throw new HttpError(400, "bad_ops");
  if (ops.length > MAX_OPS) throw new HttpError(413, "too_many_ops");
  const cursor = Number(body.cursor ?? 0);
  if (!Number.isSafeInteger(cursor) || cursor < 0) throw new HttpError(400, "bad_cursor");
  const now = Date.now();
  const db = env.DB;

  const dev = await db.prepare("SELECT last_op_seq FROM devices WHERE user_id=? AND id=?").bind(auth.userId, auth.deviceId).first<{ last_op_seq: number }>();
  if (!dev) throw new HttpError(403, "unknown_device");
  const validated = validateSyncOps(ops, dev.last_op_seq, now, auth.deviceId);
  const todo = validated.ops;
  const applied = validated.applied;
  const rejected = validated.rejected;

  let expectedSequence = dev.last_op_seq;
  for (let offset = 0; offset < todo.length; offset += MAX_OPS_PER_TRANSACTION) {
    const chunk = todo.slice(offset, offset + MAX_OPS_PER_TRANSACTION);
    const finalSequence = chunk[chunk.length - 1].op_seq;
    const nonce = crypto.randomUUID();
    const statements = [
      db.prepare(
        "UPDATE devices SET last_op_seq=?, last_seen_at=?, sync_nonce=? WHERE user_id=? AND id=? AND last_op_seq=?")
        .bind(finalSequence, now, nonce, auth.userId, auth.deviceId, expectedSequence),
      db.prepare(
        "UPDATE user_counters SET seq=seq+? WHERE user_id=? AND EXISTS " +
        "(SELECT 1 FROM devices WHERE user_id=? AND id=? AND sync_nonce=?) RETURNING seq")
        .bind(chunk.length, auth.userId, auth.userId, auth.deviceId, nonce),
    ];
    for (const op of chunk) {
      const policy = policyFor(op.module, op.kind)!;
      const incomingDeleted = op.deleted ? 1 : 0;
      const incomingPayload = op.deleted ? null : op.payload ?? null;
      const wins = upsertWinnerPredicate(policy);
      statements.push(db.prepare(
        "INSERT INTO entities (user_id,module,kind,entity_id,seq,hlc,device_id,deleted,payload_version,payload) " +
        "SELECT ?,?,?,?,(SELECT seq-?+? FROM user_counters WHERE user_id=?),?,?,?,?,? WHERE EXISTS " +
        "(SELECT 1 FROM devices WHERE user_id=? AND id=? AND sync_nonce=?) " +
        "ON CONFLICT(user_id,module,kind,entity_id) DO UPDATE SET " +
        "seq=excluded.seq, hlc=excluded.hlc, device_id=excluded.device_id, deleted=excluded.deleted, " +
        "payload_version=excluded.payload_version, payload=excluded.payload " +
        `WHERE EXISTS (SELECT 1 FROM devices WHERE user_id=? AND id=? AND sync_nonce=?) AND ${wins}`)
        .bind(
          auth.userId, op.module, op.kind, op.entity_id, chunk.length, chunk.indexOf(op) + 1, auth.userId,
          op.hlc, auth.deviceId, incomingDeleted, op.payload_version ?? 1, incomingPayload,
          auth.userId, auth.deviceId, nonce,
          auth.userId, auth.deviceId, nonce,
        ));
    }
    const results = await db.batch(statements);
    if (results[0]?.meta?.changes !== 1) throw new HttpError(409, "sync_race");
    if (results[1]?.meta?.changes !== 1 || !Number.isSafeInteger(results[1]?.results?.[0]?.seq)) {
      throw new HttpError(500, "counter_missing");
    }
    expectedSequence = finalSequence;
  }
  await db.prepare("UPDATE devices SET last_seen_at=? WHERE user_id=? AND id=?")
    .bind(now, auth.userId, auth.deviceId).run();

  const rows = await db.prepare(
    "SELECT module, kind, entity_id, hlc, deleted, payload_version, payload, seq, device_id FROM entities WHERE user_id=? AND seq>? ORDER BY seq LIMIT ?")
    .bind(auth.userId, cursor, MAX_CHANGES + 1).all<Row>();
  const hasMore = rows.results.length > MAX_CHANGES;
  const page = rows.results.slice(0, MAX_CHANGES);
  const next = page.length ? page[page.length - 1].seq : cursor;
  return {
    applied, rejected,
    changes: page.map((r) => ({ module: r.module, kind: r.kind, entity_id: r.entity_id, hlc: r.hlc, deleted: !!r.deleted, payload_version: r.payload_version, payload: r.payload, device_id: r.device_id })),
    next_cursor: String(next), has_more: hasMore, server_time: now,
  };
}
