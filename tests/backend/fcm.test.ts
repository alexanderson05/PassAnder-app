import assert from "node:assert/strict";
import { describe, it } from "node:test";
import worker from "../../workers/src/index.ts";
import type { WorkerEnv } from "../../workers/src/types.ts";
import { SqliteD1Adapter } from "./d1Mock.ts";

const verifier = "fcm_test_account_auth_verifier_123456";
const testPrivateKey = crypto.subtle
  .generateKey(
    {
      name: "RSASSA-PKCS1-v1_5",
      modulusLength: 2048,
      publicExponent: new Uint8Array([1, 0, 1]),
      hash: "SHA-256",
    },
    true,
    ["sign", "verify"]
  )
  .then(async (pair) => {
    const bytes = new Uint8Array(await crypto.subtle.exportKey("pkcs8", pair.privateKey));
    let binary = "";
    for (const byte of bytes) binary += String.fromCharCode(byte);
    const encoded = btoa(binary).match(/.{1,64}/g)?.join("\n") || "";
    return `-----BEGIN PRIVATE KEY-----\n${encoded}\n-----END PRIVATE KEY-----`;
  });

function createEnv(privateKey: string, extra: Partial<WorkerEnv> = {}): WorkerEnv {
  return {
    DB: new SqliteD1Adapter(),
    ENVIRONMENT: "test",
    EMAIL_VERIFICATION_DISABLED: "true",
    ACCESS_TOKEN_TTL_SECONDS: "900",
    REFRESH_TOKEN_TTL_SECONDS: "2592000",
    JWT_SIGNING_SECRET: "test_jwt_signing_secret_minimum_32_bytes_1234",
    TOTP_ENCRYPTION_KEY: "test_totp_encryption_key_32_bytes_5678",
    FIREBASE_PROJECT_ID: "passander-test",
    FIREBASE_CLIENT_EMAIL: "firebase-test@passander-test.iam.gserviceaccount.com",
    FIREBASE_PRIVATE_KEY: privateKey,
    ...extra,
  };
}

async function req(
  env: WorkerEnv,
  method: string,
  path: string,
  body?: unknown,
  token?: string
): Promise<{ status: number; json: Record<string, any> }> {
  const headers: Record<string, string> = {};
  if (body !== undefined) headers["Content-Type"] = "application/json";
  if (token) headers.Authorization = `Bearer ${token}`;
  const response = await worker.fetch(
    new Request(`https://passander.test${path}`, {
      method,
      headers,
      body: body === undefined ? undefined : JSON.stringify(body),
    }),
    env
  );
  return { status: response.status, json: (await response.json()) as Record<string, any> };
}

async function login(env: WorkerEnv, email: string, deviceId: string): Promise<Record<string, any>> {
  const result = await req(env, "POST", "/api/v1/auth/login", {
    email,
    accountAuthVerifier: verifier,
    deviceId,
    deviceName: `Device ${deviceId}`,
  });
  assert.equal(result.status, 200);
  return result.json;
}

async function createTwoDevices(env: WorkerEnv, email: string) {
  const registration = await req(env, "POST", "/api/v1/auth/register", {
    email,
    accountAuthVerifier: verifier,
    deviceId: "device_a",
    deviceName: "Device A",
  });
  assert.equal(registration.status, 201);
  const source = await login(env, email, "device_a");
  const recipient = await login(env, email, "device_b");
  return { source, recipient };
}

async function withMockFetch(
  handler: (input: RequestInfo | URL, init?: RequestInit) => Promise<Response>,
  run: () => Promise<void>
): Promise<void> {
  const originalFetch = globalThis.fetch;
  globalThis.fetch = async (input, init) => {
    const url = String(input);
    if (url === "https://oauth2.googleapis.com/token") {
      return Response.json({ access_token: "test-fcm-access-token" });
    }
    return handler(input, init);
  };
  try {
    await run();
  } finally {
    globalThis.fetch = originalFetch;
  }
}

