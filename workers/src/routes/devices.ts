import type { DeviceRow, WorkerEnv } from "../types.ts";
import { randomId } from "../crypto/security.ts";
import {
  authenticateRequest,
  errorResponse,
  jsonResponse,
  recordSecurityEvent,
} from "../middleware/rateLimit.ts";
import { insertNotificationForDevices } from "./securityNotifications.ts";

export async function handleListDevices(request: Request, env: WorkerEnv): Promise<Response> {
  const { auth, error } = await authenticateRequest(request, env);
  if (error || !auth) return error!;

  const rows = await env.DB.prepare(
    "SELECT * FROM devices WHERE user_id = ? AND is_dismissed = 0 ORDER BY created_at DESC"
  )
    .bind(auth.userId)
    .all<DeviceRow>();

  return jsonResponse({
    devices: rows.results.map((d) => ({
      id: d.id,
      deviceName: d.device_name,
      deviceModel: d.device_model,
      osVersion: d.os_version,
      isAuthorized: d.is_authorized === 1,
      isRevoked: d.is_revoked === 1,
      remoteLockRequired: d.remote_lock_required === 1,
      lastSyncAt: d.last_sync_at,
      createdAt: d.created_at,
    })),
  });
}

export async function handleRevokeDevice(
  request: Request,
  env: WorkerEnv,
  targetDeviceId: string
): Promise<Response> {
  const { auth, error } = await authenticateRequest(request, env);
  if (error || !auth) return error!;
  if (targetDeviceId === auth.deviceId) {
    return errorResponse("The current device cannot be revoked here", "CURRENT_DEVICE", 403);
  }

  const now = Date.now();
  const device = await env.DB.prepare("SELECT id FROM devices WHERE id = ? AND user_id = ?")
    .bind(targetDeviceId, auth.userId)
    .first<{ id: string }>();
  if (!device) {
    return errorResponse("Device not found", "NOT_FOUND", 404);
  }

  await env.DB.prepare(
    "UPDATE devices SET is_revoked = 1, is_authorized = 0, remote_lock_required = 1, updated_at = ? WHERE id = ? AND user_id = ?"
  )
    .bind(now, targetDeviceId, auth.userId)
    .run();
  await env.DB.prepare(
    "UPDATE sessions SET revoked_at = ? WHERE user_id = ? AND device_id = ? AND revoked_at IS NULL"
  )
    .bind(now, auth.userId, targetDeviceId)
    .run();
  try {
    await env.DB.prepare("DELETE FROM device_fcm_tokens WHERE device_id = ? AND user_id = ?")
      .bind(targetDeviceId, auth.userId)
      .run();
  } catch {
    // Revocation and session enforcement remain effective if token cleanup fails.
  }

  await recordSecurityEvent(
    env,
    auth.userId,
    auth.deviceId,
    "DEVICE_REVOKED",
    `Revoked device ${targetDeviceId}`,
    request.headers.get("CF-Connecting-IP") || "0.0.0.0"
  );

  return jsonResponse({ revokedDeviceId: targetDeviceId, revokedAt: now });
}

export async function handleRemoveDevice(request: Request, env: WorkerEnv, targetDeviceId: string): Promise<Response> {
  const { auth, error } = await authenticateRequest(request, env);
  if (error || !auth) return error!;
  if (targetDeviceId === auth.deviceId) {
    return errorResponse("The current device cannot be removed", "CURRENT_DEVICE", 403);
  }

  const device = await env.DB.prepare(
    "SELECT id, is_authorized, is_revoked FROM devices WHERE id = ? AND user_id = ?"
  )
    .bind(targetDeviceId, auth.userId)
    .first<{ id: string; is_authorized: number; is_revoked: number }>();
  if (!device) return errorResponse("Device not found", "NOT_FOUND", 404);
  if (device.is_revoked !== 1 || device.is_authorized !== 0) {
    return errorResponse("Only revoked devices can be removed from this list", "DEVICE_NOT_REVOKED", 409);
  }

  const result = await env.DB.prepare(
    "UPDATE devices SET is_dismissed = 1, updated_at = ? WHERE id = ? AND user_id = ? AND is_revoked = 1 AND is_authorized = 0"
  )
    .bind(Date.now(), targetDeviceId, auth.userId)
    .run();
  if (!result.meta?.changes) {
    return errorResponse("Only revoked devices can be removed from this list", "DEVICE_NOT_REVOKED", 409);
  }

  return jsonResponse({ removedDeviceId: targetDeviceId });
}

