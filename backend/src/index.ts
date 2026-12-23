import { HttpError, json } from "./util.ts";
import { loginWithGoogle, logout, refresh, requireAuth, type Env } from "./auth.ts";
import { PROTOCOL_VERSION, sync } from "./sync.ts";

async function readJson(req: Request): Promise<any> {
  const text = await req.text();
  if (text.length > 512 * 1024) throw new HttpError(413, "body_too_large");
  try { return text ? JSON.parse(text) : {}; } catch { throw new HttpError(400, "bad_json"); }
}

export async function purgeAccountData(env: Pick<Env, "DB">, userId: string): Promise<void> {
  await env.DB.batch([
    env.DB.prepare("DELETE FROM entities WHERE user_id=?").bind(userId),
    env.DB.prepare("DELETE FROM sync_cursors WHERE user_id=?").bind(userId),
    env.DB.prepare("DELETE FROM sessions WHERE user_id=?").bind(userId),
    env.DB.prepare("DELETE FROM devices WHERE user_id=?").bind(userId),
    env.DB.prepare("DELETE FROM passkeys WHERE user_id=?").bind(userId),
    env.DB.prepare("DELETE FROM user_counters WHERE user_id=?").bind(userId),
    env.DB.prepare("DELETE FROM device_codes WHERE user_id=?").bind(userId),
    env.DB.prepare("DELETE FROM identities WHERE user_id=?").bind(userId),
    env.DB.prepare("DELETE FROM users WHERE id=?").bind(userId),
  ]);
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
    // Purge account-linked data, credentials and identifiers. A later Google sign-in creates a new account.
    await purgeAccountData(env, auth.userId);
    return json({ ok: true });
  }
  if (p === "/v1/devices" && m === "GET") {
    const r = await env.DB.prepare("SELECT id, name, platform, created_at, last_seen_at FROM devices WHERE user_id=? ORDER BY last_seen_at DESC").bind(auth.userId).all();
    return json({ devices: r.results, current: auth.deviceId });
  }
  const dm = /^\/v1\/devices\/([^/]+)$/.exec(p);
  if (dm && m === "DELETE") {
    if (dm[1] === auth.deviceId) throw new HttpError(400, "cannot_remove_current_device");
    await env.DB.batch([
      env.DB.prepare("UPDATE sessions SET revoked_at=? WHERE user_id=? AND device_id=? AND revoked_at IS NULL").bind(Date.now(), auth.userId, dm[1]),
      env.DB.prepare("DELETE FROM devices WHERE user_id=? AND id=?").bind(auth.userId, dm[1]),
    ]);
    return json({ ok: true });
  }
  if (p === "/v1/sync" && m === "POST") return json(await sync(env, auth, await readJson(req)));
  if (p === "/v1/sync/status" && m === "GET") {
    const [device, counter] = await Promise.all([
      env.DB.prepare("SELECT last_op_seq, last_seen_at FROM devices WHERE user_id=? AND id=?")
        .bind(auth.userId, auth.deviceId).first<{ last_op_seq: number; last_seen_at: number | null }>(),
      env.DB.prepare("SELECT seq FROM user_counters WHERE user_id=?")
        .bind(auth.userId).first<{ seq: number }>(),
    ]);
    if (!device) throw new HttpError(403, "unknown_device");
    return json({
      device_id: auth.deviceId,
      device_op_seq: device.last_op_seq,
      server_cursor: counter?.seq ?? 0,
      last_seen_at: device.last_seen_at,
    });
  }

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
  /** Daily cleanup: remove expired sessions and pairing codes; retain tombstones for offline devices. */
  async scheduled(_ev: unknown, env: Env): Promise<void> {
    const now = Date.now();
    await env.DB.batch([
      env.DB.prepare("DELETE FROM sessions WHERE expires_at < ?").bind(now),
      env.DB.prepare("DELETE FROM device_codes WHERE expires_at < ?").bind(now),
    ]);
  },
};
