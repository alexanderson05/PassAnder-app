import type { D1PreparedStatementCompat, DeviceRow, SessionRow, UserRow, WorkerEnv } from "../types.ts";
import {
  defaultServerKdfParams,
  hashAccountVerifier,
  randomBytes,
  randomId,
  type ServerKdfParams,
  sha256Hex,
  signAccessJwt,
  toBase64Url,
  verifyAccountVerifier,
  verifyTotpCode,
  verifyTurnstileToken,
  decryptTotpSecret,
} from "../crypto/security.ts";
import {
  authenticateRequest,
  enforceRateLimit,
  errorResponse,
  jsonResponse,
  recordSecurityEvent,
} from "../middleware/rateLimit.ts";
import {
  isBulkDeleteCooldownActive,
  notifyOtherDevicesOfNewLogin,
} from "./securityNotifications.ts";

function isValidEmail(email: string): boolean {
  return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email) && email.length <= 254;
}

function getClientIp(request: Request): string {
  return request.headers.get("CF-Connecting-IP") || request.headers.get("X-Forwarded-For") || "0.0.0.0";
}

function getAccessTtl(env: WorkerEnv): number {
  return Math.max(60, Number(env.ACCESS_TOKEN_TTL_SECONDS || "900"));
}

function getRefreshTtl(env: WorkerEnv): number {
  return Math.max(3600, Number(env.REFRESH_TOKEN_TTL_SECONDS || "2592000"));
}

export async function handleRegister(request: Request, env: WorkerEnv): Promise<Response> {
  const ip = getClientIp(request);
  const allowed = await enforceRateLimit(env, `reg:${ip}`, 10, 10 * 60 * 1000);
  if (!allowed) {
    return errorResponse("Too many registration attempts. Please try later.", "RATE_LIMITED", 429);
  }

  let body: {
    email?: string;
    accountAuthVerifier?: string;
    deviceId?: string;
    deviceName?: string;
    deviceModel?: string;
    osVersion?: string;
    turnstileToken?: string;
  };
  try {
    body = await request.json();
  } catch {
    return errorResponse("Invalid JSON body", "BAD_REQUEST", 400);
  }

  const email = (body.email || "").trim().toLowerCase();
  const personalEmail = (env.PERSONAL_ACCOUNT_EMAIL || "").trim().toLowerCase();
  if (personalEmail && email !== personalEmail) {
    return errorResponse("Registration is restricted to the personal account", "PERSONAL_ACCOUNT_ONLY", 403);
  }
  const verifier = body.accountAuthVerifier || "";
  const deviceId = (body.deviceId || "").trim();
  const deviceName = (body.deviceName || "Android Device").trim().slice(0, 80);
  const deviceModel = (body.deviceModel || "Unknown").trim().slice(0, 80);
  const osVersion = (body.osVersion || "Android").trim().slice(0, 40);

  if (!isValidEmail(email)) {
    return errorResponse("Invalid email address", "INVALID_EMAIL", 400);
  }
  if (verifier.length < 16) {
    return errorResponse("Invalid account auth verifier", "INVALID_VERIFIER", 400);
  }
  if (deviceId.length < 4 || deviceId.length > 128) {
    return errorResponse("Invalid device ID", "INVALID_DEVICE", 400);
  }

  const turnstileOk = await verifyTurnstileToken(body.turnstileToken, ip, env);
  if (!turnstileOk) {
    return errorResponse("Anti-automation verification failed", "TURNSTILE_FAILED", 403);
  }

  const existing = await env.DB.prepare("SELECT id FROM users WHERE email = ?")
    .bind(email)
    .first<{ id: string }>();
  if (existing) {
    return errorResponse("Account already exists", "EMAIL_EXISTS", 409);
  }

  const now = Date.now();
  const userId = randomId("usr");
  const saltBytes = randomBytes(16);
  const saltBase64 = toBase64Url(saltBytes);
  const kdfParams = defaultServerKdfParams(env);
  const passwordHash = hashAccountVerifier(verifier, saltBytes, kdfParams);

  const verificationDisabled =
    (env.EMAIL_VERIFICATION_DISABLED || "").toLowerCase() === "true" ||
    (personalEmail !== "" && email === personalEmail);

  const registration = await env.DB.batch([
    env.DB.prepare(
      `INSERT OR IGNORE INTO users (id, email, email_verified, password_hash, password_salt, kdf_params_json, totp_enabled, failed_login_attempts, created_at, updated_at)
       VALUES (?, ?, ?, ?, ?, ?, 0, 0, ?, ?)`
    )
      .bind(userId, email, verificationDisabled ? 1 : 0, passwordHash, saltBase64, JSON.stringify(kdfParams), now, now),
    env.DB.prepare(
      `INSERT INTO devices (id, user_id, device_name, device_model, os_version, is_authorized, is_revoked, remote_lock_required, created_at, updated_at)
       SELECT ?, ?, ?, ?, ?, 1, 0, 0, ?, ?
       WHERE changes() > 0`
    )
      .bind(deviceId, userId, deviceName, deviceModel, osVersion, now, now),
    env.DB.prepare(
      "INSERT OR IGNORE INTO account_security_state (user_id, bulk_delete_cooldown_until) VALUES (?, 0)"
    ).bind(userId),
  ]);
  if (!registration[0]?.meta?.changes) {
    return errorResponse("Account already exists", "EMAIL_EXISTS", 409);
  }

  let devVerificationCode: string | undefined;
  if (!verificationDisabled) {
    const rawCode = String(100000 + (crypto.getRandomValues(new Uint32Array(1))[0] % 900000));
    const codeHash = await sha256Hex(`${userId}:${rawCode}`);
    await env.DB.prepare(
      `INSERT INTO email_verification_tokens (id, user_id, token_hash, expires_at, created_at)
       VALUES (?, ?, ?, ?, ?)`
    )
      .bind(randomId("ver"), userId, codeHash, now + 15 * 60 * 1000, now)
      .run();
    devVerificationCode = env.ENVIRONMENT === "test" || env.ENVIRONMENT === "development"
      ? rawCode
      : undefined;
  }

  await recordSecurityEvent(env, userId, deviceId, "ACCOUNT_REGISTERED", "New account created", ip);

  const responsePayload: Record<string, unknown> = {
    userId,
    email,
    emailVerified: verificationDisabled,
    verificationDispatchStatus: verificationDisabled ? "NOT_REQUIRED" : "QUEUED",
  };
  if (devVerificationCode) {
    responsePayload.devVerificationCode = devVerificationCode;
  }

  return jsonResponse(responsePayload, 201);
}

