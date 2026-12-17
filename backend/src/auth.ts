import { b64u, dec, enc, HttpError, randomToken, sha256Hex, unb64u } from "./util.ts";

export interface Env {
  DB: D1Database;
  JWT_PRIVATE_JWK: string;
  GOOGLE_CLIENT_IDS: string; // comma-separated OAuth client ids accepted as ID token audience
}

const ACCESS_TTL = 15 * 60;            // seconds
const REFRESH_TTL = 90 * 24 * 3600;    // seconds

type Claims = { sub: string; did: string; sid: string; iat: number; exp: number; iss: string };

async function signKey(env: Env) {
  return crypto.subtle.importKey("jwk", JSON.parse(env.JWT_PRIVATE_JWK), { name: "ECDSA", namedCurve: "P-256" }, false, ["sign"]);
}
async function verifyKey(env: Env) {
  const { d: _d, key_ops: _k, ...pub } = JSON.parse(env.JWT_PRIVATE_JWK);
  return crypto.subtle.importKey("jwk", pub, { name: "ECDSA", namedCurve: "P-256" }, false, ["verify"]);
}

export async function signAccess(env: Env, c: Omit<Claims, "iat" | "exp" | "iss">, now = Date.now()): Promise<string> {
  const iat = Math.floor(now / 1000);
  const claims: Claims = { ...c, iat, exp: iat + ACCESS_TTL, iss: "darknama" };
  const head = b64u(JSON.stringify({ alg: "ES256", typ: "JWT", kid: "k1" }));
  const body = b64u(JSON.stringify(claims));
  const sig = await crypto.subtle.sign({ name: "ECDSA", hash: "SHA-256" }, await signKey(env), enc.encode(`${head}.${body}`));
  return `${head}.${body}.${b64u(sig)}`;
}

export async function verifyAccess(env: Env, token: string, now = Date.now()): Promise<Claims> {
  const parts = token.split(".");
  if (parts.length !== 3) throw new HttpError(401, "bad_token");
  const ok = await crypto.subtle.verify({ name: "ECDSA", hash: "SHA-256" }, await verifyKey(env), unb64u(parts[2]), enc.encode(`${parts[0]}.${parts[1]}`));
  if (!ok) throw new HttpError(401, "bad_token");
  const c = JSON.parse(dec.decode(unb64u(parts[1]))) as Claims;
  if (c.iss !== "darknama" || c.exp * 1000 < now) throw new HttpError(401, "token_expired");
  return c;
}

export type Auth = { userId: string; deviceId: string; sessionId: string };

export async function requireAuth(env: Env, req: Request): Promise<Auth> {
  const h = req.headers.get("authorization") ?? "";
  if (!h.startsWith("Bearer ")) throw new HttpError(401, "missing_token");
  const c = await verifyAccess(env, h.slice(7));
  const s = await env.DB.prepare("SELECT revoked_at FROM sessions WHERE id = ? LIMIT 1").bind(c.sid).first<{ revoked_at: number | null }>();
  // Sessions are per refresh-token row; a revoked family stops its access tokens at the next check.
  if (!s || s.revoked_at) throw new HttpError(401, "session_revoked");
  const u = await env.DB.prepare("SELECT deleted_at FROM users WHERE id = ?").bind(c.sub).first<{ deleted_at: number | null }>();
  if (!u || u.deleted_at) throw new HttpError(401, "user_gone");
  return { userId: c.sub, deviceId: c.did, sessionId: c.sid };
}

type GoogleKey = JsonWebKey & { kid: string };

