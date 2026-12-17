-- DarkNama platform backend: initial D1 schema (draft, not yet applied to any database).
CREATE TABLE users (
  id TEXT PRIMARY KEY, created_at INTEGER NOT NULL, display_name TEXT,
  deleted_at INTEGER
);
CREATE TABLE identities (
  provider TEXT NOT NULL, subject TEXT NOT NULL, user_id TEXT NOT NULL REFERENCES users(id),
  email TEXT, created_at INTEGER NOT NULL, PRIMARY KEY (provider, subject)
);
CREATE TABLE passkeys (
  credential_id TEXT PRIMARY KEY, user_id TEXT NOT NULL REFERENCES users(id),
  public_key BLOB NOT NULL, sign_count INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL
);
CREATE TABLE devices (
  id TEXT PRIMARY KEY, user_id TEXT NOT NULL REFERENCES users(id), name TEXT, platform TEXT,
  last_op_seq INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL, last_seen_at INTEGER
);
CREATE TABLE sessions (
  id TEXT PRIMARY KEY, family_id TEXT NOT NULL, user_id TEXT NOT NULL REFERENCES users(id),
  device_id TEXT NOT NULL, refresh_hash TEXT NOT NULL UNIQUE, expires_at INTEGER NOT NULL,
  used_at INTEGER, revoked_at INTEGER
);
CREATE INDEX sessions_family ON sessions(family_id);
CREATE TABLE device_codes (
  device_code_hash TEXT PRIMARY KEY, user_code TEXT NOT NULL UNIQUE, expires_at INTEGER NOT NULL,
  user_id TEXT, approved_at INTEGER
);
CREATE TABLE user_counters (user_id TEXT PRIMARY KEY REFERENCES users(id), seq INTEGER NOT NULL DEFAULT 0);
CREATE TABLE entities (
  user_id TEXT NOT NULL, module TEXT NOT NULL, kind TEXT NOT NULL, entity_id TEXT NOT NULL,
  seq INTEGER NOT NULL, hlc TEXT NOT NULL, device_id TEXT NOT NULL, deleted INTEGER NOT NULL DEFAULT 0,
  payload_version INTEGER NOT NULL DEFAULT 1,
  payload TEXT CHECK (payload IS NULL OR length(payload) <= 4096),
  PRIMARY KEY (user_id, module, kind, entity_id)
);
CREATE INDEX entities_cursor ON entities(user_id, seq);
CREATE TABLE sync_cursors (user_id TEXT NOT NULL, device_id TEXT NOT NULL, cursor INTEGER NOT NULL, PRIMARY KEY (user_id, device_id));