export async function handleVerifyEmail(request: Request, env: WorkerEnv): Promise<Response> {
  const ip = getClientIp(request);
  const allowed = await enforceRateLimit(env, `verify:${ip}`, 15, 10 * 60 * 1000);
  if (!allowed) {
    return errorResponse("Too many verification attempts", "RATE_LIMITED", 429);
  }

  let body: { email?: string; token?: string };
  try {
    body = await request.json();
  } catch {
    return errorResponse("Invalid JSON body", "BAD_REQUEST", 400);
  }

  const email = (body.email || "").trim().toLowerCase();
  const token = (body.token || "").trim();
  if (!isValidEmail(email) || token.length < 6) {
    return errorResponse("Invalid email or verification token", "INVALID_INPUT", 400);
  }

  const user = await env.DB.prepare("SELECT id, email_verified FROM users WHERE email = ?")
    .bind(email)
    .first<Pick<UserRow, "id" | "email_verified">>();
  if (!user) {
    return errorResponse("Verification failed", "VERIFICATION_FAILED", 400);
  }
  if (user.email_verified === 1) {
    return jsonResponse({ verified: true, email });
  }

  const expectedHash = await sha256Hex(`${user.id}:${token}`);
  const row = await env.DB.prepare(
    `SELECT id, expires_at, consumed_at FROM email_verification_tokens
     WHERE user_id = ? AND token_hash = ? ORDER BY created_at DESC LIMIT 1`
  )
    .bind(user.id, expectedHash)
    .first<{ id: string; expires_at: number; consumed_at: number | null }>();

  const now = Date.now();
  if (!row || row.consumed_at !== null || row.expires_at < now) {
    return errorResponse("Verification token invalid or expired", "VERIFICATION_FAILED", 400);
  }

  await env.DB.prepare("UPDATE email_verification_tokens SET consumed_at = ? WHERE id = ?")
    .bind(now, row.id)
    .run();
  await env.DB.prepare("UPDATE users SET email_verified = 1, updated_at = ? WHERE id = ?")
    .bind(now, user.id)
    .run();

  await recordSecurityEvent(env, user.id, "server", "EMAIL_VERIFIED", "Email verified", ip);
  return jsonResponse({ verified: true, email });
}

