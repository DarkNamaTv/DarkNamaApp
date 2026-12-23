import { test } from "node:test";
import assert from "node:assert/strict";
import { DatabaseSync } from "node:sqlite";
import { readFileSync } from "node:fs";
import { sync } from "../src/sync.ts";
import type { Auth, Env } from "../src/auth.ts";

function makeDatabase() {
  const raw = new DatabaseSync(":memory:");
  raw.exec(readFileSync(new URL("../migrations/0001_init.sql", import.meta.url), "utf8"));
  raw.exec(readFileSync(new URL("../migrations/0002_sync_request_nonce.sql", import.meta.url), "utf8"));
  raw.exec(`
    INSERT INTO users(id,created_at) VALUES ('user-1',1), ('user-2',1);
    INSERT INTO devices(user_id,id,created_at) VALUES
      ('user-1','device-a',1), ('user-1','device-b',1), ('user-2','device-c',1);
    INSERT INTO user_counters(user_id,seq) VALUES ('user-1',0), ('user-2',0);
  `);
  type BoundStatement = {
    queryText: string;
    parameters: unknown[];
    bind(...values: unknown[]): BoundStatement;
    first<T>(): Promise<T | null>;
    all<T>(): Promise<{ results: T[] }>;
    run(): Promise<{ meta: { changes: number } }>;
  };
  const database = {
    prepare(sql: string): BoundStatement {
      const statement: BoundStatement = {
        queryText: sql,
        parameters: [],
        bind(...values) {
          this.parameters = values;
          return this;
        },
        async first<T>() {
          return (raw.prepare(sql).get(...this.parameters) as T | undefined) ?? null;
        },
        async all<T>() {
          return { results: raw.prepare(sql).all(...this.parameters) as T[] };
        },
        async run() {
          const result = raw.prepare(sql).run(...this.parameters);
          return { meta: { changes: Number(result.changes) } };
        },
      };
      return statement;
    },
    async batch(statements: BoundStatement[]) {
      raw.exec("BEGIN IMMEDIATE");
      try {
        const results = statements.map((statement) => {
          if (statement.queryText.includes("RETURNING")) {
            const rows = raw.prepare(statement.queryText).all(...statement.parameters);
            const changes = Number(raw.prepare("SELECT changes() AS value").get()?.value ?? rows.length);
            return { results: rows, meta: { changes } };
          }
          const result = raw.prepare(statement.queryText).run(...statement.parameters);
          return { results: [], meta: { changes: Number(result.changes) } };
        });
        raw.exec("COMMIT");
        return results;
      } catch (error) {
        raw.exec("ROLLBACK");
        throw error;
      }
    },
  };
  return {
    raw: { rows: (sql: string) => raw.prepare(sql).all() },
    database,
  };
}

const auth = (deviceId: string, userId = "user-1"): Auth => ({ userId, deviceId, sessionId: `session-${deviceId}` });
const operation = (
  op_seq: number,
  deviceId: string,
  deleted = false,
  counter = 0,
  kind = "favorite",
  entityId = "movie:42",
) => ({
  op_seq,
  module: "video",
  kind,
  entity_id: entityId,
  hlc: `${String(Date.now()).padStart(13, "0")}-${String(counter).padStart(4, "0")}-${deviceId}`,
  deleted,
  payload_version: 1,
  payload: deleted ? null : JSON.stringify({ id: 42, type: "movie" }),
});

const body = (deviceId: string, ops: ReturnType<typeof operation>[]) => ({
  device_id: deviceId,
  protocol_version: 1,
  cursor: "0",
  ops,
});

test("same-device concurrent retries are serialized, idempotent, and safe to replay", async () => {
  const { database, raw } = makeDatabase();
  const request = body("device-a", [operation(1, "device-a")]);
  const results = await Promise.allSettled([
    sync({ DB: database as any } as Env, auth("device-a"), request),
    sync({ DB: database as any } as Env, auth("device-a"), request),
  ]);
  assert.equal(results.filter((item) => item.status === "fulfilled").length, 1);
  assert.equal(results.filter((item) => item.status === "rejected").length, 1);
  const retry = await sync({ DB: database as any } as Env, auth("device-a"), request);
  assert.deepEqual(retry.applied, [1]);
  assert.equal(raw.rows("SELECT * FROM entities").length, 1);
  assert.equal(raw.rows("SELECT seq FROM user_counters WHERE user_id='user-1'")[0].seq, 1);
});

