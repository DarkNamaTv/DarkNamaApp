import { test } from "node:test";
import assert from "node:assert/strict";
import { verifyGoogleAccessToken, type Env } from "../src/auth.ts";

const originalFetch = globalThis.fetch;
const env: Env = {
  DB: null as never,
  GOOGLE_CLIENT_IDS: "allowed-client",
  JWT_PRIVATE_JWK: "",
};

function installGoogleResponses(
  tokenInfo: Record<string, unknown>,
  profile: Record<string, unknown>,
  profileStatus = 200,
) {
  const seen: string[] = [];
  globalThis.fetch = async (input, init) => {
    const url = new URL(input instanceof Request ? input.url : input.toString());
    seen.push(url.toString());
    if (url.hostname === "oauth2.googleapis.com") {
      assert.equal(url.searchParams.get("access_token"), "google-access-token");
      return Response.json(tokenInfo);
    }
    assert.equal(url.pathname, "/oauth2/v3/userinfo");
    assert.equal(new Headers(init?.headers).get("authorization"), "Bearer google-access-token");
    return Response.json(profile, { status: profileStatus });
  };
  return seen;
}

test("Google device-flow access token is verified by Google and bound to the configured OAuth client", async () => {
  const seen = installGoogleResponses(
    { audience: "allowed-client", user_id: "google-sub", expires_in: "3400" },
    { sub: "google-sub", email: "person@example.com", email_verified: true, name: "Person" },
  );
  try {
    assert.deepEqual(await verifyGoogleAccessToken(env, "google-access-token"), {
      sub: "google-sub", email: "person@example.com", name: "Person",
    });
    assert.equal(seen.length, 2);
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("Google access token accepts modern azp claim when aud identifies a different resource", async () => {
  installGoogleResponses(
    { aud: "https://www.googleapis.com/", azp: "allowed-client", sub: "google-sub", expires_in: "3400" },
    { sub: "google-sub", email_verified: false },
  );
  try {
    assert.deepEqual(await verifyGoogleAccessToken(env, "google-access-token"), {
      sub: "google-sub", email: undefined, name: undefined,
    });
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("Google access token rejects an unapproved azp even when aud is present", async () => {
  installGoogleResponses(
    { aud: "allowed-client", azp: "other-client", sub: "google-sub", expires_in: "3400" },
    { sub: "google-sub" },
  );
  try {
    await assert.rejects(verifyGoogleAccessToken(env, "google-access-token"), /bad_audience/);
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("Google access token rejects wrong audience, expired token, and mismatched userinfo subject", async () => {
  let seen = installGoogleResponses(
    { audience: "other-client", user_id: "google-sub", expires_in: "3400" },
    { sub: "google-sub" },
  );
  try {
    await assert.rejects(verifyGoogleAccessToken(env, "google-access-token"), /bad_audience/);
    assert.equal(seen.length, 1);
  } finally {
    globalThis.fetch = originalFetch;
  }

  seen = installGoogleResponses(
    { audience: "allowed-client", user_id: "google-sub", expires_in: "0" },
    { sub: "google-sub" },
  );
  try {
    await assert.rejects(verifyGoogleAccessToken(env, "google-access-token"), /invalid_google_token/);
  } finally {
    globalThis.fetch = originalFetch;
  }

  installGoogleResponses(
    { audience: "allowed-client", user_id: "google-sub", expires_in: "3400" },
    { sub: "different-sub" },
  );
  try {
    await assert.rejects(verifyGoogleAccessToken(env, "google-access-token"), /google_subject_mismatch/);
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("Google access token rejects invalid input and Google verification outages distinctly", async () => {
  await assert.rejects(verifyGoogleAccessToken(env, ""), /bad_access_token/);

  globalThis.fetch = async () => new Response(null, { status: 503 });
  try {
    await assert.rejects(verifyGoogleAccessToken(env, "google-access-token"), /invalid_google_token/);
  } finally {
    globalThis.fetch = originalFetch;
  }

  globalThis.fetch = async () => { throw new Error("offline"); };
  try {
    await assert.rejects(verifyGoogleAccessToken(env, "google-access-token"), /google_unavailable/);
  } finally {
    globalThis.fetch = originalFetch;
  }
});
