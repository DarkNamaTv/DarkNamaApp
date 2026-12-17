import { test } from "node:test";
import assert from "node:assert/strict";
import { refresh, type Env } from "../src/auth.ts";

test("a refresh-token compare-and-set race revokes its entire token family", async () => {
  let familyRevoked = false;
  const database = {
    prepare(sql: string) {
      let params: unknown[] = [];
      return {
        bind(...values: unknown[]) {
          params = values;
          return this;
        },
        async first() {
          assert.match(sql, /SELECT id, family_id, user_id, device_id/);
          return {
            id: "session-old",
            family_id: "family-1",
            user_id: "user-1",
            device_id: "device-1",
            expires_at: Date.now() + 60_000,
            used_at: null,
            revoked_at: null,
          };
        },
        async run() {
          if (sql.includes("SET used_at")) return { meta: { changes: 0 } };
          if (sql.includes("SET revoked_at")) {
            assert.deepEqual(params[1], "family-1");
            familyRevoked = true;
            return { meta: { changes: 2 } };
          }
          throw new Error(`Unexpected SQL in refresh race test: ${sql}`);
        },
      };
    },
  };
  const env = { DB: database as never, GOOGLE_CLIENT_IDS: "", JWT_PRIVATE_JWK: "" } satisfies Env;

  await assert.rejects(refresh(env, { refresh_token: "raced-token" }), /refresh_reuse/);
  assert.equal(familyRevoked, true);
});

test("a successful refresh cannot insert a successor after a replay revoked its family", async () => {
  let familyRevoked = false;
  const database = {
    prepare(sql: string) {
      return {
        bind() {
          return this;
        },
        async first() {
          return {
            id: "session-old",
            family_id: "family-1",
            user_id: "user-1",
            device_id: "device-1",
            expires_at: Date.now() + 60_000,
            used_at: null,
            revoked_at: null,
          };
        },
        async run() {
          if (sql.includes("SET used_at")) {
            familyRevoked = true;
            return { meta: { changes: 1 } };
          }
          if (sql.includes("INSERT INTO sessions")) {
            assert.match(sql, /NOT EXISTS \(SELECT 1 FROM sessions WHERE family_id=\? AND revoked_at IS NOT NULL\)/);
            return { meta: { changes: familyRevoked ? 0 : 1 } };
          }
          if (sql.includes("SET revoked_at")) {
            familyRevoked = true;
            return { meta: { changes: 1 } };
          }
          throw new Error(`Unexpected SQL in refresh race test: ${sql}`);
        },
      };
    },
  };
  const env = { DB: database as never, GOOGLE_CLIENT_IDS: "", JWT_PRIVATE_JWK: "" } satisfies Env;

  await assert.rejects(refresh(env, { refresh_token: "raced-token" }), /refresh_reuse/);
});