export async function handleResendVerification(request: Request, env: WorkerEnv): Promise<Response> {
  const ip = getClientIp(request);
  const allowed = await enforceRateLimit(env, `resend:${ip}`, 5, 10 * 60 * 1000);
  if (!allowed) {
    return errorResponse("Too many resend requests", "RATE_LIMITED", 429);
  }

  let body: { email?: string };
  try {
    body = await request.json();
  } catch {
    return errorResponse("Invalid JSON body", "BAD_REQUEST", 400);
  }

  const email = (body.email || "").trim().toLowerCase();
  const user = await env.DB.prepare("SELECT id, email_verified FROM users WHERE email = ?")
    .bind(email)
    .first<Pick<UserRow, "id" | "email_verified">>();

  if (!user || user.email_verified === 1) {
    return jsonResponse({ verificationDispatchStatus: "DISPATCHED_IF_APPLICABLE" });
  }

  const now = Date.now();
  const rawCode = String(100000 + (crypto.getRandomValues(new Uint32Array(1))[0] % 900000));
  const codeHash = await sha256Hex(`${user.id}:${rawCode}`);
  await env.DB.prepare(
    `INSERT INTO email_verification_tokens (id, user_id, token_hash, expires_at, created_at)
     VALUES (?, ?, ?, ?, ?)`
  )
    .bind(randomId("ver"), user.id, codeHash, now + 15 * 60 * 1000, now)
    .run();

  const payload: Record<string, unknown> = { verificationDispatchStatus: "QUEUED" };
  if (env.ENVIRONMENT === "test" || env.ENVIRONMENT === "development") {
    payload.devVerificationCode = rawCode;
  }
  return jsonResponse(payload);
}