describe("FCM device tokens and event delivery", () => {
  it("pushes a durable new-device login notice to the previously authorized device", async () => {
    const env = createEnv(await testPrivateKey);
    const email = "login-push@passander.dev";
    const registration = await req(env, "POST", "/api/v1/auth/register", {
      email,
      accountAuthVerifier: verifier,
      deviceId: "login_device_a",
      deviceName: "Device A",
    });
    assert.equal(registration.status, 201);
    const source = await login(env, email, "login_device_a");
    await req(
      env,
      "POST",
      "/api/v1/devices/fcm-token",
      { token: "login-recipient-token" },
      source.accessToken
    );
    let message: Record<string, any> | null = null;
    await withMockFetch(async (_input, init) => {
      const request = JSON.parse(String(init?.body)) as Record<string, any>;
      message = request.message as Record<string, any>;
      const data = (message as Record<string, any>).data as Record<string, string>;
      const stored = await env.DB.prepare(
        "SELECT id, event_type FROM security_notifications WHERE id = ? AND recipient_device_id = ?"
      )
        .bind(data.eventId, "login_device_a")
        .first<{ id: string; event_type: string }>();
      assert.equal(stored?.event_type, "NEW_DEVICE_LOGIN");
      return Response.json({ name: "projects/passander-test/messages/login-message" });
    }, async () => {
      const secondDevice = await login(env, email, "login_device_b");
      assert.equal(secondDevice.userId, source.userId);
    });

    assert.ok(message);
    const delivered = message as Record<string, any>;
    assert.deepEqual(Object.keys(delivered.data).sort(), ["eventId", "type"]);
    assert.equal(delivered.data.type, "NEW_DEVICE_LOGIN");
    assert.equal(delivered.token, "login-recipient-token");
  });

  it("binds token registration to the authenticated authorized device and clears tokens on delete, logout, and device revoke", async () => {
    const env = createEnv(await testPrivateKey);
    const { source, recipient } = await createTwoDevices(env, "tokens@passander.dev");
    const sourceToken = source.accessToken as string;
    const recipientToken = recipient.accessToken as string;

    const register = await req(
      env,
      "POST",
      "/api/v1/devices/fcm-token",
      { token: "source-token-one" },
      sourceToken
    );
    assert.deepEqual(register.json, { registered: true });
    await req(env, "POST", "/api/v1/devices/fcm-token", { token: "source-token-two" }, sourceToken);
    const replaced = await env.DB.prepare(
      "SELECT token FROM device_fcm_tokens WHERE device_id = ? AND user_id = (SELECT id FROM users WHERE email = ?)"
    )
      .bind("device_a", "tokens@passander.dev")
      .first<{ token: string }>();
    assert.equal(replaced?.token, "source-token-two");

    const extraFields = await req(
      env,
      "POST",
      "/api/v1/devices/fcm-token",
      { token: "token", deviceId: "device_b" },
      sourceToken
    );
    assert.equal(extraFields.status, 400);

    const recipientRegister = await req(
      env,
      "POST",
      "/api/v1/devices/fcm-token",
      { token: "recipient-token" },
      recipientToken
    );
    assert.equal(recipientRegister.status, 200);
    await env.DB.prepare("UPDATE devices SET is_authorized = 0 WHERE id = ?").bind("device_b").run();
    const unauthorized = await req(
      env,
      "POST",
      "/api/v1/devices/fcm-token",
      { token: "unauthorized-token" },
      recipientToken
    );
    assert.equal(unauthorized.status, 403);
    let unauthorizedDeliveryCount = 0;
    await withMockFetch(async () => {
      unauthorizedDeliveryCount += 1;
      return Response.json({ name: "unexpected" });
    }, async () => {
      const event = await req(
        env,
        "POST",
        "/api/v1/security/events",
        { eventType: "VAULT_UNLOCKED", eventId: "unauthorized-recipient-event" },
        sourceToken
      );
      assert.equal(event.status, 200);
    });
    assert.equal(unauthorizedDeliveryCount, 0);
    await env.DB.prepare("UPDATE devices SET is_authorized = 1 WHERE id = ?").bind("device_b").run();

    const logout = await req(env, "POST", "/api/v1/auth/logout", undefined, recipientToken);
    assert.equal(logout.status, 200);
    const afterLogout = await env.DB.prepare("SELECT COUNT(*) AS count FROM device_fcm_tokens WHERE device_id = ?")
      .bind("device_b")
      .first<{ count: number }>();
    assert.equal(afterLogout?.count, 0);

    const sourceReauth = await login(env, "tokens@passander.dev", "device_a");
    const reauthRecipient = await login(env, "tokens@passander.dev", "device_b");
    await req(
      env,
      "POST",
      "/api/v1/devices/fcm-token",
      { token: "recipient-token" },
      reauthRecipient.accessToken
    );
    const revoked = await req(
      env,
      "POST",
      "/api/v1/devices/device_b/revoke",
      {},
      sourceReauth.accessToken
    );
    assert.equal(revoked.status, 200);
    const afterRevoke = await env.DB.prepare("SELECT COUNT(*) AS count FROM device_fcm_tokens WHERE device_id = ?")
      .bind("device_b")
      .first<{ count: number }>();
    assert.equal(afterRevoke?.count, 0);
    const revokedRegistration = await req(
      env,
      "POST",
      "/api/v1/devices/fcm-token",
      { token: "new-token" },
      reauthRecipient.accessToken
    );
    assert.equal(revokedRegistration.status, 401);

    const revokeOwnToken = await req(
      env,
      "DELETE",
      "/api/v1/devices/fcm-token",
      undefined,
      sourceReauth.accessToken
    );
    assert.deepEqual(revokeOwnToken.json, { registered: false });
    assert.equal(
      (await env.DB.prepare("SELECT COUNT(*) AS count FROM device_fcm_tokens WHERE device_id = ?")
        .bind("device_a")
        .first<{ count: number }>())?.count,
      0
    );
  });

  it("persists privacy-safe data-only messages before sending, excludes the source, dedupes event IDs, and supports catch-up", async () => {
    const env = createEnv(await testPrivateKey);
    const { source, recipient } = await createTwoDevices(env, "fanout@passander.dev");
    const additionalRecipient = await login(env, "fanout@passander.dev", "device_c");
    await env.DB.prepare("DELETE FROM security_notifications").run();
    await req(env, "POST", "/api/v1/devices/fcm-token", { token: "source-token" }, source.accessToken);
    await req(env, "POST", "/api/v1/devices/fcm-token", { token: "recipient-token" }, recipient.accessToken);
    await req(
      env,
      "POST",
      "/api/v1/devices/fcm-token",
      { token: "third-recipient-token" },
      additionalRecipient.accessToken
    );
    const sends: Array<Record<string, any>> = [];

    await withMockFetch(async (_input, init) => {
      const body = JSON.parse(String(init?.body)) as Record<string, any>;
      const message = body.message as Record<string, any>;
      const data = message.data as Record<string, string>;
      const stored = await env.DB.prepare(
        "SELECT id, event_type FROM security_notifications WHERE id = ?"
      )
        .bind(data.eventId)
        .first<{ id: string; event_type: string }>();
      assert.ok(stored, "notification must be durable before FCM send");
      assert.equal(data.type, stored.event_type);
      sends.push(body);
      return Response.json({ name: "projects/passander-test/messages/message-1" });
    }, async () => {
      const body = { eventType: "VAULT_UNLOCKED", eventId: "unlock-event-0001" };
      const accepted = await req(env, "POST", "/api/v1/security/events", body, source.accessToken);
      assert.equal(accepted.status, 200);
      const replay = await req(env, "POST", "/api/v1/security/events", body, source.accessToken);
      assert.equal(replay.status, 200);
    });

    assert.equal(sends.length, 2);
    const messages = sends.map((send) => send.message as Record<string, any>);
    assert.deepEqual(
      new Set(messages.map((message) => message.token)),
      new Set(["recipient-token", "third-recipient-token"])
    );
    for (const message of messages) {
    assert.deepEqual(Object.keys(message.data).sort(), ["eventId", "type"]);
    assert.deepEqual(Object.keys(message).sort(), ["data", "token"]);
    assert.equal(message.data.type, "VAULT_UNLOCKED");
    }
    const history = await req(
      env,
      "GET",
      "/api/v1/security/notifications?after=0",
      undefined,
      recipient.accessToken
    );
    assert.equal(history.json.events.length, 1);
    assert.equal(history.json.events[0].id, messages[0].data.eventId);
    assert.equal(history.json.events[0].eventType, messages[0].data.type);
  });

  it("retries transient FCM send failures without duplicating the durable notification", async () => {
    const env = createEnv(await testPrivateKey);
    const { source, recipient } = await createTwoDevices(env, "retry@passander.dev");
    await req(
      env,
      "POST",
      "/api/v1/devices/fcm-token",
      { token: "retry-recipient-token" },
      recipient.accessToken
    );
    let attempts = 0;
    await withMockFetch(async () => {
      attempts++;
      return attempts === 1
        ? new Response("temporary failure", { status: 503 })
        : Response.json({ name: "projects/passander-test/messages/message-2" });
    }, async () => {
      const result = await req(
        env,
        "POST",
        "/api/v1/security/events",
        { eventType: "VAULT_UNLOCKED", eventId: "retry-event-0001" },
        source.accessToken
      );
      assert.equal(result.status, 200);
    });

    it("pushes vault creation and deletion events after the D1 change batch commits", async () => {
      const env = createEnv(await testPrivateKey, { BULK_DELETE_THRESHOLD: "10" });
      const { source, recipient } = await createTwoDevices(env, "vault-item-push@passander.dev");
      await req(
        env,
        "POST",
        "/api/v1/devices/fcm-token",
        { token: "vault-item-recipient-token" },
        recipient.accessToken
      );
      const deliveredTypes: string[] = [];

      await withMockFetch(async (_input, init) => {
        const request = JSON.parse(String(init?.body)) as Record<string, any>;
        const message = request.message as Record<string, any>;
        const data = message.data as Record<string, string>;
        const stored = await env.DB.prepare(
          "SELECT event_type FROM security_notifications WHERE id = ?"
        )
          .bind(data.eventId)
          .first<{ event_type: string }>();
        assert.ok(stored, "D1 notification must exist before FCM delivery");
        assert.equal(data.type, stored.event_type);
        assert.deepEqual(Object.keys(data).sort(), ["eventId", "type"]);
        deliveredTypes.push(data.type);
        return Response.json({ name: "projects/passander-test/messages/vault-item-message" });
      }, async () => {
        const payload = (suffix: string) => JSON.stringify({ iv: `iv-${suffix}`, ct: `cipher-${suffix}` });
        const created = await req(
          env,
          "POST",
          "/api/v1/vault/sync",
          {
            sinceTimestamp: 0,
            changes: [{ id: "fcm-record", baseVersion: 0, encryptedPayloadJson: payload("create"), deleted: false }],
          },
          source.accessToken
        );
        assert.equal(created.status, 200);
        const deleted = await req(
          env,
          "POST",
          "/api/v1/vault/sync",
          {
            sinceTimestamp: 0,
            changes: [{ id: "fcm-record", baseVersion: 1, encryptedPayloadJson: payload("delete"), deleted: true }],
          },
          source.accessToken
        );
        assert.equal(deleted.status, 200);
      });

      assert.deepEqual(deliveredTypes.sort(), ["VAULT_ITEM_CREATED", "VAULT_ITEM_DELETED"]);
    });

    assert.equal(attempts, 2);
    assert.equal(
      (await env.DB.prepare(
        "SELECT COUNT(*) AS count FROM security_notifications WHERE event_type = 'VAULT_UNLOCKED' AND recipient_device_id = 'device_b'"
      ).first<{ count: number }>())?.count,
      1
    );
  });

  it("removes a token only for FCM UNREGISTERED responses, not other permanent-looking errors", async () => {
    const env = createEnv(await testPrivateKey);
    const { source, recipient } = await createTwoDevices(env, "invalid-token@passander.dev");
    await req(
      env,
      "POST",
      "/api/v1/devices/fcm-token",
      { token: "invalid-token" },
      recipient.accessToken
    );
    let fcmStatus = "INVALID_ARGUMENT";

    await withMockFetch(async () => {
      return new Response(JSON.stringify({ error: { status: fcmStatus } }), {
        status: 404,
        headers: { "Content-Type": "application/json" },
      });
    }, async () => {
      await req(
        env,
        "POST",
        "/api/v1/security/events",
        { eventType: "VAULT_UNLOCKED", eventId: "invalid-argument-event" },
        source.accessToken
      );
      assert.equal(
        (await env.DB.prepare("SELECT COUNT(*) AS count FROM device_fcm_tokens WHERE token = ?")
          .bind("invalid-token")
          .first<{ count: number }>())?.count,
        1
      );

      fcmStatus = "UNREGISTERED";
      await req(
        env,
        "POST",
        "/api/v1/security/events",
        { eventType: "VAULT_UNLOCKED", eventId: "unregistered-event" },
        source.accessToken
      );
    });

    assert.equal(
      (await env.DB.prepare("SELECT COUNT(*) AS count FROM device_fcm_tokens WHERE token = ?")
        .bind("invalid-token")
        .first<{ count: number }>())?.count,
      0
    );
  });

  it("sends critical security notices at high priority without letting delivery failures weaken cooldown or revocation", async () => {
    const env = createEnv(await testPrivateKey, { BULK_DELETE_THRESHOLD: "1" });
    const { source, recipient } = await createTwoDevices(env, "critical@passander.dev");
    await req(
      env,
      "POST",
      "/api/v1/devices/fcm-token",
      { token: "critical-recipient-token" },
      recipient.accessToken
    );
    let criticalSend: Record<string, any> | null = null;
    await withMockFetch(async (_input, init) => {
      criticalSend = JSON.parse(String(init?.body)) as Record<string, any>;
      return new Response("FCM unavailable", { status: 503 });
    }, async () => {
      const payload = (suffix: string) => JSON.stringify({ iv: `iv-${suffix}`, ct: `cipher-${suffix}` });
      const created = await req(
        env,
        "POST",
        "/api/v1/vault/sync",
        {
          sinceTimestamp: 0,
          changes: [{ id: "critical-record", baseVersion: 0, encryptedPayloadJson: payload("create"), deleted: false }],
        },
        source.accessToken
      );
      assert.equal(created.status, 200);

      const deleted = await req(
        env,
        "POST",
        "/api/v1/vault/sync",
        {
          sinceTimestamp: 0,
          changes: [{ id: "critical-record", baseVersion: 1, encryptedPayloadJson: payload("delete"), deleted: true }],
        },
        source.accessToken
      );
      assert.equal(deleted.status, 423);
      assert.equal(deleted.json.code, "SECURITY_COOLDOWN");
    });

    assert.ok(criticalSend);
    const criticalMessage = (criticalSend as Record<string, any>).message as Record<string, any>;
    assert.deepEqual(criticalMessage.data.type, "BULK_DELETE_DETECTED");
    assert.equal(criticalMessage.android.priority, "HIGH");
    const revokedSession = await req(env, "GET", "/api/v1/devices", undefined, source.accessToken);
    assert.equal(revokedSession.status, 401);
    assert.equal(revokedSession.json.code, "SESSION_REVOKED");
    const persistedIncident = await env.DB.prepare(
      "SELECT COUNT(*) AS count FROM security_notifications WHERE event_type = 'BULK_DELETE_DETECTED' AND high_priority = 1"
    ).first<{ count: number }>();
    assert.equal(persistedIncident?.count, 2);
    const cooldown = await env.DB.prepare(
      "SELECT bulk_delete_cooldown_until FROM account_security_state WHERE user_id = (SELECT id FROM users WHERE email = ?)"
    )
      .bind("critical@passander.dev")
      .first<{ bulk_delete_cooldown_until: number }>();
    assert.ok((cooldown?.bulk_delete_cooldown_until ?? 0) > Date.now());
  });

  it("persists and high-priority-pushes an account-wide emergency lock after revoking sessions", async () => {
    const env = createEnv(await testPrivateKey);
    const { source, recipient } = await createTwoDevices(env, "emergency-lock-push@passander.dev");
    await req(
      env,
      "POST",
      "/api/v1/devices/fcm-token",
      { token: "emergency-lock-recipient-token" },
      recipient.accessToken
    );
    let message: Record<string, any> | null = null;
    await withMockFetch(async (_input, init) => {
      const request = JSON.parse(String(init?.body)) as Record<string, any>;
      message = request.message as Record<string, any>;
      const data = (message as Record<string, any>).data as Record<string, string>;
      const stored = await env.DB.prepare(
        "SELECT id, event_type, high_priority FROM security_notifications WHERE id = ?"
      )
        .bind(data.eventId)
        .first<{ id: string; event_type: string; high_priority: number }>();
      assert.equal(stored?.event_type, "EMERGENCY_LOCK");
      assert.equal(stored?.high_priority, 1);
      return Response.json({ name: "projects/passander-test/messages/emergency-lock-message" });
    }, async () => {
      const locked = await req(
        env,
        "POST",
        "/api/v1/security/emergency-lock",
        { revokeOtherDevices: false, targetDeviceIds: [] },
        source.accessToken
      );
      assert.equal(locked.status, 200);
      assert.equal(locked.json.emergencyLocked, true);
    });

    assert.ok(message);
    const push = message as Record<string, any>;
    assert.deepEqual(Object.keys(push.data).sort(), ["eventId", "type"]);
    assert.equal(push.data.type, "EMERGENCY_LOCK");
    assert.equal(push.android.priority, "HIGH");
    assert.equal((await req(env, "GET", "/api/v1/devices", undefined, recipient.accessToken)).status, 401);
  });
});
