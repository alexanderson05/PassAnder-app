import type { AuthContext, DeviceRow, SessionRow, WorkerEnv } from "../types.ts";
import { randomId, sha256Hex, verifyAccessJwt } from "../crypto/security.ts";

export function buildCorsHeaders(request: Request, env: WorkerEnv): Record<string, string> {
  const origin = request.headers.get("Origin");
  if (!origin) return {};
  const allowed = (env.ALLOWED_ORIGINS || "")
    .split(",")
    .map((item) => item.trim())
    .filter((item) => item.length > 0 && item !== "*");
  if (!allowed.includes(origin)) {
    return {};
  }
  return {
    "Access-Control-Allow-Origin": origin,
    "Access-Control-Allow-Methods": "GET, POST, PUT, DELETE, OPTIONS",
    "Access-Control-Allow-Headers": "Authorization, Content-Type",
    "Access-Control-Max-Age": "600",
    Vary: "Origin",
  };
}

export function withCorsHeaders(
  response: Response,
  request: Request,
  env: WorkerEnv
): Response {
  const corsHeaders = buildCorsHeaders(request, env);
  const entries = Object.entries(corsHeaders);
  if (entries.length === 0) return response;
  const headers = new Headers(response.headers);
  for (const [k, v] of entries) {
    headers.set(k, v);
  }
  return new Response(response.body, {
    status: response.status,
    statusText: response.statusText,
    headers,
  });
}

export function jsonResponse(
  data: unknown,
  status = 200,
  extraHeaders: Record<string, string> = {}
): Response {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
      "X-Content-Type-Options": "nosniff",
      "X-Frame-Options": "DENY",
      "Referrer-Policy": "no-referrer",
      ...extraHeaders,
    },
  });
}

export function errorResponse(
  message: string,
  code: string,
  status: number
): Response {
  return jsonResponse({ error: message, code }, status);
}

export async function enforceRateLimit(
  env: WorkerEnv,
  bucketKey: string,
  maxRequests: number,
  windowMs: number
): Promise<boolean> {
  const now = Date.now();
  const row = await env.DB.prepare(
    "SELECT bucket_key, window_start, request_count FROM rate_limits WHERE bucket_key = ?"
  )
    .bind(bucketKey)
    .first<{ bucket_key: string; window_start: number; request_count: number }>();

  if (!row || now - row.window_start >= windowMs) {
    await env.DB.prepare(
      "INSERT OR REPLACE INTO rate_limits (bucket_key, window_start, request_count) VALUES (?, ?, 1)"
    )
      .bind(bucketKey, now)
      .run();
    return true;
  }

  if (row.request_count >= maxRequests) {
    return false;
  }

  await env.DB.prepare(
    "UPDATE rate_limits SET request_count = request_count + 1 WHERE bucket_key = ?"
  )
    .bind(bucketKey)
    .run();
  return true;
}

export async function recordSecurityEvent(
  env: WorkerEnv,
  userId: string,
  deviceId: string,
  eventType: string,
  description: string,
  ipAddress: string
): Promise<void> {
  const ipHash = await sha256Hex(ipAddress);
  await env.DB.prepare(
    `INSERT INTO security_events (id, user_id, device_id, event_type, description, ip_hash, created_at)
     VALUES (?, ?, ?, ?, ?, ?, ?)`
  )
    .bind(randomId("evt"), userId, deviceId, eventType, description, ipHash.slice(0, 16), Date.now())
    .run();
}

export async function authenticateRequest(
  request: Request,
  env: WorkerEnv
): Promise<{ auth?: AuthContext; error?: Response }> {
  const authHeader = request.headers.get("Authorization") || "";
  if (!authHeader.startsWith("Bearer ")) {
    return { error: errorResponse("Missing bearer token", "UNAUTHORIZED", 401) };
  }
  const token = authHeader.slice(7).trim();
  const payload = await verifyAccessJwt(token, env);
  if (!payload) {
    return { error: errorResponse("Invalid or expired access token", "TOKEN_INVALID", 401) };
  }

  const session = await env.DB.prepare(
    "SELECT id, revoked_at, expires_at FROM sessions WHERE id = ? AND user_id = ?"
  )
    .bind(payload.sid, payload.sub)
    .first<Pick<SessionRow, "id" | "revoked_at" | "expires_at">>();

  if (!session || session.revoked_at !== null || session.expires_at <= Date.now()) {
    return { error: errorResponse("Session revoked or expired", "SESSION_REVOKED", 401) };
  }

  const device = await env.DB.prepare(
    "SELECT id, is_revoked, remote_lock_required FROM devices WHERE id = ? AND user_id = ?"
  )
    .bind(payload.did, payload.sub)
    .first<Pick<DeviceRow, "id" | "is_revoked" | "remote_lock_required">>();

  if (!device || device.is_revoked === 1) {
    return { error: errorResponse("Device has been revoked", "DEVICE_REVOKED", 401) };
  }

  if (device.remote_lock_required === 1) {
    return {
      error: errorResponse("Remote emergency lock active for this device", "REMOTE_LOCK_REQUIRED", 423),
    };
  }

  return {
    auth: {
      userId: payload.sub,
      email: payload.email,
      deviceId: payload.did,
      sessionId: payload.sid,
    },
  };
}
