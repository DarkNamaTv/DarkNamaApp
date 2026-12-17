# DarkNama platform backend

One Cloudflare Worker plus one D1 database. Live at `https://api.magickamy.ir`.

- Worker: `darknama-platform` (cron `17 3 * * *` cleans old tombstones, expired sessions and pairing codes)
- D1: `darknama-platform` (schema in `migrations/0001_init.sql`)
- Secrets/vars: `JWT_PRIVATE_JWK` (ES256 signing key, secret), `GOOGLE_CLIENT_IDS` (comma-separated OAuth client ids accepted as the Google ID token audience; must be set before Google sign-in works)

Endpoints: `GET /health`, `GET /v1/meta/config`, `POST /v1/auth/google`, `POST /v1/auth/refresh`, `POST /v1/auth/logout`,
`GET|DELETE /v1/me`, `GET /v1/devices`, `DELETE /v1/devices/:id`, `POST /v1/sync`.

Not built yet: passkeys, TV/device-code pairing, rate limiting.

Dev: `npm install && npm test` (the merge test reads the shared vectors in `app/src/test/resources/sync-merge-vectors.json`, the same file the Kotlin tests use). `npm run build` bundles to `dist/worker.js`.
