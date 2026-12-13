import type { UserRow, WorkerEnv } from "../types.ts";
import {
  decryptTotpSecret,
  encryptTotpSecret,
  generateTotpBase32Secret,
  verifyTotpCode,
} from "../crypto/security.ts";
import {
  authenticateRequest,
  errorResponse,
  jsonResponse,
  recordSecurityEvent,
} from "../middleware/rateLimit.ts";

export async function handleTotpSetup(request: Request, env: WorkerEnv): Promise<Response> {
  const { auth, error } = await authenticateRequest(request, env);
  if (error || !auth) return error!;

  const secret = generateTotpBase32Secret(20);
  const encrypted = await encryptTotpSecret(secret, auth.userId, env);

  await env.DB.prepare(
    "UPDATE users SET totp_secret_encrypted = ?, totp_enabled = 0, updated_at = ? WHERE id = ?"
  )
    .bind(encrypted, Date.now(), auth.userId)
    .run();

  const issuer = "PassAnder";
  const otpauthUri = `otpauth://totp/${issuer}:${encodeURIComponent(auth.email)}?secret=${secret}&issuer=${issuer}&algorithm=SHA1&digits=6&period=30`;

  return jsonResponse({
    secret,
    otpauthUri,
  });
}

export async function handleTotpEnable(request: Request, env: WorkerEnv): Promise<Response> {
  const { auth, error } = await authenticateRequest(request, env);
  if (error || !auth) return error!;

  let body: { code?: string };
  try {
    body = await request.json();
  } catch {
    return errorResponse("Invalid JSON body", "BAD_REQUEST", 400);
  }
  const code = (body.code || "").trim();

  const user = await env.DB.prepare("SELECT totp_secret_encrypted FROM users WHERE id = ?")
    .bind(auth.userId)
    .first<Pick<UserRow, "totp_secret_encrypted">>();

  if (!user?.totp_secret_encrypted) {
    return errorResponse("TOTP setup not initialized", "TOTP_NOT_SETUP", 400);
  }

  const secret = await decryptTotpSecret(user.totp_secret_encrypted, auth.userId, env);
  const ok = await verifyTotpCode(secret, code);
  if (!ok) {
    return errorResponse("Invalid verification code", "INVALID_TOTP", 400);
  }

  await env.DB.prepare("UPDATE users SET totp_enabled = 1, updated_at = ? WHERE id = ?")
    .bind(Date.now(), auth.userId)
    .run();

  await recordSecurityEvent(
    env,
    auth.userId,
    auth.deviceId,
    "TOTP_ENABLED",
    "Two-factor authentication enabled",
    request.headers.get("CF-Connecting-IP") || "0.0.0.0"
  );

  return jsonResponse({ totpEnabled: true });
}

export async function handleTotpDisable(request: Request, env: WorkerEnv): Promise<Response> {
  const { auth, error } = await authenticateRequest(request, env);
  if (error || !auth) return error!;

  let body: { code?: string };
  try {
    body = await request.json();
  } catch {
    return errorResponse("Invalid JSON body", "BAD_REQUEST", 400);
  }
  const code = (body.code || "").trim();

  const user = await env.DB.prepare(
    "SELECT totp_enabled, totp_secret_encrypted FROM users WHERE id = ?"
  )
    .bind(auth.userId)
    .first<Pick<UserRow, "totp_enabled" | "totp_secret_encrypted">>();

  if (!user || user.totp_enabled !== 1 || !user.totp_secret_encrypted) {
    return errorResponse("TOTP is not enabled", "TOTP_NOT_ENABLED", 400);
  }

  const secret = await decryptTotpSecret(user.totp_secret_encrypted, auth.userId, env);
  const ok = await verifyTotpCode(secret, code);
  if (!ok) {
    return errorResponse("Invalid TOTP code", "INVALID_TOTP", 400);
  }

  await env.DB.prepare(
    "UPDATE users SET totp_enabled = 0, totp_secret_encrypted = NULL, updated_at = ? WHERE id = ?"
  )
    .bind(Date.now(), auth.userId)
    .run();

  await recordSecurityEvent(
    env,
    auth.userId,
    auth.deviceId,
    "TOTP_DISABLED",
    "Two-factor authentication disabled",
    request.headers.get("CF-Connecting-IP") || "0.0.0.0"
  );

  return jsonResponse({ totpEnabled: false });
}