test("cross-device concurrent tombstones resolve deterministically and same-device removal survives", async () => {
  const { database, raw } = makeDatabase();
  const wall = Date.now();
  const add = operation(1, "device-a", false, 0);
  const removeFromOtherDevice = {
    ...operation(1, "device-b", true, 1),
    hlc: `${String(wall).padStart(13, "0")}-0001-device-b`,
  };
  add.hlc = `${String(wall).padStart(13, "0")}-0000-device-a`;

  await Promise.all([
    sync({ DB: database as any } as Env, auth("device-a"), body("device-a", [add])),
    sync({ DB: database as any } as Env, auth("device-b"), body("device-b", [removeFromOtherDevice])),
  ]);
  assert.equal(raw.rows("SELECT deleted FROM entities")[0].deleted, 0);

  const sameDeviceRemoval = {
    ...operation(2, "device-a", true, 1),
    hlc: `${String(wall).padStart(13, "0")}-0001-device-a`,
  };
  await sync({ DB: database as any } as Env, auth("device-a"), body("device-a", [sameDeviceRemoval]));
  assert.equal(raw.rows("SELECT deleted FROM entities")[0].deleted, 1);
  assert.equal(raw.rows("SELECT count(*) AS count FROM entities")[0].count, 1);
});

test("out-of-order sequence gaps do not acknowledge or persist later operations", async () => {
  const { database, raw } = makeDatabase();
  const response = await sync(
    { DB: database as any } as Env,
    auth("device-a"),
    body("device-a", [operation(2, "device-a")]),
  );
  assert.deepEqual(response.applied, []);
  assert.deepEqual(response.rejected, [{ op_seq: 2, reason: "sequence_gap" }]);
  assert.equal(raw.rows("SELECT count(*) AS count FROM entities")[0].count, 0);
  assert.equal(raw.rows("SELECT last_op_seq FROM devices WHERE id='device-a'")[0].last_op_seq, 0);

  const recovered = await sync(
    { DB: database as any } as Env,
    auth("device-a"),
    body("device-a", [operation(2, "device-a", false, 1, "favorite", "movie:43"), operation(1, "device-a")]),
  );
  assert.deepEqual(recovered.applied, [1, 2]);
  assert.equal(raw.rows("SELECT last_op_seq FROM devices WHERE id='device-a'")[0].last_op_seq, 2);
  assert.equal(raw.rows("SELECT count(*) AS count FROM entities")[0].count, 2);
});

test("older progress arriving after newer progress cannot replace it", async () => {
  const { database, raw } = makeDatabase();
  const wall = Date.now();
  const newer = {
    ...operation(1, "device-a", false, 2, "progress"),
    hlc: `${String(wall).padStart(13, "0")}-0002-device-a`,
  };
  const older = {
    ...operation(1, "device-b", false, 1, "progress"),
    hlc: `${String(wall).padStart(13, "0")}-0001-device-b`,
  };
  await sync({ DB: database as any } as Env, auth("device-a"), body("device-a", [newer]));
  await sync({ DB: database as any } as Env, auth("device-b"), body("device-b", [older]));
  assert.equal(raw.rows("SELECT hlc FROM entities WHERE kind='progress'")[0].hlc, newer.hlc);
});

test("entity pulls and writes remain isolated by authenticated account", async () => {
  const { database, raw } = makeDatabase();
  await sync(
    { DB: database as any } as Env,
    auth("device-a", "user-1"),
    body("device-a", [operation(1, "device-a")]),
  );
  const secondAccount = {
    ...operation(1, "device-c"),
    hlc: `${String(Date.now()).padStart(13, "0")}-0000-device-c`,
  };
  const response = await sync(
    { DB: database as any } as Env,
    auth("device-c", "user-2"),
    body("device-c", [secondAccount]),
  );
  assert.equal(response.changes.length, 1);
  assert.equal(raw.rows("SELECT count(*) AS count FROM entities WHERE user_id='user-1'")[0].count, 1);
  assert.equal(raw.rows("SELECT count(*) AS count FROM entities WHERE user_id='user-2'")[0].count, 1);
});
