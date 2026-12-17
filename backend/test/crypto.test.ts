import { test } from "node:test";
import assert from "node:assert/strict";
import { signAccess, verifyAccess, type Env } from "../src/auth.ts";

async function env(): Promise<Env> {
  const kp = await crypto.subtle.generateKey({ name: "ECDSA", namedCurve: "P-256" }, true, ["sign", "verify"]);
  return { DB: null as never, GOOGLE_CLIENT_IDS: "", JWT_PRIVATE_JWK: JSON.stringify(await crypto.subtle.exportKey("jwk", kp.privateKey)) };
}

test("access token round trip, expiry and tamper detection", async () => {
  const e = await env();
  const t = await signAccess(e, { sub: "u1", did: "d1", sid: "s1" }, Date.now());
  assert.equal((await verifyAccess(e, t)).sub, "u1");
  await assert.rejects(verifyAccess(e, t, Date.now() + 16 * 60 * 1000), /token_expired/);
  const parts = t.split(".");
  const forged = `${parts[0]}.${Buffer.from(JSON.stringify({ sub: "u2", did: "d1", sid: "s1", iss: "darknama", iat: 1, exp: 9999999999 })).toString("base64url")}.${parts[2]}`;
  await assert.rejects(verifyAccess(e, forged), /bad_token/);
});