export async function verifyGoogleIdToken(env: Env, idToken: string, now = Date.now()): Promise<{ sub: string; email?: string; name?: string }> {
  const parts = idToken.split(".");
  if (parts.length !== 3) throw new HttpError(400, "bad_id_token");
  const head = JSON.parse(dec.decode(unb64u(parts[0]))) as { kid: string; alg: string };
  if (head.alg !== "RS256") throw new HttpError(400, "bad_id_token");
  const res = await fetch("https://www.googleapis.com/oauth2/v3/certs", { cf: { cacheTtl: 3600, cacheEverything: true } } as RequestInit);
  const keys = ((await res.json()) as { keys: GoogleKey[] }).keys;
  const jwk = keys.find((k) => k.kid === head.kid);
  if (!jwk) throw new HttpError(401, "unknown_key");
  const key = await crypto.subtle.importKey("jwk", jwk, { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["verify"]);
  const ok = await crypto.subtle.verify("RSASSA-PKCS1-v1_5", key, unb64u(parts[2]), enc.encode(`${parts[0]}.${parts[1]}`));
  if (!ok) throw new HttpError(401, "bad_signature");
  const c = JSON.parse(dec.decode(unb64u(parts[1]))) as { iss: string; aud: string; sub: string; exp: number; email?: string; email_verified?: boolean; name?: string };
  const allowed = env.GOOGLE_CLIENT_IDS.split(",").map((s) => s.trim()).filter(Boolean);
  if (!["https://accounts.google.com", "accounts.google.com"].includes(c.iss)) throw new HttpError(401, "bad_issuer");
  if (allowed.length === 0 || !allowed.includes(c.aud)) throw new HttpError(401, "bad_audience");
  if (c.exp * 1000 < now) throw new HttpError(401, "id_token_expired");
  return { sub: c.sub, email: c.email_verified ? c.email : undefined, name: c.name };
}

async function issueSession(env: Env, userId: string, deviceId: string, familyId?: string) {
  const refresh = randomToken(32);
  const sid = crypto.randomUUID();
  const now = Date.now();
  await env.DB.prepare("INSERT INTO sessions (id, family_id, user_id, device_id, refresh_hash, expires_at) VALUES (?,?,?,?,?,?)")
    .bind(sid, familyId ?? crypto.randomUUID(), userId, deviceId, await sha256Hex(refresh), now + REFRESH_TTL * 1000).run();
  return { access_token: await signAccess(env, { sub: userId, did: deviceId, sid }), refresh_token: refresh, expires_in: ACCESS_TTL };
}

export async function loginWithGoogle(env: Env, body: { id_token?: string; device_id?: string; device_name?: string; platform?: string }) {
  if (!body.id_token || !body.device_id || body.device_id.length > 64) throw new HttpError(400, "bad_request");
  const g = await verifyGoogleIdToken(env, body.id_token);
  const now = Date.now();
  let row = await env.DB.prepare("SELECT user_id FROM identities WHERE provider='google' AND subject=?").bind(g.sub).first<{ user_id: string }>();
  let userId = row?.user_id;
  if (!userId) {
    userId = crypto.randomUUID();
    await env.DB.batch([
      env.DB.prepare("INSERT INTO users (id, created_at, display_name) VALUES (?,?,?)").bind(userId, now, g.name ?? null),
      env.DB.prepare("INSERT INTO identities (provider, subject, user_id, email, created_at) VALUES ('google',?,?,?,?)").bind(g.sub, userId, g.email ?? null, now),
      env.DB.prepare("INSERT INTO user_counters (user_id, seq) VALUES (?,0)").bind(userId),
    ]);
  } else {
    const u = await env.DB.prepare("SELECT deleted_at FROM users WHERE id=?").bind(userId).first<{ deleted_at: number | null }>();
    if (u?.deleted_at) throw new HttpError(403, "account_deleted");
  }
  await env.DB.prepare(
    "INSERT INTO devices (user_id, id, name, platform, created_at, last_seen_at) VALUES (?,?,?,?,?,?) " +
    "ON CONFLICT(user_id,id) DO UPDATE SET name=excluded.name, platform=excluded.platform, last_seen_at=excluded.last_seen_at")
    .bind(userId, body.device_id, (body.device_name ?? "").slice(0, 80) || null, (body.platform ?? "").slice(0, 20) || null, now, now).run();
  const tokens = await issueSession(env, userId, body.device_id);
  return { ...tokens, user: { id: userId, name: g.name ?? null, email: g.email ?? null } };
}

export async function refresh(env: Env, body: { refresh_token?: string }) {
  if (!body.refresh_token) throw new HttpError(400, "bad_request");
  const hash = await sha256Hex(body.refresh_token);
  const s = await env.DB.prepare("SELECT id, family_id, user_id, device_id, expires_at, used_at, revoked_at FROM sessions WHERE refresh_hash=?")
    .bind(hash).first<{ id: string; family_id: string; user_id: string; device_id: string; expires_at: number; used_at: number | null; revoked_at: number | null }>();
  if (!s) throw new HttpError(401, "invalid_refresh");
  const now = Date.now();
  if (s.used_at || s.revoked_at) {
    // A rotated token came back: someone has a copy. Revoke the whole family.
    await env.DB.prepare("UPDATE sessions SET revoked_at=? WHERE family_id=? AND revoked_at IS NULL").bind(now, s.family_id).run();
    throw new HttpError(401, "refresh_reuse");
  }
  if (s.expires_at < now) throw new HttpError(401, "refresh_expired");
  // Mark used only if still unused: a race with a second request revokes via the reuse path above.
  const upd = await env.DB.prepare("UPDATE sessions SET used_at=? WHERE id=? AND used_at IS NULL").bind(now, s.id).run();
  if (!upd.meta.changes) throw new HttpError(401, "refresh_reuse");
  return issueSession(env, s.user_id, s.device_id, s.family_id);
}

export async function logout(env: Env, auth: Auth) {
  const s = await env.DB.prepare("SELECT family_id FROM sessions WHERE id=?").bind(auth.sessionId).first<{ family_id: string }>();
  if (s) await env.DB.prepare("UPDATE sessions SET revoked_at=? WHERE family_id=? AND revoked_at IS NULL").bind(Date.now(), s.family_id).run();
}
