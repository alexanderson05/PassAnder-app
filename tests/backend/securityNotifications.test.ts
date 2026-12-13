import assert from "node:assert/strict";
import { describe, it } from "node:test";
import worker from "../../workers/src/index.ts";
import type { WorkerEnv } from "../../workers/src/types.ts";
import { SqliteD1Adapter } from "./d1Mock.ts";

const verifier = "security_test_account_auth_verifier_123";

function createEnv(extra: Partial<WorkerEnv> = {}): WorkerEnv {
  return {
    DB: new SqliteD1Adapter(),
    ENVIRONMENT: "test",
    EMAIL_VERIFICATION_DISABLED: "true",
    ACCESS_TOKEN_TTL_SECONDS: "900",
    REFRESH_TOKEN_TTL_SECONDS: "2592000",
    JWT_SIGNING_SECRET: "test_jwt_signing_secret_minimum_32_bytes_1234",
    TOTP_ENCRYPTION_KEY: "test_totp_encryption_key_32_bytes_5678",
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
  const headers: Record<string, string> = { "Content-Type": "application/json" };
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

async function createAccount(env: WorkerEnv, email: string, deviceId: string): Promise<Record<string, any>> {
  const result = await req(env, "POST", "/api/v1/auth/register", {
    email,
    accountAuthVerifier: verifier,
    deviceId,
    deviceName: `Name ${deviceId}`,
  });
  assert.equal(result.status, 201);
  return result.json;
}

async function login(env: WorkerEnv, email: string, deviceId: string): Promise<Record<string, any>> {
  const result = await req(env, "POST", "/api/v1/auth/login", {
    email,
    accountAuthVerifier: verifier,
    deviceId,
    deviceName: `Name ${deviceId}`,
  });
  assert.equal(result.status, 200);
  return result.json;
}

async function sync(
  env: WorkerEnv,
  token: string,
  changes: Array<Record<string, unknown>>
): Promise<{ status: number; json: Record<string, any> }> {
  return req(env, "POST", "/api/v1/vault/sync", { sinceTimestamp: 0, changes }, token);
}

describe("Persistent security notifications", () => {
  it("notifies other devices on new-device login and persists idempotent unlock events per recipient", async () => {
    const env = createEnv();
    const email = "notice@passander.dev";
    await createAccount(env, email, "device_a");
    const loginA = await login(env, email, "device_a");
    const loginB = await login(env, email, "device_b");

    const newDeviceNotice = await req(
      env,
      "GET",
      "/api/v1/security/notifications?after=0",
      undefined,
      loginA.accessToken
    );
    assert.equal(newDeviceNotice.json.events.length, 1);
    assert.equal(newDeviceNotice.json.events[0].eventType, "NEW_DEVICE_LOGIN");
    assert.equal(newDeviceNotice.json.events[0].deviceId, "device_b");
    assert.equal(newDeviceNotice.json.events[0].deviceName, "Name device_b");
    assert.equal(newDeviceNotice.json.events[0].recipientDeviceName, "Name device_a");
    assert.equal(newDeviceNotice.json.events[0].isRead, false);
    assert.equal(newDeviceNotice.json.events[0].highPriority, false);

    const sourceInbox = await req(
      env,
      "GET",
      "/api/v1/security/notifications?after=0",
      undefined,
      loginB.accessToken
    );
    assert.equal(sourceInbox.json.events.length, 0);

    const eventBody = { eventType: "VAULT_UNLOCKED", eventId: "persisted-uuid-001" };
    const accepted = await req(env, "POST", "/api/v1/security/events", eventBody, loginA.accessToken);
    assert.equal(accepted.status, 200);
    const replay = await req(env, "POST", "/api/v1/security/events", eventBody, loginA.accessToken);
    assert.equal(replay.status, 200);
    assert.equal(replay.json.eventId, eventBody.eventId);
    assert.equal(
      (await env.DB.prepare("SELECT COUNT(*) AS count FROM security_events WHERE event_type = ?")
        .bind("VAULT_UNLOCKED")
        .first<{ count: number }>())?.count,
      1
    );

    const invalid = await req(
      env,
      "POST",
      "/api/v1/security/events",
      { eventType: "VAULT_UNLOCKED", eventId: "x", payload: "must-not-be-accepted" },
      loginA.accessToken
    );
    assert.equal(invalid.status, 400);

    const notifications = await req(
      env,
      "GET",
      "/api/v1/security/notifications?after=0",
      undefined,
      loginB.accessToken
    );
    const unlockNotices = notifications.json.events.filter(
      (event: Record<string, unknown>) => event.eventType === "VAULT_UNLOCKED"
    );
    assert.equal(unlockNotices.length, 1);
    assert.equal(unlockNotices[0].deviceId, "device_a");
    assert.equal(unlockNotices[0].isRead, false);
    assert.equal(unlockNotices[0].highPriority, false);
    assert.equal(
      Object.keys(unlockNotices[0]).sort().join(","),
      "createdAt,description,deviceId,deviceName,eventType,highPriority,id,isRead,recipientDeviceName"
    );

    const marked = await req(
      env,
      "POST",
      `/api/v1/security/notifications/${encodeURIComponent(unlockNotices[0].id)}/read`,
      {},
      loginB.accessToken
    );
    assert.equal(marked.status, 200);
    const markedAgain = await req(
      env,
      "POST",
      `/api/v1/security/notifications/${encodeURIComponent(unlockNotices[0].id)}/read`,
      {},
      loginB.accessToken
    );
    assert.equal(markedAgain.status, 200);
    assert.equal(markedAgain.json.isRead, true);
    const afterRead = await req(
      env,
      "GET",
      `/api/v1/security/notifications?after=${unlockNotices[0].createdAt - 1}`,
      undefined,
      loginB.accessToken
    );
    assert.equal(
      afterRead.json.events.find((event: Record<string, unknown>) => event.id === unlockNotices[0].id).isRead,
      true
    );
    const wrongDeviceRead = await req(
      env,
      "POST",
      `/api/v1/security/notifications/${encodeURIComponent(unlockNotices[0].id)}/read`,
      {},
      loginA.accessToken
    );
    assert.equal(wrongDeviceRead.status, 404);
  });

  it("emits create/delete notices only for committed state transitions and protects against duplicate/conflicted deletes", async () => {
    const env = createEnv();
    const email = "transitions@passander.dev";
    await createAccount(env, email, "transition_a");
    const loginA = await login(env, email, "transition_a");
    const loginB = await login(env, email, "transition_b");
    const tokenA = loginA.accessToken as string;
    const tokenB = loginB.accessToken as string;
    const payload = (suffix: string) => `{"iv":"iv-${suffix}","ct":"cipher-${suffix}"}`;

    const create1 = await sync(env, tokenA, [
      { id: "record_1", baseVersion: 0, encryptedPayloadJson: payload("one"), deleted: false },
    ]);
    assert.equal(create1.status, 200);
    assert.deepEqual(create1.json.appliedIds, ["record_1"]);
    const replayCreate = await sync(env, tokenA, [
      { id: "record_1", baseVersion: 0, encryptedPayloadJson: payload("one"), deleted: false },
    ]);
    assert.equal(replayCreate.status, 200);
    assert.equal(replayCreate.json.conflicts.length, 0);
    assert.equal(
      (await env.DB.prepare("SELECT COUNT(*) AS count FROM security_notifications WHERE event_type = ?")
        .bind("VAULT_ITEM_CREATED")
        .first<{ count: number }>())?.count,
      1
    );

    const create2 = await sync(env, tokenA, [
      { id: "record_2", baseVersion: 0, encryptedPayloadJson: payload("two"), deleted: false },
    ]);
    assert.equal(create2.status, 200);
    assert.equal(
      (await env.DB.prepare("SELECT COUNT(*) AS count FROM security_notifications WHERE event_type = ?")
        .bind("VAULT_ITEM_CREATED")
        .first<{ count: number }>())?.count,
      2
    );

    const firstDelete = await sync(env, tokenA, [
      { id: "record_1", baseVersion: 1, encryptedPayloadJson: payload("delete-one"), deleted: true },
    ]);
    assert.equal(firstDelete.status, 200);
    const replayDelete = await sync(env, tokenA, [
      { id: "record_1", baseVersion: 1, encryptedPayloadJson: payload("delete-one"), deleted: true },
    ]);
    assert.equal(replayDelete.status, 200);
    assert.equal(replayDelete.json.conflicts.length, 0);

    const conflictDelete = await sync(env, tokenB, [
      { id: "record_1", baseVersion: 1, encryptedPayloadJson: payload("other-delete"), deleted: true },
    ]);
    assert.equal(conflictDelete.status, 200);
    assert.equal(conflictDelete.json.conflicts.length, 1);

    const invalidDelete = await sync(env, tokenB, [
      { id: "record_2", baseVersion: 1, encryptedPayloadJson: "not-encrypted-json", deleted: true },
    ]);
    assert.equal(invalidDelete.status, 400);

    const transitionsAfterReplay = await env.DB.prepare(
      "SELECT COUNT(*) AS count FROM vault_delete_transitions"
    ).first<{ count: number }>();
    assert.equal(transitionsAfterReplay?.count, 1);
    assert.equal(
      (await env.DB.prepare("SELECT COUNT(*) AS count FROM security_notifications WHERE event_type = ?")
        .bind("VAULT_ITEM_DELETED")
        .first<{ count: number }>())?.count,
      1
    );
    const stillActive = await req(env, "GET", "/api/v1/devices", undefined, tokenA);
    assert.equal(stillActive.status, 200);

    const secondDelete = await sync(env, tokenB, [
      { id: "record_2", baseVersion: 1, encryptedPayloadJson: payload("delete-two"), deleted: true },
    ]);
    assert.equal(secondDelete.status, 423);
    assert.equal(secondDelete.json.code, "SECURITY_COOLDOWN");
    assert.match(secondDelete.json.error, /Sessions were signed out/);
    const transitionCount = await env.DB.prepare(
      "SELECT COUNT(*) AS count FROM vault_delete_transitions"
    ).first<{ count: number }>();
    assert.equal(transitionCount?.count, 2);

    const oldTokenA = await req(env, "GET", "/api/v1/devices", undefined, tokenA);
    const oldTokenB = await req(env, "GET", "/api/v1/devices", undefined, tokenB);
    assert.equal(oldTokenA.status, 401);
    assert.equal(oldTokenB.status, 401);
    assert.equal(oldTokenA.json.code, "SESSION_REVOKED");

    const loginDuringCooldown = await req(env, "POST", "/api/v1/auth/login", {
      email,
      accountAuthVerifier: verifier,
      deviceId: "transition_a",
    });
    assert.equal(loginDuringCooldown.status, 429);
    assert.equal(loginDuringCooldown.json.code, "BULK_DELETE_COOLDOWN");

    const refreshDuringCooldown = await req(env, "POST", "/api/v1/auth/refresh", {
      refreshToken: loginA.refreshToken,
      deviceId: "transition_a",
    });
    assert.equal(refreshDuringCooldown.status, 401);
    const refreshDeviceB = await req(env, "POST", "/api/v1/auth/refresh", {
      refreshToken: loginB.refreshToken,
      deviceId: "transition_b",
    });
    assert.equal(refreshDeviceB.status, 401);
    const user = await env.DB.prepare("SELECT id FROM users WHERE email = ?")
      .bind(email)
      .first<{ id: string }>();
    const sessions = await env.DB.prepare(
      "SELECT revoked_at FROM sessions WHERE user_id = ?"
    )
      .bind(user?.id)
      .all<{ revoked_at: number | null }>();
    assert.ok(sessions.results.length >= 2);
    assert.equal(sessions.results.every((session) => session.revoked_at !== null), true);

    const incident = await env.DB.prepare(
      "SELECT COUNT(*) AS count FROM security_incidents WHERE event_type = 'BULK_DELETE_DETECTED'"
    ).first<{ count: number }>();
    assert.equal(incident?.count, 1);
    const criticalNotice = await env.DB.prepare(
      "SELECT COUNT(*) AS count FROM security_notifications WHERE event_type = 'BULK_DELETE_DETECTED' AND high_priority = 1"
    ).first<{ count: number }>();
    assert.equal(criticalNotice?.count, 2);
  });

  it("allows login and notification retrieval after the configured cooldown expires", async () => {
    const env = createEnv({ BULK_DELETE_COOLDOWN_MS: "60000" });
    const email = "expiry@passander.dev";
    await createAccount(env, email, "expiry_a");
    const loginA = await login(env, email, "expiry_a");
    await login(env, email, "expiry_b");
    const payload = (suffix: string) => `{"iv":"iv-${suffix}","ct":"cipher-${suffix}"}`;

    await sync(env, loginA.accessToken, [
      { id: "expiry_1", baseVersion: 0, encryptedPayloadJson: payload("a"), deleted: false },
    ]);
    await sync(env, loginA.accessToken, [
      { id: "expiry_2", baseVersion: 0, encryptedPayloadJson: payload("b"), deleted: false },
    ]);
    await sync(env, loginA.accessToken, [
      { id: "expiry_1", baseVersion: 1, encryptedPayloadJson: payload("da"), deleted: true },
    ]);
    await sync(env, loginA.accessToken, [
      { id: "expiry_2", baseVersion: 1, encryptedPayloadJson: payload("db"), deleted: true },
    ]);

    const locked = await req(env, "POST", "/api/v1/auth/login", {
      email,
      accountAuthVerifier: verifier,
      deviceId: "expiry_a",
    });
    assert.equal(locked.json.code, "BULK_DELETE_COOLDOWN");
    const newDeviceLocked = await req(env, "POST", "/api/v1/auth/login", {
      email,
      accountAuthVerifier: verifier,
      deviceId: "expiry_new_device",
    });
    assert.equal(newDeviceLocked.status, 429);
    assert.equal(newDeviceLocked.json.code, "BULK_DELETE_COOLDOWN");
    const deviceCountDuringCooldown = await env.DB.prepare(
      "SELECT COUNT(*) AS count FROM devices WHERE user_id = (SELECT id FROM users WHERE email = ?)"
    )
      .bind(email)
      .first<{ count: number }>();
    assert.equal(deviceCountDuringCooldown?.count, 2);

    await env.DB.prepare(
      "UPDATE account_security_state SET bulk_delete_cooldown_until = ? WHERE user_id = (SELECT id FROM users WHERE email = ?)"
    )
      .bind(Date.now() - 1, email)
      .run();
    const relogin = await login(env, email, "expiry_a");
    const notices = await req(
      env,
      "GET",
      "/api/v1/security/notifications?after=0",
      undefined,
      relogin.accessToken
    );
    assert.equal(
      notices.json.events.some((event: Record<string, unknown>) => event.highPriority === true),
      true
    );
    const newDeviceLogin = await login(env, email, "expiry_new_device");
    assert.equal(newDeviceLogin.isNewDevice, true);
    const devices = await req(env, "GET", "/api/v1/devices", undefined, newDeviceLogin.accessToken);
    assert.equal(devices.json.devices.length, 3);
  });

  it("does not trigger cooldown when successful deletes are outside the rolling window", async () => {
    const env = createEnv({ BULK_DELETE_WINDOW_MS: "100" });
    const email = "window-expired@passander.dev";
    await createAccount(env, email, "window_a");
    const loginA = await login(env, email, "window_a");
    const loginB = await login(env, email, "window_b");
    const payload = (suffix: string) => `{"iv":"iv-${suffix}","ct":"cipher-${suffix}"}`;

    await sync(env, loginA.accessToken, [
      { id: "window_1", baseVersion: 0, encryptedPayloadJson: payload("a"), deleted: false },
    ]);
    await sync(env, loginA.accessToken, [
      { id: "window_2", baseVersion: 0, encryptedPayloadJson: payload("b"), deleted: false },
    ]);
    const firstDelete = await sync(env, loginA.accessToken, [
      { id: "window_1", baseVersion: 1, encryptedPayloadJson: payload("da"), deleted: true },
    ]);
    assert.equal(firstDelete.status, 200);

    await new Promise((resolve) => setTimeout(resolve, 150));
    const secondDelete = await sync(env, loginB.accessToken, [
      { id: "window_2", baseVersion: 1, encryptedPayloadJson: payload("db"), deleted: true },
    ]);
    assert.equal(secondDelete.status, 200);
    assert.notEqual(secondDelete.json.code, "SECURITY_COOLDOWN");
    assert.equal((await req(env, "GET", "/api/v1/devices", undefined, loginA.accessToken)).status, 200);
    const incidents = await env.DB.prepare(
      "SELECT COUNT(*) AS count FROM security_incidents WHERE user_id = (SELECT id FROM users WHERE email = ?)"
    )
      .bind(email)
      .first<{ count: number }>();
    assert.equal(incidents?.count, 0);
  });

  it("handles concurrent successful deletes without duplicate incidents or surviving sessions", async () => {
    const env = createEnv();
    const email = "concurrent-delete@passander.dev";
    await createAccount(env, email, "concurrent_a");
    const loginA = await login(env, email, "concurrent_a");
    const loginB = await login(env, email, "concurrent_b");
    const payload = (suffix: string) => `{"iv":"iv-${suffix}","ct":"cipher-${suffix}"}`;

    await sync(env, loginA.accessToken, [
      { id: "concurrent_1", baseVersion: 0, encryptedPayloadJson: payload("a"), deleted: false },
    ]);
    await sync(env, loginA.accessToken, [
      { id: "concurrent_2", baseVersion: 0, encryptedPayloadJson: payload("b"), deleted: false },
    ]);

    const [deleteA, deleteB] = await Promise.all([
      sync(env, loginA.accessToken, [
        { id: "concurrent_1", baseVersion: 1, encryptedPayloadJson: payload("da"), deleted: true },
      ]),
      sync(env, loginB.accessToken, [
        { id: "concurrent_2", baseVersion: 1, encryptedPayloadJson: payload("db"), deleted: true },
      ]),
    ]);
    assert.ok([deleteA.status, deleteB.status].includes(423));
    assert.ok([200, 423].includes(deleteA.status));
    assert.ok([200, 423].includes(deleteB.status));

    const transitions = await env.DB.prepare(
      "SELECT COUNT(*) AS count FROM vault_delete_transitions WHERE user_id = (SELECT id FROM users WHERE email = ?)"
    )
      .bind(email)
      .first<{ count: number }>();
    assert.equal(transitions?.count, 2);
    const incidents = await env.DB.prepare(
      "SELECT COUNT(*) AS count FROM security_incidents WHERE user_id = (SELECT id FROM users WHERE email = ?)"
    )
      .bind(email)
      .first<{ count: number }>();
    assert.equal(incidents?.count, 1);
    assert.equal((await req(env, "GET", "/api/v1/devices", undefined, loginA.accessToken)).status, 401);
    assert.equal((await req(env, "GET", "/api/v1/devices", undefined, loginB.accessToken)).status, 401);
  });

  it("uses a compound notification cursor for same-timestamp events and retains legacy inclusive timestamp behavior", async () => {
    const env = createEnv();
    const email = "notification-cursor@passander.dev";
    await createAccount(env, email, "cursor_a");
    const loginA = await login(env, email, "cursor_a");
    const loginB = await login(env, email, "cursor_b");

    const timestamp = 1700000000000;
    await env.DB.prepare(
      `INSERT INTO security_notifications
       (id, user_id, recipient_device_id, event_type, device_id, device_name, description, created_at, is_read, high_priority)
       VALUES (?, (SELECT id FROM users WHERE email = ?), ?, 'TEST_CURSOR', 'cursor_a', 'Name cursor_a', 'first tie', ?, 0, 0)`
    ).bind("tie:a", email, "cursor_b", timestamp).run();
    await env.DB.prepare(
      `INSERT INTO security_notifications
       (id, user_id, recipient_device_id, event_type, device_id, device_name, description, created_at, is_read, high_priority)
       VALUES (?, (SELECT id FROM users WHERE email = ?), ?, 'TEST_CURSOR', 'cursor_a', 'Name cursor_a', 'second tie', ?, 0, 0)`
    ).bind("tie:b", email, "cursor_b", timestamp).run();

    const legacy = await req(
      env,
      "GET",
      `/api/v1/security/notifications?afterCreatedAt=${timestamp}`,
      undefined,
      loginB.accessToken
    );
    assert.equal(legacy.status, 200);
    assert.equal(
      legacy.json.events.filter((event: Record<string, unknown>) => event.eventType === "TEST_CURSOR").length,
      2
    );
    assert.deepEqual(legacy.json.nextCursor, { createdAt: timestamp, id: "tie:b" });

    const firstPage = await req(
      env,
      "GET",
      "/api/v1/security/notifications",
      undefined,
      loginB.accessToken
    );
    assert.equal(firstPage.status, 200);
    assert.deepEqual(firstPage.json.nextCursor, { createdAt: timestamp, id: "tie:b" });
    const ties = firstPage.json.events.filter((event: Record<string, unknown>) => event.eventType === "TEST_CURSOR");
    assert.deepEqual(ties.map((event: Record<string, unknown>) => event.id), ["tie:a", "tie:b"]);

    const first = ties[0];
    const afterFirst = await req(
      env,
      "GET",
      `/api/v1/security/notifications?afterCreatedAt=${timestamp}&afterId=${encodeURIComponent(String(first.id))}`,
      undefined,
      loginB.accessToken
    );
    assert.equal(afterFirst.status, 200);
    assert.deepEqual(
      afterFirst.json.events
        .filter((event: Record<string, unknown>) => event.eventType === "TEST_CURSOR")
        .map((event: Record<string, unknown>) => event.id),
      ["tie:b"]
    );
    assert.deepEqual(afterFirst.json.nextCursor, { createdAt: timestamp, id: "tie:b" });

    const finalPage = await req(
      env,
      "GET",
      `/api/v1/security/notifications?afterCreatedAt=${timestamp}&afterId=tie%3Ab`,
      undefined,
      loginB.accessToken
    );
    assert.equal(finalPage.status, 200);
    assert.deepEqual(finalPage.json.events, []);
    assert.equal(finalPage.json.nextCursor, null);
  });

  it("keeps incident and session revocation intact when notification storage fails", async () => {
    const env = createEnv();
    const email = "notification-failure@passander.dev";
    await createAccount(env, email, "failure_a");
    const loginA = await login(env, email, "failure_a");
    await login(env, email, "failure_b");
    const payload = (suffix: string) => `{"iv":"iv-${suffix}","ct":"cipher-${suffix}"}`;

    await sync(env, loginA.accessToken, [
      { id: "failure_1", baseVersion: 0, encryptedPayloadJson: payload("a"), deleted: false },
      { id: "failure_2", baseVersion: 0, encryptedPayloadJson: payload("b"), deleted: false },
    ]);
    await sync(env, loginA.accessToken, [
      { id: "failure_1", baseVersion: 1, encryptedPayloadJson: payload("da"), deleted: true },
    ]);
    await env.DB.prepare("DROP TABLE security_notifications").run();
    const secondDelete = await sync(env, loginA.accessToken, [
      { id: "failure_2", baseVersion: 1, encryptedPayloadJson: payload("db"), deleted: true },
    ]);
    assert.equal(secondDelete.status, 423);
    assert.equal(secondDelete.json.code, "SECURITY_COOLDOWN");

    const incident = await env.DB.prepare(
      "SELECT COUNT(*) AS count FROM security_incidents WHERE user_id = (SELECT id FROM users WHERE email = ?)"
    ).bind(email).first<{ count: number }>();
    assert.equal(incident?.count, 1);
    const activeSessions = await env.DB.prepare(
      "SELECT COUNT(*) AS count FROM sessions WHERE user_id = (SELECT id FROM users WHERE email = ?) AND revoked_at IS NULL"
    ).bind(email).first<{ count: number }>();
    assert.equal(activeSessions?.count, 0);
  });

  it("creates a new concurrent login device once and emits only one session family per request", async () => {
    const env = createEnv();
    const email = "concurrent-login@passander.dev";
    await createAccount(env, email, "login_a");
    const [loginA, loginB] = await Promise.all([
      login(env, email, "login_new"),
      login(env, email, "login_new"),
    ]);
    assert.deepEqual([loginA.isNewDevice, loginB.isNewDevice].sort(), [false, true]);
    assert.equal(loginA.accessToken !== loginB.accessToken, true);
    const deviceCount = await env.DB.prepare(
      "SELECT COUNT(*) AS count FROM devices WHERE user_id = (SELECT id FROM users WHERE email = ?)"
    ).bind(email).first<{ count: number }>();
    assert.equal(deviceCount?.count, 2);
  });
});
