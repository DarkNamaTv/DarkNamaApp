# Liquid account and synchronization backend

One Cloudflare Worker plus one D1 database. Live at `https://api.magickamy.ir`.

- Worker: `darknama-platform` (legacy deployment identifier; keep unchanged to preserve the live API) (cron `17 3 * * *` removes expired sessions and pairing codes; sync tombstones are retained for offline devices)
- D1: `darknama-platform` (legacy database identifier; keep unchanged to preserve existing data) (base schema in `migrations/0001_init.sql`, incremental changes in `migrations/`)
- Secrets/vars: `JWT_PRIVATE_JWK` (ES256 signing key, secret), `GOOGLE_CLIENT_IDS` (comma-separated OAuth client ids accepted as the Google ID token audience; must be set before Google sign-in works)

Endpoints: `GET /health`, `GET /v1/meta/config`, `POST /v1/auth/google`, `POST /v1/auth/refresh`, `POST /v1/auth/logout`,
`GET|DELETE /v1/me`, `GET /v1/devices`, `DELETE /v1/devices/:id`, `POST /v1/sync`.

Not built yet: passkeys, TV/device-code pairing, rate limiting.

Dev: `npm install && npm test` (the merge test reads the shared vectors in `app/src/test/resources/sync-merge-vectors.json`, the same file the Kotlin tests use). `npm run build` bundles to `dist/worker.js`.

## Safe D1 migration and worker deployment

The current worker requires migration `0002_sync_request_nonce.sql`, which only adds a nullable `sync_nonce` column to `devices`. It preserves existing rows and does not change user data. Do not deploy the updated worker before applying it.

No Wrangler configuration is checked in. In the Cloudflare dashboard, first verify that the selected database is `darknama-platform` in the intended account and export a backup. In its SQL console, inspect the schema with `PRAGMA table_info(devices);`. If `sync_nonce` is absent, apply the one-time statement:

```sql
ALTER TABLE devices ADD COLUMN sync_nonce TEXT;
```

Verify the column appears with `PRAGMA table_info(devices);` and run the existing health check. If the column already exists, do not run the `ALTER` again. Then deploy the worker using the authorized deployment process and verify `/health`, Google sign-in, device listing, and a small sync round-trip. No production migration or deployment was performed as part of this work.
