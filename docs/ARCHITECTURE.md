# PassAnder Architecture

**Application ID:** `ir.alexproject.passander`  
**Brand / Creator:** Alex Project  
**Tagline:** *Your Password. Always Safe.*

## High-Level System Boundaries

PassAnder enforces strict architectural separation between presentation, cryptographic operations, local storage, and untrusted cloud synchronization:

```text
┌───────────────────────────────────────────────────────────────────────────┐
│ Android App (Kotlin + Jetpack Compose + Material 3, minSdk 29 / SDK 36)  │
│                                                                           │
│  UI Layer (Compose Screens + PassAnderTheme EN-LTR / FA-RTL + ZXing QR)   │
│       │                                                                   │
│  PassAnderViewModel (StateFlow + Inactivity & Background Auto-Lock)       │
│       │                                                                   │
│  VaultRepository (Mutex-Serialized Sync + On-Demand Decrypt + Pairing)    │
│     ├── PassAnderCryptoEngine (Argon2id, HKDF-SHA-256, AES-256-GCM, X25519)
│     ├── KeystoreManager (Biometric AES-GCM & LocalDataProtector AEAD)     │
│     ├── LocalSecurityAuditor (On-Device Weak / Reuse / Age Evaluation)    │
│     ├── Room Database v2 (Ciphertext Vault + AEAD Events/Tickets)         │
│     └── DataStore Preferences (AES-GCM Encrypted Tokens + Emergency Lock) │
└───────────────────────────────────┬───────────────────────────────────────┘
                                    │ HTTPS / TLS 1.2+ Only
                                    ▼
┌───────────────────────────────────────────────────────────────────────────┐
│ Cloudflare Edge Backend (Cloudflare Workers + TypeScript + D1 SQLite)     │
│                                                                           │
│  ├── Auth & TOTP Routes (/api/v1/auth/*, /api/v1/totp/*)                  │
│  ├── Sync & Key Bundle Routes (/api/v1/vault/*) — Monotonic keyVersion    │
│  ├── Device Trust, Pairing Ack & Support (/api/v1/devices/*, /pairing/*)  │
│  ├── Atomic D1 Sliding-Window Rate Limiter & Turnstile Verification       │
│  ├── FCM device-token registration & event-ID-only push delivery          │
│  └── Cloudflare D1 Schema (0001–0004)                                     │
└───────────────────────────────────────────────────────────────────────────┘
```

## Directory Layout

- `app/src/main/java/com/example/crypto/`: Pure cryptographic primitives (`PassAnderCryptoEngine`), Android Keystore biometric & local AEAD data protectors (`KeystoreManager`), versioned crypto schemas (`CryptoModels`), and debug-only redacted diagnostics (`SecureLogger`).
- `app/src/main/java/com/example/domain/`: Immutable domain models (`VaultModels`) and local password health auditor (`LocalSecurityAuditor`).
- `app/src/main/java/com/example/data/local/`: Room v2 entities (`EncryptedVaultEntryEntity`, `VaultKeyMetadataEntity`, `DeviceCacheEntity`, `SecurityEventEntity`, `SupportTicketEntity`), `MIGRATION_1_2`, DAOs, database, and AES-256-GCM token-protected `PreferencesStore`.
- `app/src/main/java/com/example/data/remote/`: KSP-generated Moshi DTOs (`ApiModels`), Retrofit interface (`PassAnderApiService`), and hardened OkHttp client (`NetworkClientFactory`).
- `app/src/main/java/com/example/data/repository/`: Single source of truth (`VaultRepository`) coordinating Mutex-serialized sync, on-demand decryption, persistent emergency lock, and QR pairing confirmation/ack.
- `app/src/main/java/com/example/data/sync/`: FCM-triggered notification delivery and WorkManager history reconciliation, plus vault sync.
- `app/src/main/java/com/example/notifications/`: Firebase options initialization from build-time public configuration and background FCM service.
- `app/src/main/java/com/example/ui/`: Custom Obsidian/Emerald/Violet Material 3 theme, bundled vector icon registry (`PassAnderIcons`), type-safe Navigation Compose routes, ViewModel with foreground inactivity timer, and adaptive screens including CameraX + ZXing QR scanning.
- `workers/`: Cloudflare Workers TypeScript API service and RFC 9106 Argon2id implementation.
- `database/`: Cloudflare D1 SQLite migrations (`0001`–`0004`).
- `shared/`: Shared TypeScript contracts and API endpoint specifications.
- `tests/`: Automated Node test runner + SQLite D1 harness for backend integration tests.

## Offline-First Synchronization & Conflict Handling

1. All creates, edits, and deletions write encrypted AES-256-GCM envelopes locally to Room first, preserving local AAD `version` (`cryptoVersion`) separately from server `syncedVersion` (`baseVersion`).
2. Deletions create encrypted tombstones (`deleted = true`, `syncStatus = PENDING_DELETE`) so deleted entries are never resurrected during delta sync; synced tombstones are pruned safely via `purgeSyncedTombstones`.
3. Offline Master Password rotations mark `pendingCloudUpload = true` and flush cleanly when connectivity returns under server monotonic `keyVersion` checks.
4. Optimistic versioning detects concurrent remote modifications, saving conflicting remote envelopes in `conflictRemoteEnvelopeJson` (`SyncStatus.CONFLICT`) for explicit user resolution (**Keep Local** vs **Keep Remote**).

## Scope Boundaries (Initial MVP)

To maintain focused cryptographic reliability, the initial release intentionally excludes:
- Password generation
- Password sharing
- Android Autofill Service integration
