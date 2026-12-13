# PassAnder Zero-Knowledge Security Model

## Core Principle

PassAnder operates on a strict zero-knowledge boundary: **Cloudflare Workers and Cloudflare D1 never receive plaintext vault records, plaintext secrets, the Master Password, or the unencrypted Vault Encryption Key (VEK).**

## 1. Separation of Account Authentication and Vault Encryption

| Credential | Purpose | Leaves Device? | Server Storage |
|---|---|---|---|
| **Account Password** | Authenticates cloud session & sync API | Client derives domain-separated Argon2id pre-hash (`accountAuthVerifier`) over TLS | Re-hashed on Worker with per-user salt via Argon2id |
| **Master Password** | Derives local Key Encryption Key (KEK) to unwrap VEK | **Never** | **Never** |

Compromising the Cloudflare account password or database does not grant access to encrypted vault contents without the local Master Password.

## 2. Cryptographic Key Hierarchy

1. **Master Password → KEK:** Derived on-device via **Argon2id** (`KdfParams`: default 64 MiB memory, 3 iterations, parallelism 1, 32-byte unique per-vault salt) into mutable character/byte buffers wiped after derivation.
2. **KEK → Wrap Key:** Domain-separated via **HKDF-SHA-256** (`info = "passander:v1:vek-wrap"`).
3. **VEK (Vault Encryption Key):** 256-bit CSPRNG random key wrapped by the Wrap Key using **AES-256-GCM** with bound AAD (`passander:v1:vek:{vaultId}:kv{keyVersion}`).
   - Rotating the Master Password unwraps the existing VEK and re-wraps it under a fresh salt and `keyVersion + 1`, avoiding unnecessary re-encryption of existing records.
   - Offline rotations set `pendingCloudUpload = true` and retain `cloudKeyVersion` until the next authenticated sync, when the server enforces monotonic `keyVersion` updates (`409 KEY_VERSION_CONFLICT` if stale).
4. **Per-Record Encryption:** Every vault record derives its own unique 256-bit subkey via **HKDF-SHA-256** (`info = "passander:v1:entry"`, fresh 16-byte `recordSalt`) and encrypts the full JSON payload (`title`, `username`, `secret`, `host`, `notes`, `folder`, `category`, `tags`, timestamps) with **AES-256-GCM** using a unique 12-byte nonce and bound AAD:
   ```text
   passander:v1:entry:{entryId}:v{recordVersion}
   ```
   Local Room storage tracks `version` (cryptographic AAD `cryptoVersion`) independently from `syncedVersion` (server optimistic concurrency `baseVersion`) so offline multi-edit sequences sync without AAD or conflict mismatches.

## 3. Encrypted Session Tokens, Metadata & Device-Bound Biometrics

- **Session Token Storage (`PreferencesStore`):** Access and refresh tokens are encrypted via Android Keystore AES-256-GCM (`passander_session_tokens_v1`) with AAD bound to `userId` and `deviceId`. Legacy plaintext keys are scrubbed automatically, and key invalidation fails closed (clearing unreadable tokens).
- **Local Metadata Encryption:** Room `security_events` descriptions and `support_tickets` descriptions/emails are encrypted at rest with Android Keystore AES-256-GCM (`enc:v1:...` under `passander_local_meta_v1`).
- **Biometric Unlock:** Uses Android Keystore `KeyGenParameterSpec` (`AES/GCM/NoPadding`, 256-bit key) with `setUserAuthenticationRequired(true)`, `AUTH_BIOMETRIC_STRONG`, and `setInvalidatedByBiometricEnrollment(true)`, bound to per-user AAD (`passander:v1:bio-vek:{userId}`).
- **Persistent Emergency Lock:** Triggering Emergency Lock persists `emergency_lock_active = true` in DataStore, deletes the Keystore biometric wrapping key, wipes biometric ciphertext in Room, revokes local tokens and active cloud sessions, and blocks offline biometric unlock across restarts until fresh Master Password authentication completes.

## 4. Ephemeral QR Pairing (Trusted Device Approval)

When adding a new device without server recovery keys:
1. New device generates an ephemeral **X25519** keypair (`priv_B`, `pub_B`), 16-byte `pairingNonce`, and short-lived server session (`expiresAtEpochMs`, 2-minute TTL), rendering a `passander://pair?v=1&payload=...` QR code.
2. Already-unlocked trusted device scans the QR code via CameraX `ImageAnalysis` + pure ZXing `QRCodeReader`, displays an explicit confirmation dialog showing `targetDeviceName`, `targetDeviceId`, `pairingId`, and expiration timestamp, and upon confirmation generates an ephemeral **X25519** keypair (`priv_A`, `pub_A`), computes `ECDH(priv_A, pub_B)`, derives a one-time pairing key via HKDF-SHA-256, and encrypts `{vekBase64, wrappedVaultKeyBundle}` via AES-256-GCM bound to `pairingId`, `targetDeviceId`, and `expiresAtEpochMs`.
3. Server enforces target/creator authorization, single-use expiry, and explicit consumption acknowledgment (`POST /api/v1/devices/pairing/:id/ack`).

## 5. Security Notification Push

- D1 notification history is written before the Worker attempts FCM delivery. FCM data contains only the durable notification ID and event type; it never includes vault contents, item names, passwords, Master Passwords, or decrypted metadata.
- FCM registration tokens are stored encrypted in Android Keystore-protected DataStore on-device and bound to the authenticated device on the Worker. Firebase service-account credentials remain Worker secrets and are never included in the APK.
- Android displays generic, privacy-safe text and opens the app through its normal authentication and Vault-lock routing. FCM is a delivery hint; authenticated D1 history is the catch-up source of truth, and security enforcement never depends on FCM.
- High priority is reserved for security incidents. Android/FCM delivery can be delayed by power management, network loss, quota/policy decisions, and force-stop; high priority is not a delivery guarantee.

## 6. Memory Minimization, Clipboard & Local Hardening

- **Redacted List Summaries:** Unlocked vault lists hold redacted summaries (`secret = ""`, `notes = ""`, `hasSecret` flag) rather than plaintext secrets in long-lived Compose lists; full secrets are decrypted on demand for detail viewing, editing, or `CharArray`-backed clipboard copy and cleared on screen exit or vault lock.
- **Auto-Lock & Screen Protection:** `FLAG_SECURE` blocks screenshots/recents previews; both background timeouts and foreground user-inactivity timers lock the vault automatically; clipboard copies scrub after 30 seconds (`ClipDescription.EXTRA_IS_SENSITIVE`).
- **Backup & Logging Controls:** `android:allowBackup="false"`, `android:usesCleartextTraffic="false"`, explicit backup/extraction exclusions for Room/DataStore, HTTP body logging removed, and `SecureLogger` active only in debug builds with JWT/Bearer/email/secret redaction.

## 7. Selected Cryptographic & Platform Libraries

- `org.bouncycastle:bcprov-jdk18on:1.79` (Argon2id, HKDF-SHA-256, X25519)
- `androidx.biometric:biometric:1.1.0` & `android.security.keystore`
- `androidx.room:room-runtime:2.7.0`
- `androidx.camera:camera-*:1.5.0` + `com.google.zxing:core:3.5.3`
- Node/Web Crypto + RFC 9106 Argon2id verified against official Section 5.3 test vector (`workers/src/crypto/argon2id.ts`)

> Note: No independent third-party penetration test or external cryptographic audit has been claimed or completed yet.
