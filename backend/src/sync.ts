import { HttpError } from "./util.ts";
import { parseHlc } from "./hlc.ts";
import { merge, policyFor, type SyncRecord } from "./merge.ts";
import type { Auth, Env } from "./auth.ts";

const MAX_OPS = 100, MAX_CHANGES = 200, MAX_PAYLOAD = 4096, MAX_FUTURE_MS = 10 * 60 * 1000, READ_CHUNK = 30;
export const PROTOCOL_VERSION = 1;

type Op = { op_seq: number; module: string; kind: string; entity_id: string; hlc: string; deleted?: boolean; payload_version?: number; payload?: string | null };
type Row = { module: string; kind: string; entity_id: string; hlc: string; deleted: number; payload_version: number; payload: string | null; seq: number; device_id: string };

export async function sync(env: Env, auth: Auth, body: { device_id?: string; protocol_version?: number; cursor?: string | number; ops?: Op[] }) {
  if (body.device_id !== auth.deviceId) throw new HttpError(403, "device_mismatch");
  if (body.protocol_version !== PROTOCOL_VERSION) throw new HttpError(426, "protocol_version");
  const ops = body.ops ?? [];
  if (ops.length > MAX_OPS) throw new HttpError(413, "too_many_ops");
  const cursor = Number(body.cursor ?? 0);
  if (!Number.isFinite(cursor) || cursor < 0) throw new HttpError(400, "bad_cursor");
  const now = Date.now();
  const db = env.DB;

  const dev = await db.prepare("SELECT last_op_seq FROM devices WHERE user_id=? AND id=?").bind(auth.userId, auth.deviceId).first<{ last_op_seq: number }>();
  if (!dev) throw new HttpError(403, "unknown_device");
  let lastSeq = dev.last_op_seq;

  const applied: number[] = [];
  const rejected: { op_seq: number; reason: string }[] = [];
  const todo: Op[] = [];
  for (const op of [...ops].sort((a, b) => a.op_seq - b.op_seq)) {
    const h = typeof op.hlc === "string" ? parseHlc(op.hlc) : null;
    if (!Number.isInteger(op.op_seq)) { rejected.push({ op_seq: op.op_seq, reason: "bad_op" }); continue; }
    if (op.op_seq <= lastSeq) { applied.push(op.op_seq); continue; }       // replay of an op we already took
    if (!policyFor(op.module, op.kind)) rejected.push({ op_seq: op.op_seq, reason: "unknown_kind" });
    else if (!h || !op.entity_id || op.entity_id.length > 200) rejected.push({ op_seq: op.op_seq, reason: "bad_op" });
    else if (h.wallMs > now + MAX_FUTURE_MS) rejected.push({ op_seq: op.op_seq, reason: "clock_skew" });
    else if ((op.payload ?? "").length > MAX_PAYLOAD) rejected.push({ op_seq: op.op_seq, reason: "payload_too_large" });
    else todo.push(op);
  }

  // Read the current server rows for the touched entities (chunked to stay under D1's bound-parameter limit).
  const current = new Map<string, SyncRecord & { module: string; kind: string; entity_id: string }>();
  const key = (m: string, k: string, e: string) => `${m}\u0000${k}\u0000${e}`;
  for (let i = 0; i < todo.length; i += READ_CHUNK) {
    const chunk = todo.slice(i, i + READ_CHUNK);
    const where = chunk.map(() => "(module=? AND kind=? AND entity_id=?)").join(" OR ");
    const rs = await db.prepare(`SELECT module, kind, entity_id, hlc, deleted, payload FROM entities WHERE user_id=? AND (${where})`)
      .bind(auth.userId, ...chunk.flatMap((o) => [o.module, o.kind, o.entity_id])).all<Row>();
    for (const r of rs.results) current.set(key(r.module, r.kind, r.entity_id), { module: r.module, kind: r.kind, entity_id: r.entity_id, hlc: r.hlc, deleted: !!r.deleted, payload: r.payload });
  }

  const winners: Op[] = [];
  for (const op of todo) {
    const k = key(op.module, op.kind, op.entity_id);
    const incoming: SyncRecord = { hlc: op.hlc, deleted: !!op.deleted, payload: op.deleted ? null : op.payload ?? null };
    const local = current.get(k) ?? null;
    const result = merge(policyFor(op.module, op.kind)!, local, incoming);
    applied.push(op.op_seq);
    if (result === incoming && !(local && local.hlc === incoming.hlc)) {
      current.set(k, { module: op.module, kind: op.kind, entity_id: op.entity_id, ...incoming });
      winners.push(op);
    }
  }

  if (winners.length) {
    const r = await db.prepare("UPDATE user_counters SET seq = seq + ? WHERE user_id=? RETURNING seq").bind(winners.length, auth.userId).first<{ seq: number }>();
    if (!r) throw new HttpError(500, "counter_missing");
    const first = r.seq - winners.length + 1;
    const writes = winners.map((op, i) =>
      db.prepare(
        "INSERT INTO entities (user_id, module, kind, entity_id, seq, hlc, device_id, deleted, payload_version, payload) VALUES (?,?,?,?,?,?,?,?,?,?) " +
        "ON CONFLICT(user_id,module,kind,entity_id) DO UPDATE SET seq=excluded.seq, hlc=excluded.hlc, device_id=excluded.device_id, " +
        "deleted=excluded.deleted, payload_version=excluded.payload_version, payload=excluded.payload")
        .bind(auth.userId, op.module, op.kind, op.entity_id, first + i, op.hlc, auth.deviceId, op.deleted ? 1 : 0, op.payload_version ?? 1, op.deleted ? null : op.payload ?? null));
    await db.batch(writes);
  }
  const maxApplied = [...applied, ...rejected.map((r) => r.op_seq)].reduce((a, b) => Math.max(a, b), lastSeq);
  await db.prepare("UPDATE devices SET last_op_seq=?, last_seen_at=? WHERE user_id=? AND id=?").bind(maxApplied, now, auth.userId, auth.deviceId).run();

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