export async function handleLogin(request: Request, env: WorkerEnv): Promise<Response> {
  const ip = getClientIp(request);
  const allowed = await enforceRateLimit(env, `login:${ip}`, 20, 5 * 60 * 1000);
  if (!allowed) {
    return errorResponse("Rate limit exceeded", "RATE_LIMITED", 429);
  }

  let body: {
    email?: string;
    accountAuthVerifier?: string;
    deviceId?: string;
    deviceName?: string;
    deviceModel?: string;
    osVersion?: string;
    totpCode?: string;
    turnstileToken?: string;
  };
  try {
    body = await request.json();
  } catch {
    return errorResponse("Invalid JSON body", "BAD_REQUEST", 400);
  }

  const email = (body.email || "").trim().toLowerCase();
  const verifier = body.accountAuthVerifier || "";
  const deviceId = (body.deviceId || "").trim();
  const deviceName = (body.deviceName || "Android Device").trim().slice(0, 80);
  const deviceModel = (body.deviceModel || "Unknown").trim().slice(0, 80);
  const osVersion = (body.osVersion || "Android").trim().slice(0, 40);

  if (!isValidEmail(email) || verifier.length < 16 || deviceId.length < 4) {
    return errorResponse("Invalid login parameters", "BAD_REQUEST", 400);
  }

  const turnstileOk = await verifyTurnstileToken(body.turnstileToken, ip, env);
  if (!turnstileOk) {
    return errorResponse("Anti-automation verification failed", "TURNSTILE_FAILED", 403);
  }

  const user = await env.DB.prepare("SELECT * FROM users WHERE email = ?")
    .bind(email)
    .first<UserRow>();
  if (!user) {
    return errorResponse("Invalid credentials", "INVALID_CREDENTIALS", 401);
  }

  const now = Date.now();
  if (user.locked_until && user.locked_until > now) {
    return errorResponse("Account temporarily locked due to failed attempts", "LOGIN_LOCKED", 429);
  }

  const emailVerificationDisabled =
    (env.EMAIL_VERIFICATION_DISABLED || "").toLowerCase() === "true" ||
    ((env.PERSONAL_ACCOUNT_EMAIL || "").trim().toLowerCase() === email);
  if (!emailVerificationDisabled && user.email_verified !== 1) {
    return errorResponse("Email verification required before login", "EMAIL_NOT_VERIFIED", 403);
  }

  const kdfParams = JSON.parse(user.kdf_params_json) as ServerKdfParams;
  const passwordOk = verifyAccountVerifier(verifier, user.password_salt, user.password_hash, kdfParams);
  if (!passwordOk) {
    const newAttempts = user.failed_login_attempts + 1;
    const lockedUntil = newAttempts >= 5 ? now + 15 * 60 * 1000 : null;
    await env.DB.prepare(
      "UPDATE users SET failed_login_attempts = ?, locked_until = ?, updated_at = ? WHERE id = ?"
    )
      .bind(newAttempts, lockedUntil, now, user.id)
      .run();
    await recordSecurityEvent(env, user.id, deviceId, "LOGIN_FAILED", "Invalid account password attempt", ip);
    return errorResponse("Invalid credentials", "INVALID_CREDENTIALS", 401);
  }

  if (user.totp_enabled === 1) {
    if (!body.totpCode) {
      return errorResponse("Two-factor authentication code required", "TOTP_REQUIRED", 401);
    }
    if (!user.totp_secret_encrypted) {
      return errorResponse("2FA configuration error", "TOTP_ERROR", 500);
    }
    const base32Secret = await decryptTotpSecret(user.totp_secret_encrypted, user.id, env);
    const totpValid = await verifyTotpCode(base32Secret, body.totpCode.trim());
    if (!totpValid) {
      await recordSecurityEvent(env, user.id, deviceId, "TOTP_FAILED", "Invalid 2FA code", ip);
      return errorResponse("Invalid 2FA code", "INVALID_TOTP", 401);
    }
  }

  if (await isBulkDeleteCooldownActive(env, user.id, now)) {
    return errorResponse(
      "Sign-in is temporarily unavailable after unusual vault deletion activity. Try again later.",
      "BULK_DELETE_COOLDOWN",
      429
    );
  }

  // Reset failure counters
  await env.DB.prepare(
    "UPDATE users SET failed_login_attempts = 0, locked_until = NULL, updated_at = ? WHERE id = ?"
  )
    .bind(now, user.id)
    .run();

  const existingDevice = await env.DB.prepare(
    "SELECT * FROM devices WHERE id = ? AND user_id = ?"
  )
    .bind(deviceId, user.id)
    .first<DeviceRow>();

  let isNewDevice = !existingDevice;
  if (existingDevice) {
    if (existingDevice.is_revoked === 1) {
      return errorResponse("This device was revoked. Re-authorize from a trusted device.", "DEVICE_REVOKED", 403);
    }
  }

  const sessionId = randomId("ses");
  const familyId = randomId("fam");
  const rawRefreshToken = toBase64Url(randomBytes(32));
  const refreshHash = await sha256Hex(rawRefreshToken);
  const accessTtl = getAccessTtl(env);
  const refreshTtl = getRefreshTtl(env);

  const loginStatements: D1PreparedStatementCompat[] = [];
  if (!existingDevice) {
    loginStatements.push(
      env.DB.prepare(
        `INSERT OR IGNORE INTO devices (id, user_id, device_name, device_model, os_version, is_authorized, is_revoked, remote_lock_required, created_at, updated_at)
         SELECT ?, ?, ?, ?, ?, 1, 0, 0, ?, ?
         WHERE COALESCE((SELECT bulk_delete_cooldown_until FROM account_security_state WHERE user_id = ?), 0) <= ?`
      ).bind(deviceId, user.id, deviceName, deviceModel, osVersion, now, now, user.id, now)
    );
  } else {
    loginStatements.push(
      env.DB.prepare(
        "UPDATE devices SET remote_lock_required = 0, device_name = ?, updated_at = ? WHERE id = ? AND user_id = ?"
      ).bind(deviceName, now, deviceId, user.id)
    );
  }
  loginStatements.push(
    env.DB.prepare(
      `INSERT INTO sessions (id, user_id, device_id, refresh_token_hash, refresh_family_id, is_rotated, expires_at, created_at)
       SELECT ?, ?, d.id, ?, ?, 0, ?, ?
       FROM devices d
       WHERE d.id = ? AND d.user_id = ? AND d.is_revoked = 0 AND d.is_authorized = 1
         AND COALESCE((SELECT bulk_delete_cooldown_until FROM account_security_state WHERE user_id = d.user_id), 0) <= ?`
    )
      .bind(sessionId, user.id, refreshHash, familyId, now + refreshTtl * 1000, now, deviceId, user.id, now)
  );
  const loginResults = await env.DB.batch(loginStatements);
  if (!existingDevice) {
    isNewDevice = Boolean(loginResults[0]?.meta?.changes);
  }
  if (!loginResults[loginStatements.length - 1]?.meta?.changes) {
    return errorResponse(
      "Sign-in is temporarily unavailable after unusual vault deletion activity. Try again later.",
      "BULK_DELETE_COOLDOWN",
      429
    );
  }
  if (isNewDevice) {
    try {
      await recordSecurityEvent(
        env,
        user.id,
        deviceId,
        "NEW_DEVICE_LOGIN",
        "A new device signed in to the account.",
        ip
      );
      await notifyOtherDevicesOfNewLogin(
        env,
        { userId: user.id, email: user.email, deviceId, sessionId },
        deviceName,
        now
      );
    } catch {
      // The login succeeds even if notice delivery is temporarily unavailable.
    }
  }

  const nowSec = Math.floor(now / 1000);
  const accessToken = await signAccessJwt(
    {
      sub: user.id,
      email: user.email,
      did: deviceId,
      sid: sessionId,
      iat: nowSec,
      exp: nowSec + accessTtl,
    },
    env
  );

  return jsonResponse({
    userId: user.id,
    email: user.email,
    emailVerified: user.email_verified === 1,
    totpEnabled: user.totp_enabled === 1,
    accessToken,
    refreshToken: rawRefreshToken,
    expiresInSeconds: accessTtl,
    isNewDevice,
    newDeviceAlertMessage: isNewDevice ? `New sign-in detected from ${deviceName}` : undefined,
  });
}

