import type { AuthContext, D1PreparedStatementCompat, WorkerEnv } from "../types.ts";
import { randomId, sha256Hex } from "../crypto/security.ts";
import { authenticateRequest, errorResponse, jsonResponse } from "../middleware/rateLimit.ts";
import { deliverNotificationsForEvent } from "./fcm.ts";

export const BULK_DELETE_DESCRIPTION = "Unusual vault deletion activity was detected. All sessions were signed out.";

function getPositiveSetting(value: string | undefined, fallback: number, max: number): number {
  const parsed = Number(value);
  return Number.isSafeInteger(parsed) && parsed > 0 && parsed <= max ? parsed : fallback;
}

export function getBulkDeleteSettings(env: WorkerEnv): {
  threshold: number;
  windowMs: number;
  cooldownMs: number;
} {
  return {
    threshold: getPositiveSetting(env.BULK_DELETE_THRESHOLD, 2, 1000),
    windowMs: getPositiveSetting(env.BULK_DELETE_WINDOW_MS, 15 * 60 * 1000, 30 * 24 * 60 * 60 * 1000),
    cooldownMs: getPositiveSetting(env.BULK_DELETE_COOLDOWN_MS, 15 * 60 * 1000, 30 * 24 * 60 * 60 * 1000),
  };
}

export async function insertNotificationForDevices(
  env: WorkerEnv,
  input: {
    id: string;
    userId: string;
    eventType: string;
    sourceDeviceId: string;
    sourceDeviceName: string;
    description: string;
    createdAt: number;
    highPriority?: boolean;
    includeSource?: boolean;
    activeOnly?: boolean;
  }
): Promise<void> {
  const sourceClause = input.includeSource ? "" : "AND d.id != ?";
  const activeClause = input.activeOnly === false ? "" : "AND d.is_authorized = 1 AND d.is_revoked = 0";
  const values: unknown[] = [
    input.id,
    input.userId,
    input.eventType,
    input.sourceDeviceId,
    input.sourceDeviceName,
    input.description,
    input.createdAt,
    input.highPriority ? 1 : 0,
    input.userId,
  ];
  if (!input.includeSource) values.push(input.sourceDeviceId);
  const inserted = await env.DB.prepare(
    `INSERT OR IGNORE INTO security_notifications
       (id, user_id, recipient_device_id, event_type, device_id, device_name, description, created_at, is_read, high_priority)
     SELECT ? || ':' || d.id, ?, d.id, ?, ?, ?, ?, ?, 0, ?
     FROM devices d
     WHERE d.user_id = ? ${activeClause} ${sourceClause}`
  )
    .bind(...values)
    .run();
  if (inserted.meta?.changes) await deliverNotificationsForEvent(env, input.id);
}

export function emitVaultNotificationFromBatch(
  env: WorkerEnv,
  input: {
    eventId: string;
    userId: string;
    sourceDeviceId: string;
    eventType: "VAULT_ITEM_CREATED" | "VAULT_ITEM_DELETED";
    description: string;
    createdAt: number;
  }
): D1PreparedStatementCompat {
  // The preceding statement in the same D1 batch is the conditional record write.
  return env.DB.prepare(
    `INSERT OR IGNORE INTO security_notifications
       (id, user_id, recipient_device_id, event_type, device_id, device_name, description, created_at, is_read, high_priority)
     SELECT ? || ':' || d.id, ?, d.id, ?, ?, s.device_name, ?, ?, 0, 0
     FROM devices d
     JOIN devices s ON s.id = ? AND s.user_id = d.user_id
     WHERE d.user_id = ? AND d.id != ? AND d.is_authorized = 1 AND d.is_revoked = 0`
  ).bind(
    input.eventId,
    input.userId,
    input.eventType,
    input.sourceDeviceId,
    input.description,
    input.createdAt,
    input.sourceDeviceId,
    input.userId,
    input.sourceDeviceId
  );
}

