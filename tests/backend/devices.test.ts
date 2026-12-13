import assert from "node:assert/strict";
import { describe, it } from "node:test";
import worker from "../../workers/src/index.ts";
import type { WorkerEnv } from "../../workers/src/types.ts";
import { SqliteD1Adapter } from "./d1Mock.ts";

function createEnv(): WorkerEnv {
  return {
    DB: new SqliteD1Adapter(),
    ENVIRONMENT: "test",
    ACCESS_TOKEN_TTL_SECONDS: "900",
    REFRESH_TOKEN_TTL_SECONDS: "2592000",
    JWT_SIGNING_SECRET: "test_jwt_signing_secret_minimum_32_bytes_1234",
    TOTP_ENCRYPTION_KEY: "test_totp_encryption_key_32_bytes_5678",
  };
}

async function request(
  env: WorkerEnv,
  method: string,
  path: string,
  body?: unknown,
  token?: string
): Promise<{ status: number; json: Record<string, any> }> {
  const headers: Record<string, string> = { "CF-Connecting-IP": "198.51.100.42" };
  if (body !== undefined) headers["Content-Type"] = "application/json";
  if (token) headers.Authorization = `Bearer ${token}`;
  const response = await worker.fetch(new Request(`https://passander.test${path}`, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
  }), env);
  return { status: response.status, json: (await response.json()) as Record<string, any> };
}

async function createDeviceSession(
  env: WorkerEnv,
  email: string,
  verifier: string,
  deviceId: string,
  deviceName: string
): Promise<{ accessToken: string; userId: string }> {
  const registration = await request(env, "POST", "/api/v1/auth/register", {
    email,
    accountAuthVerifier: verifier,
    deviceId,
    deviceName,
  });
  assert.equal(registration.status, 201);
  await request(env, "POST", "/api/v1/auth/verify-email", {
    email,
    token: registration.json.devVerificationCode,
  });
  const login = await request(env, "POST", "/api/v1/auth/login", {
    email,
    accountAuthVerifier: verifier,
    deviceId,
    deviceName,
  });
  assert.equal(login.status, 200);
  const user = await env.DB.prepare("SELECT id FROM users WHERE email = ?")
    .bind(email)
    .first<{ id: string }>();
  assert.ok(user);
  return { accessToken: login.json.accessToken as string, userId: user.id };
}

describe("Device list revocation and dismissal", () => {
  it("revokes sessions before allowing a persistent account-scoped soft removal", async () => {
    const env = createEnv();
    const owner = await createDeviceSession(
      env,
      "device-owner@passander.test",
      "verifier_for_device_owner_123456",
      "device_owner",
      "Owner device"
    );
    const secondDevice = await request(env, "POST", "/api/v1/auth/login", {
      email: "device-owner@passander.test",
      accountAuthVerifier: "verifier_for_device_owner_123456",
      deviceId: "device_second",
      deviceName: "Second device",
    });
    assert.equal(secondDevice.status, 200);

    await env.DB.prepare(
      `INSERT INTO security_notifications
       (id, user_id, recipient_device_id, event_type, device_id, device_name, description, created_at)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?)`
    )
      .bind(
        "notice-preserved",
        owner.userId,
        "device_second",
        "DEVICE_REVOKED",
        "device_owner",
        "Owner device",
        "Existing notification",
        Date.now()
      )
      .run();

    const activeRemoval = await request(
      env,
      "DELETE",
      "/api/v1/devices/device_second",
      undefined,
      owner.accessToken
    );
    assert.equal(activeRemoval.status, 409);

    const selfRevoke = await request(
      env,
      "POST",
      "/api/v1/devices/device_owner/revoke",
      {},
      owner.accessToken
    );
    assert.equal(selfRevoke.status, 403);
    const selfRemove = await request(
      env,
      "DELETE",
      "/api/v1/devices/device_owner",
      undefined,
      owner.accessToken
    );
    assert.equal(selfRemove.status, 403);

    const revoke = await request(
      env,
      "POST",
      "/api/v1/devices/device_second/revoke",
      {},
      owner.accessToken
    );
    assert.equal(revoke.status, 200);
    const deniedSync = await request(
      env,
      "POST",
      "/api/v1/vault/sync",
      { sinceTimestamp: 0, changes: [] },
      secondDevice.json.accessToken
    );
    assert.equal(deniedSync.status, 401);
    assert.equal(
      (await request(env, "GET", "/api/v1/devices", undefined, owner.accessToken)).status,
      200
    );

    const auditBeforeRemove = await env.DB.prepare(
      "SELECT COUNT(*) AS count FROM security_events WHERE user_id = ?"
    )
      .bind(owner.userId)
      .first<{ count: number }>();
    const remove = await request(
      env,
      "DELETE",
      "/api/v1/devices/device_second",
      undefined,
      owner.accessToken
    );
    assert.deepEqual(remove.json, { removedDeviceId: "device_second" });

    const dismissed = await env.DB.prepare(
      "SELECT is_revoked, is_authorized, is_dismissed FROM devices WHERE id = ? AND user_id = ?"
    )
      .bind("device_second", owner.userId)
      .first<{ is_revoked: number; is_authorized: number; is_dismissed: number }>();
    assert.equal(dismissed?.is_revoked, 1);
    assert.equal(dismissed?.is_authorized, 0);
    assert.equal(dismissed?.is_dismissed, 1);

    for (let attempt = 0; attempt < 2; attempt++) {
      const refreshed = await request(env, "GET", "/api/v1/devices", undefined, owner.accessToken);
      assert.equal(refreshed.status, 200);
      assert.deepEqual(refreshed.json.devices.map((device: { id: string }) => device.id), ["device_owner"]);
    }

    const auditAfterRemove = await env.DB.prepare(
      "SELECT COUNT(*) AS count FROM security_events WHERE user_id = ?"
    )
      .bind(owner.userId)
      .first<{ count: number }>();
    const notification = await env.DB.prepare(
      "SELECT id FROM security_notifications WHERE id = ? AND user_id = ?"
    )
      .bind("notice-preserved", owner.userId)
      .first<{ id: string }>();
    assert.equal(auditAfterRemove?.count, auditBeforeRemove?.count);
    assert.equal(notification?.id, "notice-preserved");

    const otherOwner = await createDeviceSession(
      env,
      "different-owner@passander.test",
      "verifier_for_other_owner_123456",
      "different_owner",
      "Other owner device"
    );
    const crossAccountRemove = await request(
      env,
      "DELETE",
      "/api/v1/devices/device_second",
      undefined,
      otherOwner.accessToken
    );
    assert.equal(crossAccountRemove.status, 404);
  });
});
