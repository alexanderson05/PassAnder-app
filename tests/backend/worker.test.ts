import assert from "node:assert/strict";
import { describe, it } from "node:test";
import worker from "../../workers/src/index.ts";
import { argon2idHash } from "../../workers/src/crypto/argon2id.ts";
import type { WorkerEnv } from "../../workers/src/types.ts";
import { SqliteD1Adapter } from "./d1Mock.ts";

function createTestEnv(): WorkerEnv {
  return {
    DB: new SqliteD1Adapter(),
    ENVIRONMENT: "test",
    ACCESS_TOKEN_TTL_SECONDS: "900",
    REFRESH_TOKEN_TTL_SECONDS: "2592000",
    JWT_SIGNING_SECRET: "test_jwt_signing_secret_minimum_32_bytes_1234",
    TOTP_ENCRYPTION_KEY: "test_totp_encryption_key_32_bytes_5678",
  };
}

async function req(
  env: WorkerEnv,
  method: string,
  path: string,
  body?: unknown,
  token?: string
): Promise<{ status: number; json: Record<string, any> }> {
  const headers: Record<string, string> = {
    "CF-Connecting-IP": "198.51.100.42",
  };
  if (body !== undefined) {
    headers["Content-Type"] = "application/json";
  }
  if (token) {
    headers["Authorization"] = `Bearer ${token}`;
  }
  const request = new Request(`https://passander.test${path}`, {
    method,
    headers,
    body: body !== undefined ? JSON.stringify(body) : undefined,
  });
  const response = await worker.fetch(request, env);
  const json = (await response.json()) as Record<string, any>;
  return { status: response.status, json };
}

// RFC 6238 TOTP generator for tests
async function computeTotp(base32Secret: string): Promise<string> {
  const alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
  const clean = base32Secret.toUpperCase().replace(/[=\s]/g, "");
  let bits = 0;
  let value = 0;
  const out: number[] = [];
  for (const ch of clean) {
    const idx = alphabet.indexOf(ch);
    if (idx < 0) continue;
    value = (value << 5) | idx;
    bits += 5;
    if (bits >= 8) {
      out.push((value >>> (bits - 8)) & 0xff);
      bits -= 8;
    }
  }
  const key = await crypto.subtle.importKey(
    "raw",
    new Uint8Array(out),
    { name: "HMAC", hash: "SHA-1" },
    false,
    ["sign"]
  );
  const counter = new Uint8Array(8);
  let step = BigInt(Math.floor(Date.now() / 30000));
  for (let i = 7; i >= 0; i--) {
    counter[i] = Number(step & 0xffn);
    step >>= 8n;
  }
  const sig = new Uint8Array(await crypto.subtle.sign("HMAC", key, counter));
  const offset = sig[sig.length - 1] & 0x0f;
  const bin =
    ((sig[offset] & 0x7f) << 24) |
    ((sig[offset + 1] & 0xff) << 16) |
    ((sig[offset + 2] & 0xff) << 8) |
    (sig[offset + 3] & 0xff);
  return (bin % 1_000_000).toString().padStart(6, "0");
}

describe("Argon2id RFC 9106 reference vector", () => {
  it("matches official RFC 9106 Section 5.3 Argon2id test vector", () => {
    // RFC 9106 Argon2id: p=4, T=32, m=32 KiB, t=3, password=01..01 (32B), salt=02..02 (16B), secret=03..03 (8B), ad=04..04 (12B)
    const password = new Uint8Array(32).fill(1);
    const salt = new Uint8Array(16).fill(2);
    const secret = new Uint8Array(8).fill(3);
    const associatedData = new Uint8Array(12).fill(4);
    const out = argon2idHash(password, salt, {
      memoryKiB: 32,
      iterations: 3,
      parallelism: 4,
      hashLength: 32,
      secret,
      associatedData,
    });
    const hex = Array.from(out)
      .map((b) => b.toString(16).padStart(2, "0"))
      .join("");
    assert.equal(hex, "0d640df58d78766c08c037a34a8b53c9d01ef0452d75b65eb52520e96b01e659");
  });
});

