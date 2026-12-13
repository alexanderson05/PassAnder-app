# PassAnder API Contracts (v1)

All endpoints are served under `/api/v1` over HTTPS by Cloudflare Workers.
No endpoint ever accepts, processes, or stores a user's Master Password, plaintext Vault Encryption Key (VEK), or decrypted vault records.

## Authentication & Sessions
- `POST /api/v1/auth/register` — Registers account with email + client-derived `accountAuthVerifier`, hashes server-side with Argon2id + unique 16-byte salt, issues email verification token.
- `POST /api/v1/auth/verify-email` — Verifies email ownership using hashed single-use token.
- `POST /api/v1/auth/resend-verification` — Rotates and re-issues verification token (rate-limited).
- `POST /api/v1/auth/login` — Verifies Argon2id hash, optional TOTP code, Turnstile challenge (when configured), registers device, issues short-lived HS256 JWT (15 min) + rotating opaque refresh token (30 days), emits new-device alert if device is newly registered.
- `POST /api/v1/auth/refresh` — Rotates refresh token. Detects refresh token replay and revokes the entire session family. Rejects revoked or remote-locked devices (`423 Locked` / `401 Unauthorized`).
- `POST /api/v1/auth/logout` — Revokes the current session.

## TOTP Two-Factor Authentication
- `POST /api/v1/totp/setup` — Generates an RFC 6238 Base32 secret and encrypts it at rest with AES-256-GCM before persisting.
- `POST /api/v1/totp/enable` — Verifies initial 6-digit TOTP code and enables 2FA.
- `POST /api/v1/totp/disable` — Verifies current TOTP code and disables 2FA.

## Zero-Knowledge Vault Key Bundle & Sync
- `GET /api/v1/vault/key-bundle` — Fetches the client-wrapped VEK bundle (`wrappedKeyBundleJson`).
- `PUT /api/v1/vault/key-bundle` — Stores or updates the client-wrapped VEK bundle (enforces strictly monotonic `keyVersion` with `409 KEY_VERSION_CONFLICT` on rollback/stale writes).
- `POST /api/v1/vault/sync` — Optimistic-concurrency encrypted sync. Compares `baseVersion` against stored `version` while preserving explicit `cryptoVersion` for AEAD AAD binding; returns `conflicts` rather than silently overwriting concurrent changes.

## Device Management, QR Pairing & Emergency Lock
- `GET /api/v1/devices` — Lists devices registered to the authenticated user.
- `POST /api/v1/devices/:deviceId/revoke` — Marks device revoked, sets `remote_lock_required = 1`, and revokes all active sessions for that device.
- `POST /api/v1/security/emergency-lock` — Revokes active sessions and marks selected devices for immediate/next-connect lock.
- `POST /api/v1/pairing/initiate` — Initiates short-lived (120s) ephemeral X25519 QR pairing session bound to the authenticated target device.
- `POST /api/v1/pairing/complete` — Trusted device atomically uploads AES-256-GCM encrypted VEK transfer bundle while session is `PENDING` and unexpired.
- `GET /api/v1/pairing/:pairingId` — Target device fetches encrypted bundle (`READY -> FETCHED` with brief same-session retry window until acknowledged).
- `POST /api/v1/pairing/:pairingId/ack` — Target device confirms receipt/decryption, transitioning pairing session to `CONSUMED` and wiping server-side encrypted bundle.

## Support & Security Events
- `GET /api/v1/support/tickets` & `POST /api/v1/support/tickets` — Account-access support tickets with auto-populated email and device ID.
- `GET /api/v1/security/events` — Non-sensitive security audit trail.
