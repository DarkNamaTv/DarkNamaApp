import test from "node:test";
import assert from "node:assert/strict";
import { purgeAccountData } from "../src/index.ts";

test("account deletion purges dependent data before identity and user rows", async () => {
  const calls: Array<{ sql: string; values: unknown[] }> = [];
  let batchStatements: typeof calls = [];
  const db = {
    prepare(sql: string) {
      return {
        bind(...values: unknown[]) {
          const statement = { sql, values };
          calls.push(statement);
          return statement;
        },
      };
    },
    async batch(statements: typeof calls) {
      batchStatements = statements;
      return [];
    },
  };

  await purgeAccountData({ DB: db as never }, "user-123");

  assert.equal(batchStatements.length, 9);
  assert.deepEqual(
    batchStatements.map(({ sql }) => sql.match(/DELETE FROM (\w+)/)?.[1]),
    ["entities", "sync_cursors", "sessions", "devices", "passkeys", "user_counters", "device_codes", "identities", "users"],
  );
  assert.ok(batchStatements.every(({ values }) => values[0] === "user-123"));
  assert.equal(calls.length, 9);
});