export async function handlePostUnlockEvent(request: Request, env: WorkerEnv): Promise<Response> {
  const { auth, error } = await authenticateRequest(request, env);
  if (error || !auth) return error!;

  let body: { eventType?: unknown; eventId?: unknown };
  try {
    body = await request.json();
  } catch {
    return errorResponse("Invalid JSON body", "BAD_REQUEST", 400);
  }

  if (
    !body ||
    typeof body !== "object" ||
    Array.isArray(body) ||
    body.eventType !== "VAULT_UNLOCKED" ||
    Object.keys(body).some((key) => key !== "eventType" && key !== "eventId")
  ) {
    return errorResponse("Unsupported security event", "INVALID_EVENT", 400);
  }
  if (
    body.eventId !== undefined &&
    (typeof body.eventId !== "string" ||
      body.eventId.length < 8 ||
      body.eventId.length > 128 ||
      !/^[A-Za-z0-9._:-]+$/.test(body.eventId))
  ) {
    return errorResponse("Invalid event ID", "INVALID_EVENT_ID", 400);
  }

  const device = await env.DB.prepare("SELECT device_name FROM devices WHERE id = ? AND user_id = ?")
    .bind(auth.deviceId, auth.userId)
    .first<{ device_name: string }>();
  const eventId = body.eventId === undefined ? randomId("evt") : `client:${auth.userId}:${body.eventId}`;
  const createdAt = Date.now();
  const ipAddress = request.headers.get("CF-Connecting-IP") || "0.0.0.0";
  const ipHash = (await sha256Hex(ipAddress)).slice(0, 16);
  await env.DB.prepare(
    `INSERT OR IGNORE INTO security_events
       (id, user_id, device_id, event_type, description, ip_hash, created_at)
     VALUES (?, ?, ?, 'VAULT_UNLOCKED', 'Vault unlocked on this device', ?, ?)`
  )
    .bind(eventId, auth.userId, auth.deviceId, ipHash, createdAt)
    .run();
  await insertNotificationForDevices(env, {
    id: eventId,
    userId: auth.userId,
    eventType: "VAULT_UNLOCKED",
    sourceDeviceId: auth.deviceId,
    sourceDeviceName: device?.device_name || "Device",
    description: "The vault was unlocked on another device.",
    createdAt,
  });
  return jsonResponse({ accepted: true, eventId: body.eventId ?? eventId, createdAt });
}

export async function handleListNotifications(request: Request, env: WorkerEnv): Promise<Response> {
  const { auth, error } = await authenticateRequest(request, env);
  if (error || !auth) return error!;

  const params = new URL(request.url).searchParams;
  const afterCreatedAtRaw = params.get("afterCreatedAt");
  const afterId = params.get("afterId");
  const legacyAfterRaw = params.get("after");

  let afterCreatedAt: number | null = null;
  let cursorId: string | null = null;

  if (afterCreatedAtRaw !== null) {
    afterCreatedAt = Number(afterCreatedAtRaw);
    if (
      afterCreatedAtRaw.trim() === "" ||
      !Number.isSafeInteger(afterCreatedAt) ||
      afterCreatedAt < 0
    ) {
      return errorResponse("Invalid notification cursor", "BAD_REQUEST", 400);
    }
  } else if (legacyAfterRaw !== null) {
    afterCreatedAt = Number(legacyAfterRaw);
    if (
      legacyAfterRaw.trim() === "" ||
      !Number.isSafeInteger(afterCreatedAt) ||
      afterCreatedAt < 0
    ) {
      return errorResponse("Invalid notification cursor", "BAD_REQUEST", 400);
    }
  }

  if (afterId !== null && afterId.trim() !== "") {
    if (afterCreatedAt === null) {
      return errorResponse("afterId requires afterCreatedAt", "BAD_REQUEST", 400);
    }
    cursorId = afterId;
    if (cursorId.length > 512) {
      return errorResponse("Invalid notification cursor", "BAD_REQUEST", 400);
    }
  }

  const compoundCursor = afterCreatedAt !== null && cursorId !== null;
  const whereClause = compoundCursor
    ? "AND (n.created_at > ? OR (n.created_at = ? AND n.id > ?))"
    : afterCreatedAt !== null
      ? "AND n.created_at >= ?"
      : "";

  let query = env.DB.prepare(
    `SELECT n.id, n.event_type, n.device_id, n.device_name, n.description, n.created_at, n.is_read, n.high_priority,
            recipient.device_name AS recipient_device_name
     FROM security_notifications n
     JOIN devices recipient ON recipient.id = n.recipient_device_id AND recipient.user_id = n.user_id
     WHERE n.user_id = ? AND n.recipient_device_id = ? ${whereClause}
     ORDER BY n.created_at ASC, n.id ASC`
  );
  let rows;
  if (compoundCursor) {
    rows = await query.bind(auth.userId, auth.deviceId, afterCreatedAt, afterCreatedAt, cursorId).all<{
      id: string;
      event_type: string;
      device_id: string;
      device_name: string;
      description: string;
      created_at: number;
      is_read: number;
      high_priority: number;
      recipient_device_name: string;
    }>();
  } else if (afterCreatedAt !== null) {
    rows = await query.bind(auth.userId, auth.deviceId, afterCreatedAt).all<{
      id: string;
      event_type: string;
      device_id: string;
      device_name: string;
      description: string;
      created_at: number;
      is_read: number;
      high_priority: number;
      recipient_device_name: string;
    }>();
  } else {
    rows = await query.bind(auth.userId, auth.deviceId).all<{
      id: string;
      event_type: string;
      device_id: string;
      device_name: string;
      description: string;
      created_at: number;
      is_read: number;
      high_priority: number;
      recipient_device_name: string;
    }>();
  }

  const events = rows.results.map((row) => ({
    id: row.id,
    eventType: row.event_type,
    deviceId: row.device_id,
    deviceName: row.device_name,
    description: row.description,
    createdAt: row.created_at,
    isRead: row.is_read === 1,
    highPriority: row.high_priority === 1,
    recipientDeviceName: row.recipient_device_name,
  }));
  const last = rows.results.length > 0 ? rows.results[rows.results.length - 1] : null;

  return jsonResponse({
    events,
    nextCursor: last ? { createdAt: last.created_at, id: last.id } : null,
  });
}

