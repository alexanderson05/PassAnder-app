-- PassAnder Cloudflare D1 Hardening Migration
-- Adds explicit crypto_version tracking to decouple AEAD AAD version from server sync version,
-- and tracks pairing session fetch/acknowledge delivery state for single-use reliability.

ALTER TABLE vault_records ADD COLUMN crypto_version INTEGER NOT NULL DEFAULT 1;

ALTER TABLE pairing_sessions ADD COLUMN fetched_by_session_id TEXT;
ALTER TABLE pairing_sessions ADD COLUMN fetched_at INTEGER;