export async function handleRefresh(request: Request, env: WorkerEnv): Promise<Response> {
  let body: { refreshToken?: string; deviceId?: string };
  try {
    body = await request.json();
  } catch {
    return errorResponse("Invalid JSON body", "BAD_REQUEST", 400);
  }

  const rawToken = (body.refreshToken || "").trim();
  const deviceId = (body.deviceId || "").trim();
  if (!rawToken || !deviceId) {
    return errorResponse("Missing refresh token or device ID", "BAD_REQUEST", 400);
  }

  const tokenHash = await sha256Hex(rawToken);
  const session = await env.DB.prepare("SELECT * FROM sessions WHERE refresh_token_hash = ?")
    .bind(tokenHash)
    .first<SessionRow>();

  const now = Date.now();
  if (!session || session.device_id !== deviceId) {
    return errorResponse("Invalid refresh token", "INVALID_REFRESH", 401);
  }

  // Refresh token replay detection: if already rotated, revoke the entire token family!
  if (session.is_rotated === 1) {
    await env.DB.prepare("UPDATE sessions SET revoked_at = ? WHERE refresh_family_id = ? AND revoked_at IS NULL")
      .bind(now, session.refresh_family_id)
      .run();
    await recordSecurityEvent(
      env,
      session.user_id,
      deviceId,
      "REFRESH_REPLAY_DETECTED",
      "Revoked session family due to refresh token reuse",
      getClientIp(request)
    );
    return errorResponse("Refresh token reuse detected. Session family revoked.", "TOKEN_REUSE", 401);
  }

  if (session.revoked_at !== null || session.expires_at <= now) {
    return errorResponse("Session expired or revoked", "SESSION_REVOKED", 401);
  }

  const device = await env.DB.prepare(
    "SELECT id, is_revoked, remote_lock_required FROM devices WHERE id = ? AND user_id = ?"
  )
    .bind(deviceId, session.user_id)
    .first<Pick<DeviceRow, "id" | "is_revoked" | "remote_lock_required">>();

  if (!device || device.is_revoked === 1) {
    return errorResponse("Device revoked", "DEVICE_REVOKED", 401);
  }
  if (device.remote_lock_required === 1) {
    return errorResponse("Remote lock active", "REMOTE_LOCK_REQUIRED", 423);
  }

  const user = await env.DB.prepare("SELECT id, email, email_verified, totp_enabled FROM users WHERE id = ?")
    .bind(session.user_id)
    .first<Pick<UserRow, "id" | "email" | "email_verified" | "totp_enabled">>();
  if (!user) {
    return errorResponse("User not found", "UNAUTHORIZED", 401);
  }

  const newSessionId = randomId("ses");
  const newRawRefresh = toBase64Url(randomBytes(32));
  const newRefreshHash = await sha256Hex(newRawRefresh);
  const accessTtl = getAccessTtl(env);
  const refreshTtl = getRefreshTtl(env);

  const refreshResults = await env.DB.batch([
    env.DB.prepare(
      `UPDATE sessions SET is_rotated = 1
       WHERE id = ? AND is_rotated = 0 AND revoked_at IS NULL
         AND COALESCE((SELECT bulk_delete_cooldown_until FROM account_security_state WHERE user_id = ?), 0) <= ?`
    ).bind(session.id, user.id, now),
    env.DB.prepare(
      `INSERT INTO sessions (id, user_id, device_id, refresh_token_hash, refresh_family_id, is_rotated, expires_at, created_at)
       SELECT ?, ?, ?, ?, ?, 0, ?, ?
       WHERE changes() > 0
         AND COALESCE((SELECT bulk_delete_cooldown_until FROM account_security_state WHERE user_id = ?), 0) <= ?`
    ).bind(
      newSessionId,
      user.id,
      deviceId,
      newRefreshHash,
      session.refresh_family_id,
      now + refreshTtl * 1000,
      now,
      user.id,
      now
    ),
  ]);
  if (!refreshResults[1]?.meta?.changes) {
    const cooldown = await isBulkDeleteCooldownActive(env, user.id, now);
    if (cooldown) {
      return errorResponse(
        "Sign-in is temporarily unavailable after unusual vault deletion activity. Try again later.",
        "BULK_DELETE_COOLDOWN",
        429
      );
    }
    return errorResponse("Session expired or revoked", "SESSION_REVOKED", 401);
  }

  const nowSec = Math.floor(now / 1000);
  const accessToken = await signAccessJwt(
    {
      sub: user.id,
      email: user.email,
      did: deviceId,
      sid: newSessionId,
      iat: nowSec,
      exp: nowSec + accessTtl,
    },
    env
  );

  return jsonResponse({
    userId: user.id,
    email: user.email,
    emailVerified: user.email_verified === 1,
    totpEnabled: user.totp_enabled === 1,
    accessToken,
    refreshToken: newRawRefresh,
    expiresInSeconds: accessTtl,
    isNewDevice: false,
  });
}

export async function handleLogout(request: Request, env: WorkerEnv): Promise<Response> {
  const { auth, error } = await authenticateRequest(request, env);
  if (error || !auth) return error!;

  await env.DB.prepare("UPDATE sessions SET revoked_at = ? WHERE id = ? AND user_id = ?")
    .bind(Date.now(), auth.sessionId, auth.userId)
    .run();
  try {
    await env.DB.prepare("DELETE FROM device_fcm_tokens WHERE device_id = ? AND user_id = ?")
      .bind(auth.deviceId, auth.userId)
      .run();
  } catch {
    // Session revocation remains effective if token cleanup is temporarily unavailable.
  }

  return jsonResponse({ loggedOut: true });
}