export async function handleMarkNotificationRead(
  request: Request,
  env: WorkerEnv,
  eventId: string
): Promise<Response> {
  const { auth, error } = await authenticateRequest(request, env);
  if (error || !auth) return error!;

  const result = await env.DB.prepare(
    "UPDATE security_notifications SET is_read = 1 WHERE id = ? AND user_id = ? AND recipient_device_id = ?"
  )
    .bind(eventId, auth.userId, auth.deviceId)
    .run();
  if (!result.meta?.changes) {
    return errorResponse("Notification not found", "NOT_FOUND", 404);
  }
  return jsonResponse({ id: eventId, isRead: true });
}

export async function notifyOtherDevicesOfNewLogin(
  env: WorkerEnv,
  auth: AuthContext,
  deviceName: string,
  createdAt: number
): Promise<void> {
  await insertNotificationForDevices(env, {
    id: `new-device:${auth.sessionId}`,
    userId: auth.userId,
    eventType: "NEW_DEVICE_LOGIN",
    sourceDeviceId: auth.deviceId,
    sourceDeviceName: deviceName,
    description: "A new device signed in to your account.",
    createdAt,
  });
}

export async function triggerBulkDeleteIncident(
  env: WorkerEnv,
  userId: string,
  sourceDeviceId: string,
  now: number
): Promise<boolean> {
  const settings = getBulkDeleteSettings(env);
  const count = await env.DB.prepare(
    "SELECT COUNT(*) AS count FROM vault_delete_transitions WHERE user_id = ? AND created_at > ?"
  )
    .bind(userId, now - settings.windowMs)
    .first<{ count: number }>();
  if ((count?.count ?? 0) < settings.threshold) return false;

  let cooldownUntil = now + settings.cooldownMs;
  const claim = await env.DB.prepare(
    `INSERT INTO account_security_state (user_id, bulk_delete_cooldown_until)
     VALUES (?, ?)
     ON CONFLICT(user_id) DO UPDATE SET bulk_delete_cooldown_until = excluded.bulk_delete_cooldown_until
     WHERE account_security_state.bulk_delete_cooldown_until <= ?`
  )
    .bind(userId, cooldownUntil, now)
    .run();
  if (!claim.meta?.changes) {
    const activeState = await env.DB.prepare(
      "SELECT bulk_delete_cooldown_until FROM account_security_state WHERE user_id = ?"
    )
      .bind(userId)
      .first<{ bulk_delete_cooldown_until: number }>();
    if (!activeState || activeState.bulk_delete_cooldown_until <= now) return false;
    cooldownUntil = activeState.bulk_delete_cooldown_until;
  }

  const incidentId = `bulk-delete:${userId}:${cooldownUntil}`;
  const source = await env.DB.prepare("SELECT device_name FROM devices WHERE id = ? AND user_id = ?")
    .bind(sourceDeviceId, userId)
    .first<{ device_name: string }>();

  await env.DB.batch([
    env.DB.prepare("UPDATE sessions SET revoked_at = ? WHERE user_id = ? AND revoked_at IS NULL")
      .bind(now, userId),
    env.DB.prepare(
      `INSERT OR IGNORE INTO security_incidents
         (id, user_id, event_type, description, created_at, cooldown_until)
       VALUES (?, ?, 'BULK_DELETE_DETECTED', ?, ?, ?)`
    )
      .bind(incidentId, userId, BULK_DELETE_DESCRIPTION, now, cooldownUntil),
  ]);
  try {
    await insertNotificationForDevices(env, {
      id: incidentId,
      userId,
      eventType: "BULK_DELETE_DETECTED",
      sourceDeviceId,
      sourceDeviceName: source?.device_name || "Device",
      description: BULK_DELETE_DESCRIPTION,
      createdAt: now,
      highPriority: true,
      includeSource: true,
      activeOnly: false,
    });
  } catch {
    // Session revocation and cooldown must not depend on notification storage.
  }
  return true;
}

export async function isBulkDeleteCooldownActive(env: WorkerEnv, userId: string, now: number): Promise<number | null> {
  const state = await env.DB.prepare(
    "SELECT bulk_delete_cooldown_until FROM account_security_state WHERE user_id = ?"
  )
    .bind(userId)
    .first<{ bulk_delete_cooldown_until: number }>();
  return state && state.bulk_delete_cooldown_until > now ? state.bulk_delete_cooldown_until : null;
}
