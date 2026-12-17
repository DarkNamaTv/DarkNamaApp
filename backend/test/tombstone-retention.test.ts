import { test } from "node:test";
import assert from "node:assert/strict";
import worker from "../src/index.ts";
import type { Env } from "../src/auth.ts";

test("scheduled cleanup retains sync tombstones for long-offline devices", async () => {
  const statements: string[] = [];
  const database = {
    prepare(sql: string) {
      return {
        bind() {
          return { sql };
        },
      };
    },
    async batch(batch: { sql: string }[]) {
      statements.push(...batch.map((statement) => statement.sql));
      return [];
    },
  };
  await worker.scheduled!(undefined, { DB: database as never } as Env);
  assert.equal(statements.some((sql) => /DELETE\s+FROM\s+entities/i.test(sql)), false);
  assert.equal(statements.some((sql) => /DELETE\s+FROM\s+sessions/i.test(sql)), true);
  assert.equal(statements.some((sql) => /DELETE\s+FROM\s+device_codes/i.test(sql)), true);
});