export async function handleEmergencyLock(request: Request, env: WorkerEnv): Promise<Response> {
  const { auth, error } = await authenticateRequest(request, env);
  if (error || !auth) return error!;

  let body: { revokeOtherDevices?: boolean; targetDeviceIds?: string[]; reason?: string };
  try {
    body = await request.json();
  } catch {
    body = {};
  }

  const now = Date.now();
  const targetIds = Array.isArray(body.targetDeviceIds) ? body.targetDeviceIds : [];

  if (body.revokeOtherDevices) {
    await env.DB.prepare(
      `UPDATE devices SET is_revoked = 1, is_authorized = 0, remote_lock_required = 1, updated_at = ?
       WHERE user_id = ? AND id != ?`
    )
      .bind(now, auth.userId, auth.deviceId)
      .run();
  } else {
    for (const tid of targetIds) {
      await env.DB.prepare(
        `UPDATE devices SET is_revoked = 1, is_authorized = 0, remote_lock_required = 1, updated_at = ?
         WHERE user_id = ? AND id = ?`
      )
        .bind(now, auth.userId, tid)
        .run();
    }
  }

  // Mark all other devices remote_lock_required and revoke all active sessions for the user
  await env.DB.prepare(
    "UPDATE devices SET remote_lock_required = 1, updated_at = ? WHERE user_id = ?"
  )
    .bind(now, auth.userId)
    .run();

  await env.DB.prepare(
    "UPDATE sessions SET revoked_at = ? WHERE user_id = ? AND revoked_at IS NULL"
  )
    .bind(now, auth.userId)
    .run();
  try {
    await env.DB.prepare(
      `DELETE FROM device_fcm_tokens
       WHERE user_id = ? AND EXISTS (
         SELECT 1 FROM devices d
         WHERE d.id = device_fcm_tokens.device_id AND d.user_id = ? AND d.is_revoked = 1
       )`
    )
      .bind(auth.userId, auth.userId)
      .run();
  } catch {
    // Emergency lock and session revocation remain effective if token cleanup fails.
  }

  await recordSecurityEvent(
    env,
    auth.userId,
    auth.deviceId,
    "EMERGENCY_LOCK",
    "Emergency lock activated: all sessions revoked and remote lock queued",
    request.headers.get("CF-Connecting-IP") || "0.0.0.0"
  );
  try {
    await insertNotificationForDevices(env, {
      id: `emergency-lock:${auth.userId}:${now}`,
      userId: auth.userId,
      eventType: "EMERGENCY_LOCK",
      sourceDeviceId: auth.deviceId,
      sourceDeviceName: "Authorized device",
      description: "An emergency lock was activated and account sessions were revoked.",
      createdAt: now,
      highPriority: true,
      includeSource: true,
      activeOnly: false,
    });
  } catch {
    console.warn("Emergency lock notifications could not be persisted; session revocation remains enforced");
  }

  return jsonResponse({
    emergencyLocked: true,
    revokedAt: now,
    offlineLimitationNotice:
      "Offline devices cannot receive an immediate remote-lock command; they will lock on next backend contact.",
  });
}

export async function handlePairingInitiate(request: Request, env: WorkerEnv): Promise<Response> {
  const { auth, error } = await authenticateRequest(request, env);
  if (error || !auth) return error!;

  let body: {
    targetDeviceId?: string;
    targetDeviceName?: string;
    ephemeralPublicKey?: string;
    pairingNonce?: string;
  };
  try {
    body = await request.json();
  } catch {
    return errorResponse("Invalid JSON body", "BAD_REQUEST", 400);
  }

  if (!body.targetDeviceId || !body.ephemeralPublicKey || !body.pairingNonce) {
    return errorResponse("Missing pairing initiation parameters", "BAD_REQUEST", 400);
  }

  if (body.targetDeviceId !== auth.deviceId) {
    return errorResponse("Target device must match authenticated device", "FORBIDDEN", 403);
  }

  const now = Date.now();
  const expiresAt = now + 120 * 1000; // Short-lived 120s window
  const pairingId = randomId("pair");

  await env.DB.prepare(
    `INSERT INTO pairing_sessions (id, user_id, target_device_id, target_device_name, target_ephemeral_pub_key, pairing_nonce, status, expires_at, created_at)
     VALUES (?, ?, ?, ?, ?, ?, 'PENDING', ?, ?)`
  )
    .bind(
      pairingId,
      auth.userId,
      body.targetDeviceId,
      (body.targetDeviceName || "Android Device").slice(0, 80),
      body.ephemeralPublicKey,
      body.pairingNonce,
      expiresAt,
      now
    )
    .run();

  return jsonResponse({ pairingId, expiresAtEpochMs: expiresAt }, 201);
}