describe("PassAnder Cloudflare Worker Backend", () => {
  it("supports registration, email verification, login, TOTP, and refresh-token rotation + replay defense", async () => {
    const env = createTestEnv();

    const reg = await req(env, "POST", "/api/v1/auth/register", {
      email: "alex@passander.dev",
      accountAuthVerifier: "client_derived_argon2id_verifier_01",
      deviceId: "dev_pixel_1",
      deviceName: "Pixel 9",
      deviceModel: "Pixel 9",
      osVersion: "Android 15",
    });
    assert.equal(reg.status, 201);
    assert.ok(reg.json.devVerificationCode);

    // Unverified login must be rejected
    const unverifiedLogin = await req(env, "POST", "/api/v1/auth/login", {
      email: "alex@passander.dev",
      accountAuthVerifier: "client_derived_argon2id_verifier_01",
      deviceId: "dev_pixel_1",
    });
    assert.equal(unverifiedLogin.status, 403);
    assert.equal(unverifiedLogin.json.code, "EMAIL_NOT_VERIFIED");

    // Verify email
    const verify = await req(env, "POST", "/api/v1/auth/verify-email", {
      email: "alex@passander.dev",
      token: reg.json.devVerificationCode,
    });
    assert.equal(verify.status, 200);
    assert.equal(verify.json.verified, true);

    // Login succeeds
    const login = await req(env, "POST", "/api/v1/auth/login", {
      email: "alex@passander.dev",
      accountAuthVerifier: "client_derived_argon2id_verifier_01",
      deviceId: "dev_pixel_1",
      deviceName: "Pixel 9",
    });
    assert.equal(login.status, 200);
    assert.ok(login.json.accessToken);
    assert.ok(login.json.refreshToken);

    // Enable TOTP
    const setupTotp = await req(env, "POST", "/api/v1/totp/setup", {}, login.json.accessToken);
    assert.equal(setupTotp.status, 200);
    const otpCode = await computeTotp(setupTotp.json.secret);
    const enableTotp = await req(
      env,
      "POST",
      "/api/v1/totp/enable",
      { code: otpCode },
      login.json.accessToken
    );
    assert.equal(enableTotp.status, 200);
    assert.equal(enableTotp.json.totpEnabled, true);

    // Login without TOTP fails
    const loginNoTotp = await req(env, "POST", "/api/v1/auth/login", {
      email: "alex@passander.dev",
      accountAuthVerifier: "client_derived_argon2id_verifier_01",
      deviceId: "dev_pixel_1",
    });
    assert.equal(loginNoTotp.status, 401);
    assert.equal(loginNoTotp.json.code, "TOTP_REQUIRED");

    // Refresh token rotation
    const refresh1 = await req(env, "POST", "/api/v1/auth/refresh", {
      refreshToken: login.json.refreshToken,
      deviceId: "dev_pixel_1",
    });
    assert.equal(refresh1.status, 200);
    assert.notEqual(refresh1.json.refreshToken, login.json.refreshToken);

    // Replay of already-rotated refresh token revokes the whole session family
    const replay = await req(env, "POST", "/api/v1/auth/refresh", {
      refreshToken: login.json.refreshToken,
      deviceId: "dev_pixel_1",
    });
    assert.equal(replay.status, 401);
    assert.equal(replay.json.code, "TOKEN_REUSE");

    // Subsequent use of refresh1 token is also rejected because family was revoked
    const afterReplay = await req(env, "POST", "/api/v1/auth/refresh", {
      refreshToken: refresh1.json.refreshToken,
      deviceId: "dev_pixel_1",
    });
    assert.equal(afterReplay.status, 401);
  });

  it("enforces optimistic sync conflict detection, deleted record sync, QR pairing, device revocation, and emergency lock", async () => {
    const env = createTestEnv();

    const reg = await req(env, "POST", "/api/v1/auth/register", {
      email: "vault@passander.dev",
      accountAuthVerifier: "verifier_for_sync_test_0123456789",
      deviceId: "dev_A",
      deviceName: "Device A",
    });
    await req(env, "POST", "/api/v1/auth/verify-email", {
      email: "vault@passander.dev",
      token: reg.json.devVerificationCode,
    });

    const loginA = await req(env, "POST", "/api/v1/auth/login", {
      email: "vault@passander.dev",
      accountAuthVerifier: "verifier_for_sync_test_0123456789",
      deviceId: "dev_A",
      deviceName: "Device A",
    });
    const loginB = await req(env, "POST", "/api/v1/auth/login", {
      email: "vault@passander.dev",
      accountAuthVerifier: "verifier_for_sync_test_0123456789",
      deviceId: "dev_B",
      deviceName: "Device B",
    });
    assert.equal(loginB.json.isNewDevice, true);

    // Device A creates record v1
    const syncA1 = await req(
      env,
      "POST",
      "/api/v1/vault/sync",
      {
        sinceTimestamp: 0,
        changes: [
          {
            id: "rec_1",
            baseVersion: 0,
            encryptedPayloadJson: '{"v":1,"nonce":"n1","ciphertext":"ciphertext_a1"}',
            deleted: false,
            updatedAt: Date.now(),
          },
        ],
      },
      loginA.json.accessToken
    );
    assert.equal(syncA1.status, 200);
    assert.deepEqual(syncA1.json.appliedIds, ["rec_1"]);
    assert.equal(syncA1.json.conflicts.length, 0);

    // Device B pulls record v1
    const syncB1 = await req(
      env,
      "POST",
      "/api/v1/vault/sync",
      { sinceTimestamp: 0, changes: [] },
      loginB.json.accessToken
    );
    assert.equal(syncB1.json.remoteChanges.length, 1);
    assert.equal(syncB1.json.remoteChanges[0].version, 1);

    // Device A updates record to v2
    const syncA2 = await req(
      env,
      "POST",
      "/api/v1/vault/sync",
      {
        sinceTimestamp: 0,
        changes: [
          {
            id: "rec_1",
            baseVersion: 1,
            encryptedPayloadJson: '{"v":1,"nonce":"n2","ciphertext":"ciphertext_a2"}',
            deleted: false,
            updatedAt: Date.now(),
          },
        ],
      },
      loginA.json.accessToken
    );
    assert.equal(syncA2.json.appliedIds.length, 1);

    // Device B attempts stale update with baseVersion=1 -> MUST produce conflict, NOT silent overwrite
    const syncBConflict = await req(
      env,
      "POST",
      "/api/v1/vault/sync",
      {
        sinceTimestamp: 0,
        changes: [
          {
            id: "rec_1",
            baseVersion: 1,
            encryptedPayloadJson: '{"v":1,"nonce":"n3","ciphertext":"ciphertext_b_stale"}',
            deleted: false,
            updatedAt: Date.now(),
          },
        ],
      },
      loginB.json.accessToken
    );
    assert.equal(syncBConflict.json.appliedIds.length, 0);
    assert.equal(syncBConflict.json.conflicts.length, 1);
    assert.equal(syncBConflict.json.conflicts[0].serverRecord.version, 2);

    // Deleted record sync
    const syncDelete = await req(
      env,
      "POST",
      "/api/v1/vault/sync",
      {
        sinceTimestamp: 0,
        changes: [
          {
            id: "rec_1",
            baseVersion: 2,
            encryptedPayloadJson: '{"v":1,"nonce":"n4","ciphertext":"ciphertext_deleted"}',
            deleted: true,
            updatedAt: Date.now(),
          },
        ],
      },
      loginA.json.accessToken
    );
    assert.deepEqual(syncDelete.json.appliedIds, ["rec_1"]);

    // Ephemeral QR pairing (single-use)
    const pairInit = await req(
      env,
      "POST",
      "/api/v1/pairing/initiate",
      {
        targetDeviceId: "dev_B",
        targetDeviceName: "Device B",
        ephemeralPublicKey: "x25519_pub_b",
        pairingNonce: "nonce_123",
      },
      loginB.json.accessToken
    );
    assert.equal(pairInit.status, 201);

    const pairComplete = await req(
      env,
      "POST",
      "/api/v1/pairing/complete",
      {
        pairingId: pairInit.json.pairingId,
        encryptedKeyBundleJson: '{"ct":"encrypted_vek_only"}',
      },
      loginA.json.accessToken
    );
    assert.equal(pairComplete.status, 200);

    const pairFetch1 = await req(
      env,
      "GET",
      `/api/v1/pairing/${pairInit.json.pairingId}`,
      undefined,
      loginB.json.accessToken
    );
    assert.equal(pairFetch1.status, 200);
    assert.equal(pairFetch1.json.status, "FETCHED");
    assert.equal(pairFetch1.json.encryptedKeyBundleJson, '{"ct":"encrypted_vek_only"}');

    // Same-session retry succeeds inside recovery window before ack
    const pairRetrySameSession = await req(
      env,
      "GET",
      `/api/v1/pairing/${pairInit.json.pairingId}`,
      undefined,
      loginB.json.accessToken
    );
    assert.equal(pairRetrySameSession.status, 200);
    assert.equal(pairRetrySameSession.json.status, "FETCHED");

    // Acknowledge receipt transitions pairing session to CONSUMED & wipes encrypted bundle
    const pairAck = await req(
      env,
      "POST",
      `/api/v1/pairing/${pairInit.json.pairingId}/ack`,
      {},
      loginB.json.accessToken
    );
    assert.equal(pairAck.status, 200);
    assert.equal(pairAck.json.status, "CONSUMED");
    assert.equal(pairAck.json.acknowledged, true);

    // Subsequent fetch after ack must fail (single-use)
    const pairFetch2 = await req(
      env,
      "GET",
      `/api/v1/pairing/${pairInit.json.pairingId}`,
      undefined,
      loginB.json.accessToken
    );
    assert.equal(pairFetch2.status, 404);

    // Support ticket auto-populates account email & device ID
    const ticket = await req(
      env,
      "POST",
      "/api/v1/support/tickets",
      {
        subject: "Account recovery verification",
        category: "ACCOUNT_ACCESS",
        description: "Need help verifying secondary login email.",
      },
      loginA.json.accessToken
    );
    assert.equal(ticket.status, 201);
    assert.equal(ticket.json.accountEmail, "vault@passander.dev");
    assert.equal(ticket.json.deviceId, "dev_A");

    // Revoke Device B -> Device B requests are rejected
    const revokeB = await req(
      env,
      "POST",
      "/api/v1/devices/dev_B/revoke",
      {},
      loginA.json.accessToken
    );
    assert.equal(revokeB.status, 200);
    const syncBAfterRevoke = await req(
      env,
      "POST",
      "/api/v1/vault/sync",
      { sinceTimestamp: 0, changes: [] },
      loginB.json.accessToken
    );
    assert.equal(syncBAfterRevoke.status, 401);

    // Emergency lock revokes all active sessions
    const emergency = await req(
      env,
      "POST",
      "/api/v1/security/emergency-lock",
      { revokeOtherDevices: true },
      loginA.json.accessToken
    );
    assert.equal(emergency.status, 200);
    assert.equal(emergency.json.emergencyLocked, true);

    const afterEmergency = await req(
      env,
      "GET",
      "/api/v1/devices",
      undefined,
      loginA.json.accessToken
    );
    assert.equal(afterEmergency.status, 401);
  });

  it("enforces monotonic keyVersion, preserves explicit cryptoVersion, rejects forged pairing target, and guards production secrets & CORS", async () => {
    const env = createTestEnv();

    const reg = await req(env, "POST", "/api/v1/auth/register", {
      email: "hardened@passander.dev",
      accountAuthVerifier: "verifier_for_hardening_test_123456",
      deviceId: "dev_owner",
      deviceName: "Owner Pixel",
    });
    await req(env, "POST", "/api/v1/auth/verify-email", {
      email: "hardened@passander.dev",
      token: reg.json.devVerificationCode,
    });
    const login = await req(env, "POST", "/api/v1/auth/login", {
      email: "hardened@passander.dev",
      accountAuthVerifier: "verifier_for_hardening_test_123456",
      deviceId: "dev_owner",
    });

    // Store initial key bundle v1
    const put1 = await req(
      env,
      "PUT",
      "/api/v1/vault/key-bundle",
      {
        vaultId: "vault_1",
        wrappedKeyBundleJson: JSON.stringify({ wrappedVekCiphertext: "ct_v1", vaultSalt: "salt_1" }),
        keyVersion: 1,
      },
      login.json.accessToken
    );
    assert.equal(put1.status, 200);

    // Rotating without advancing keyVersion must be rejected with 409
    const putConflict = await req(
      env,
      "PUT",
      "/api/v1/vault/key-bundle",
      {
        vaultId: "vault_1",
        wrappedKeyBundleJson: JSON.stringify({ wrappedVekCiphertext: "ct_overwritten", vaultSalt: "salt_2" }),
        keyVersion: 1,
      },
      login.json.accessToken
    );
    assert.equal(putConflict.status, 409);
    assert.equal(putConflict.json.code, "KEY_VERSION_CONFLICT");

    // Advancing keyVersion to 2 succeeds; rollback back to v1 fails with 409
    const put2 = await req(
      env,
      "PUT",
      "/api/v1/vault/key-bundle",
      {
        vaultId: "vault_1",
        wrappedKeyBundleJson: JSON.stringify({ wrappedVekCiphertext: "ct_v2", vaultSalt: "salt_2" }),
        keyVersion: 2,
      },
      login.json.accessToken
    );
    assert.equal(put2.status, 200);

    const putRollback = await req(
      env,
      "PUT",
      "/api/v1/vault/key-bundle",
      {
        vaultId: "vault_1",
        wrappedKeyBundleJson: JSON.stringify({ wrappedVekCiphertext: "ct_v1", vaultSalt: "salt_1" }),
        keyVersion: 1,
      },
      login.json.accessToken
    );
    assert.equal(putRollback.status, 409);

    // Offline multi-edit record: client cryptoVersion=4 synced with baseVersion=0
    const syncMultiEdit = await req(
      env,
      "POST",
      "/api/v1/vault/sync",
      {
        sinceTimestamp: 0,
        changes: [
          {
            id: "rec_multi",
            baseVersion: 0,
            cryptoVersion: 4,
            encryptedPayloadJson: '{"iv":"iv_1","ct":"ct_1"}',
            deleted: false,
            updatedAt: Date.now(),
          },
        ],
      },
      login.json.accessToken
    );
    assert.equal(syncMultiEdit.status, 200);
    assert.equal(syncMultiEdit.json.appliedRecords[0].version, 1);
    assert.equal(syncMultiEdit.json.appliedRecords[0].cryptoVersion, 4);
    assert.equal(syncMultiEdit.json.remoteChanges[0].cryptoVersion, 4);

    // Reject pairing initiation for mismatched deviceId
    const forgedPairInit = await req(
      env,
      "POST",
      "/api/v1/pairing/initiate",
      {
        targetDeviceId: "dev_other",
        targetDeviceName: "Spoofed",
        ephemeralPublicKey: "pub_x",
        pairingNonce: "nonce_x",
      },
      login.json.accessToken
    );
    assert.equal(forgedPairInit.status, 403);

    // CORS only emitted for configured origin
    const corsEnv: WorkerEnv = { ...env, ALLOWED_ORIGINS: "https://admin.passander.app" };
    const allowedCorsRes = await worker.fetch(
      new Request("https://passander.test/health", {
        headers: { Origin: "https://admin.passander.app" },
      }),
      corsEnv
    );
    assert.equal(allowedCorsRes.headers.get("Access-Control-Allow-Origin"), "https://admin.passander.app");

    const blockedCorsRes = await worker.fetch(
      new Request("https://passander.test/health", {
        headers: { Origin: "https://evil.example" },
      }),
      corsEnv
    );
    assert.equal(blockedCorsRes.headers.get("Access-Control-Allow-Origin"), null);

    // Production mode must fail closed when secrets are missing
    const prodMissingSecretEnv: WorkerEnv = {
      DB: env.DB,
      ENVIRONMENT: "production",
    };
    const prodLoginRes = await req(prodMissingSecretEnv, "POST", "/api/v1/auth/login", {
      email: "hardened@passander.dev",
      accountAuthVerifier: "verifier_for_hardening_test_123456",
      deviceId: "dev_owner",
    });
    assert.equal(prodLoginRes.status, 500);
  });
});
