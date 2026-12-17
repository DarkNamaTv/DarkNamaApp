import { HttpError, json } from "./util.ts";
import { loginWithGoogle, logout, refresh, requireAuth, type Env } from "./auth.ts";
import { PROTOCOL_VERSION, sync } from "./sync.ts";

const TOMBSTONE_DAYS = 90;

async function readJson(req: Request): Promise<any> {
  const text = await req.text();
  if (text.length > 512 * 1024) throw new HttpError(413, "body_too_large");
  try { return text ? JSON.parse(text) : {}; } catch { throw new HttpError(400, "bad_json"); }
}

async function route(req: Request, env: Env): Promise<Response> {
  const url = new URL(req.url);
  const p = url.pathname;
  const m = req.method;

  if (p === "/health") {
    await env.DB.prepare("SELECT 1").first();
    return json({ ok: true });
  }
  if (p === "/v1/meta/config" && m === "GET") {
    return json({ protocol_version: PROTOCOL_VERSION, min_app_version: 1, auth: ["google"], limits: { max_ops: 100, max_changes: 200, max_payload: 4096 } });
  }
  if (p === "/v1/auth/google" && m === "POST") return json(await loginWithGoogle(env, await readJson(req)));
  if (p === "/v1/auth/refresh" && m === "POST") return json(await refresh(env, await readJson(req)));

  const auth = await requireAuth(env, req);

  if (p === "/v1/auth/logout" && m === "POST") { await logout(env, auth); return json({ ok: true }); }
  if (p === "/v1/me" && m === "GET") {
    const u = await env.DB.prepare("SELECT u.id, u.display_name, u.created_at, (SELECT email FROM identities WHERE user_id=u.id LIMIT 1) AS email FROM users u WHERE u.id=?").bind(auth.userId).first();
    return json(u);
  }
  if (p === "/v1/me" && m === "DELETE") {
    // Immediate purge of synced data and sessions; the user row is kept as a tombstone so the Google identity cannot silently re-register.
    await env.DB.batch([
      env.DB.prepare("DELETE FROM entities WHERE user_id=?").bind(auth.userId),
      env.DB.prepare("DELETE FROM devices WHERE user_id=?").bind(auth.userId),
      env.DB.prepare("DELETE FROM sessions WHERE user_id=?").bind(auth.userId),
      env.DB.prepare("DELETE FROM sync_cursors WHERE user_id=?").bind(auth.userId),
      env.DB.prepare("UPDATE users SET deleted_at=?, display_name=NULL WHERE id=?").bind(Date.now(), auth.userId),
      env.DB.prepare("UPDATE identities SET email=NULL WHERE user_id=?").bind(auth.userId),
    ]);
    return json({ ok: true });
  }
  if (p === "/v1/devices" && m === "GET") {
    const r = await env.DB.prepare("SELECT id, name, platform, created_at, last_seen_at FROM devices WHERE user_id=? ORDER BY last_seen_at DESC").bind(auth.userId).all();
    return json({ devices: r.results, current: auth.deviceId });
  }
  const dm = /^\/v1\/devices\/([^/]+)$/.exec(p);
  if (dm && m === "DELETE") {
    await env.DB.batch([
      env.DB.prepare("UPDATE sessions SET revoked_at=? WHERE user_id=? AND device_id=? AND revoked_at IS NULL").bind(Date.now(), auth.userId, dm[1]),
      env.DB.prepare("DELETE FROM devices WHERE user_id=? AND id=?").bind(auth.userId, dm[1]),
    ]);
    return json({ ok: true });
  }
  if (p === "/v1/sync" && m === "POST") return json(await sync(env, auth, await readJson(req)));

  throw new HttpError(404, "not_found");
}

export default {
  async fetch(req: Request, env: Env): Promise<Response> {
    try { return await route(req, env); }
    catch (e) {
      if (e instanceof HttpError) return json({ error: e.code }, e.status);
      console.error(e);
      return json({ error: "internal" }, 500);
    }
  },
  /** Daily cleanup: drop old tombstones, expired sessions and pairing codes. */
  async scheduled(_ev: unknown, env: Env): Promise<void> {
    const now = Date.now();
    await env.DB.batch([
      env.DB.prepare("DELETE FROM entities WHERE deleted=1 AND hlc < ?").bind(String(now - TOMBSTONE_DAYS * 86400000).padStart(13, "0")),
      env.DB.prepare("DELETE FROM sessions WHERE expires_at < ?").bind(now),
      env.DB.prepare("DELETE FROM device_codes WHERE expires_at < ?").bind(now),
    ]);
  },
};