export async function handlePairingComplete(request: Request, env: WorkerEnv): Promise<Response> {
  const { auth, error } = await authenticateRequest(request, env);
  if (error || !auth) return error!;

  let body: { pairingId?: string; encryptedKeyBundleJson?: string };
  try {
    body = await request.json();
  } catch {
    return errorResponse("Invalid JSON body", "BAD_REQUEST", 400);
  }

  if (!body.pairingId || !body.encryptedKeyBundleJson) {
    return errorResponse("Missing pairing bundle", "BAD_REQUEST", 400);
  }

  const row = await env.DB.prepare(
    "SELECT id, user_id, status, expires_at, target_device_id FROM pairing_sessions WHERE id = ? AND user_id = ?"
  )
    .bind(body.pairingId, auth.userId)
    .first<{
      id: string;
      user_id: string;
      status: string;
      expires_at: number;
      target_device_id: string;
    }>();

  const now = Date.now();
  if (!row || row.status !== "PENDING" || row.expires_at < now) {
    return errorResponse("Pairing session invalid or expired", "PAIRING_EXPIRED", 400);
  }

  const updateRes = await env.DB.prepare(
    `UPDATE pairing_sessions SET encrypted_key_bundle_json = ?, status = 'READY'
     WHERE id = ? AND user_id = ? AND status = 'PENDING' AND expires_at >= ?`
  )
    .bind(body.encryptedKeyBundleJson, row.id, auth.userId, now)
    .run();

  if (!updateRes.meta?.changes) {
    return errorResponse("Pairing session already completed or expired", "PAIRING_EXPIRED", 409);
  }

  await env.DB.prepare(
    "UPDATE devices SET is_authorized = 1, is_revoked = 0, is_dismissed = 0, remote_lock_required = 0, updated_at = ? WHERE id = ? AND user_id = ?"
  )
    .bind(now, row.target_device_id, auth.userId)
    .run();

  await recordSecurityEvent(
    env,
    auth.userId,
    auth.deviceId,
    "QR_PAIRING_APPROVED",
    `Approved encrypted key transfer for device ${row.target_device_id}`,
    request.headers.get("CF-Connecting-IP") || "0.0.0.0"
  );

  return jsonResponse({ pairingId: row.id, status: "READY" });
}

export async function handlePairingFetch(
  request: Request,
  env: WorkerEnv,
  pairingId: string
): Promise<Response> {
  const { auth, error } = await authenticateRequest(request, env);
  if (error || !auth) return error!;

  const row = await env.DB.prepare(
    `SELECT id, target_device_id, encrypted_key_bundle_json, status, expires_at, consumed_at, fetched_by_session_id, fetched_at
     FROM pairing_sessions WHERE id = ? AND user_id = ?`
  )
    .bind(pairingId, auth.userId)
    .first<{
      id: string;
      target_device_id: string;
      encrypted_key_bundle_json: string | null;
      status: string;
      expires_at: number;
      consumed_at: number | null;
      fetched_by_session_id: string | null;
      fetched_at: number | null;
    }>();

  const now = Date.now();
  if (!row || row.expires_at < now || row.consumed_at !== null || row.status === "CONSUMED") {
    return errorResponse("Pairing session unavailable or expired", "PAIRING_UNAVAILABLE", 404);
  }

  if (row.target_device_id !== auth.deviceId) {
    return errorResponse("Device mismatch for pairing session", "FORBIDDEN", 403);
  }

  if (row.status === "PENDING") {
    return jsonResponse({ pairingId: row.id, status: "PENDING" });
  }

  if (!row.encrypted_key_bundle_json) {
    return errorResponse("Pairing session unavailable or expired", "PAIRING_UNAVAILABLE", 404);
  }

  if (row.status === "READY") {
    const markFetched = await env.DB.prepare(
      `UPDATE pairing_sessions
       SET status = 'FETCHED', fetched_by_session_id = ?, fetched_at = ?
       WHERE id = ? AND status = 'READY' AND consumed_at IS NULL`
    )
      .bind(auth.sessionId, now, row.id)
      .run();

    if (!markFetched.meta?.changes) {
      return errorResponse("Pairing session unavailable", "PAIRING_UNAVAILABLE", 404);
    }

    return jsonResponse({
      pairingId: row.id,
      status: "FETCHED",
      encryptedKeyBundleJson: row.encrypted_key_bundle_json,
    });
  }

  if (
    row.status === "FETCHED" &&
    row.fetched_by_session_id === auth.sessionId &&
    row.fetched_at !== null &&
    now - row.fetched_at <= 30_000
  ) {
    return jsonResponse({
      pairingId: row.id,
      status: "FETCHED",
      encryptedKeyBundleJson: row.encrypted_key_bundle_json,
    });
  }

  return errorResponse("Pairing session unavailable or already retrieved", "PAIRING_UNAVAILABLE", 404);
}

export async function handlePairingAck(
  request: Request,
  env: WorkerEnv,
  pairingId: string
): Promise<Response> {
  const { auth, error } = await authenticateRequest(request, env);
  if (error || !auth) return error!;

  const row = await env.DB.prepare(
    `SELECT id, target_device_id, status, expires_at, consumed_at
     FROM pairing_sessions WHERE id = ? AND user_id = ?`
  )
    .bind(pairingId, auth.userId)
    .first<{
      id: string;
      target_device_id: string;
      status: string;
      expires_at: number;
      consumed_at: number | null;
    }>();

  if (!row) {
    return errorResponse("Pairing session not found", "NOT_FOUND", 404);
  }

  if (row.target_device_id !== auth.deviceId) {
    return errorResponse("Device mismatch for pairing session", "FORBIDDEN", 403);
  }

  if (row.status === "CONSUMED" || row.consumed_at !== null) {
    return jsonResponse({ pairingId: row.id, status: "CONSUMED", acknowledged: true });
  }

  const now = Date.now();
  await env.DB.prepare(
    `UPDATE pairing_sessions
     SET status = 'CONSUMED', consumed_at = ?, encrypted_key_bundle_json = NULL
     WHERE id = ? AND user_id = ?`
  )
    .bind(now, row.id, auth.userId)
    .run();

  return jsonResponse({ pairingId: row.id, status: "CONSUMED", acknowledged: true });
}

export async function handleListSupportTickets(request: Request, env: WorkerEnv): Promise<Response> {
  const { auth, error } = await authenticateRequest(request, env);
  if (error || !auth) return error!;

  const rows = await env.DB.prepare(
    "SELECT id, account_email, device_id, subject, category, description, status, created_at FROM support_tickets WHERE user_id = ? ORDER BY created_at DESC"
  )
    .bind(auth.userId)
    .all();

  return jsonResponse({ tickets: rows.results });
}

export async function handleCreateSupportTicket(
  request: Request,
  env: WorkerEnv
): Promise<Response> {
  const { auth, error } = await authenticateRequest(request, env);
  if (error || !auth) return error!;

  let body: { subject?: string; category?: string; description?: string };
  try {
    body = await request.json();
  } catch {
    return errorResponse("Invalid JSON body", "BAD_REQUEST", 400);
  }

  const subject = (body.subject || "").trim().slice(0, 140);
  const category = (body.category || "ACCOUNT_ACCESS").trim().slice(0, 60);
  const description = (body.description || "").trim().slice(0, 2000);

  if (subject.length < 3 || description.length < 10) {
    return errorResponse("Subject and description are required", "BAD_REQUEST", 400);
  }

  const ticketId = randomId("tkt");
  const now = Date.now();
  await env.DB.prepare(
    `INSERT INTO support_tickets (id, user_id, account_email, device_id, subject, category, description, status, created_at)
     VALUES (?, ?, ?, ?, ?, ?, ?, 'OPEN', ?)`
  )
    .bind(ticketId, auth.userId, auth.email, auth.deviceId, subject, category, description, now)
    .run();

  return jsonResponse(
    {
      id: ticketId,
      accountEmail: auth.email,
      deviceId: auth.deviceId,
      subject,
      category,
      description,
      status: "OPEN",
      createdAt: now,
    },
    201
  );
}

export async function handleListSecurityEvents(request: Request, env: WorkerEnv): Promise<Response> {
  const { auth, error } = await authenticateRequest(request, env);
  if (error || !auth) return error!;

  const rows = await env.DB.prepare(
    "SELECT id, event_type, device_id, description, created_at FROM security_events WHERE user_id = ? ORDER BY created_at DESC LIMIT 50"
  )
    .bind(auth.userId)
    .all();

  return jsonResponse({ events: rows.results });
}
