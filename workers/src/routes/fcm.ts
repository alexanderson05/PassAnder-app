import type { AuthContext, WorkerEnv } from "../types.ts";
import { authenticateRequest, errorResponse, jsonResponse } from "../middleware/rateLimit.ts";

const FCM_SCOPE = "https://www.googleapis.com/auth/firebase.messaging";
const FCM_TOKEN_URL = "https://oauth2.googleapis.com/token";

function base64Url(bytes: Uint8Array): string {
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
}

function encodeJson(value: unknown): string {
  return base64Url(new TextEncoder().encode(JSON.stringify(value)));
}

function decodePrivateKey(pem: string): Uint8Array {
  const body = pem
    .replace(/\\n/g, "\n")
    .replace(/-----BEGIN PRIVATE KEY-----|-----END PRIVATE KEY-----|\s/g, "");
  const binary = atob(body);
  return Uint8Array.from(binary, (character) => character.charCodeAt(0));
}

function toArrayBuffer(bytes: Uint8Array): ArrayBuffer {
  const copy = new Uint8Array(bytes.byteLength);
  copy.set(bytes);
  return copy.buffer;
}

async function getFcmAccessToken(env: WorkerEnv): Promise<string | null> {
  if (!env.FIREBASE_PROJECT_ID || !env.FIREBASE_CLIENT_EMAIL || !env.FIREBASE_PRIVATE_KEY) return null;

  const now = Math.floor(Date.now() / 1000);
  const unsignedJwt = `${encodeJson({ alg: "RS256", typ: "JWT" })}.${encodeJson({
    iss: env.FIREBASE_CLIENT_EMAIL,
    scope: FCM_SCOPE,
    aud: FCM_TOKEN_URL,
    iat: now,
    exp: now + 3600,
  })}`;
  const key = await crypto.subtle.importKey(
    "pkcs8",
    toArrayBuffer(decodePrivateKey(env.FIREBASE_PRIVATE_KEY)),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const signature = new Uint8Array(
    await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, new TextEncoder().encode(unsignedJwt))
  );
  const assertion = `${unsignedJwt}.${base64Url(signature)}`;

  const response = await fetch(FCM_TOKEN_URL, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion,
    }),
    signal: AbortSignal.timeout(5000),
  });
  if (!response.ok) {
    console.warn(`FCM OAuth token request failed (${response.status})`);
    return null;
  }
  const tokenResponse = (await response.json()) as { access_token?: unknown };
  return typeof tokenResponse.access_token === "string" ? tokenResponse.access_token : null;
}

async function sendFcmEvent(
  env: WorkerEnv,
  accessToken: string,
  projectId: string,
  token: string,
  eventId: string,
  type: string,
  highPriority: boolean,
  deviceId: string,
  userId: string
): Promise<void> {
  const url = `https://fcm.googleapis.com/v1/projects/${encodeURIComponent(projectId)}/messages:send`;
  for (let attempt = 0; attempt < 3; attempt++) {
    let response: Response;
    try {
      response = await fetch(url, {
        method: "POST",
        headers: {
          Authorization: `Bearer ${accessToken}`,
          "Content-Type": "application/json",
        },
        body: JSON.stringify({
          message: {
            token,
            data: { eventId, type },
            ...(highPriority ? { android: { priority: "HIGH" } } : {}),
          },
        }),
        signal: AbortSignal.timeout(5000),
      });
    } catch {
      if (attempt < 2) {
        await new Promise((resolve) => setTimeout(resolve, 200 * (attempt + 1)));
      } else {
        console.warn("FCM send failed after retries");
      }
      continue;
    }
    if (response.ok) return;

    let errorStatus: unknown;
    try {
      const body = (await response.json()) as { error?: { status?: unknown } };
      errorStatus = body.error?.status;
    } catch {
      errorStatus = null;
    }
    if (response.status === 404 && errorStatus === "UNREGISTERED") {
      await env.DB.prepare(
        "DELETE FROM device_fcm_tokens WHERE device_id = ? AND user_id = ? AND token = ?"
      )
        .bind(deviceId, userId, token)
        .run()
        .catch((error: unknown) => {
          const errorName = error instanceof Error ? error.name : "D1Error";
          console.error(`FCM invalid-token cleanup failed (${errorName})`);
        });
      return;
    }
    if (response.status < 500 && response.status !== 429) {
      console.warn(`FCM send rejected (${response.status})`);
      return;
    }
    if (attempt < 2) {
      await new Promise((resolve) => setTimeout(resolve, 200 * (attempt + 1)));
    } else {
      console.warn(`FCM send failed after retries (${response.status})`);
    }
  }
}

export async function deliverNotificationsForEvent(env: WorkerEnv, eventId: string): Promise<void> {
  try {
    if (!env.FIREBASE_PROJECT_ID || !env.FIREBASE_CLIENT_EMAIL || !env.FIREBASE_PRIVATE_KEY) return;
    const recipients = await env.DB.prepare(
      `SELECT n.id AS notification_id, n.event_type, n.high_priority, d.id AS device_id, d.user_id, t.token
       FROM security_notifications n
       JOIN devices d ON d.id = n.recipient_device_id AND d.user_id = n.user_id
       JOIN device_fcm_tokens t ON t.device_id = d.id AND t.user_id = d.user_id
       WHERE n.id = ? || ':' || d.id
         AND d.is_authorized = 1 AND d.is_revoked = 0`
    )
      .bind(eventId)
      .all<{
        notification_id: string;
        event_type: string;
        high_priority: number;
        device_id: string;
        user_id: string;
        token: string;
      }>();
    if (recipients.results.length === 0) return;

    const accessToken = await getFcmAccessToken(env);
    if (!accessToken) return;
    await Promise.all(
      recipients.results.map((recipient) =>
        sendFcmEvent(
          env,
          accessToken,
          env.FIREBASE_PROJECT_ID!,
          recipient.token,
          recipient.notification_id,
          recipient.event_type,
          recipient.high_priority === 1,
          recipient.device_id,
          recipient.user_id
        )
      )
    );
  } catch {
    console.warn("FCM delivery preparation failed; durable notification remains available for catch-up");
  }
}

async function requireAuthorizedDevice(
  env: WorkerEnv,
  auth: AuthContext
): Promise<boolean> {
  const device = await env.DB.prepare(
    "SELECT id FROM devices WHERE id = ? AND user_id = ? AND is_authorized = 1 AND is_revoked = 0"
  )
    .bind(auth.deviceId, auth.userId)
    .first<{ id: string }>();
  return device !== null;
}

export async function handleRegisterFcmToken(request: Request, env: WorkerEnv): Promise<Response> {
  const { auth, error } = await authenticateRequest(request, env);
  if (error || !auth) return error!;
  if (!(await requireAuthorizedDevice(env, auth))) {
    return errorResponse("Device is not authorized", "DEVICE_NOT_AUTHORIZED", 403);
  }

  let body: unknown;
  try {
    body = await request.json();
  } catch {
    return errorResponse("Invalid JSON body", "BAD_REQUEST", 400);
  }
  if (
    !body ||
    typeof body !== "object" ||
    Array.isArray(body) ||
    Object.keys(body).some((key) => key !== "token") ||
    typeof (body as { token?: unknown }).token !== "string"
  ) {
    return errorResponse("A valid FCM token is required", "BAD_REQUEST", 400);
  }
  const token = (body as { token: string }).token;
  if (!token || token.length > 4096 || token.trim() !== token || /[\u0000-\u001f\u007f]/.test(token)) {
    return errorResponse("A valid FCM token is required", "BAD_REQUEST", 400);
  }

  const now = Date.now();
  try {
    const result = await env.DB.prepare(
      `INSERT INTO device_fcm_tokens (device_id, user_id, token, created_at, updated_at)
       SELECT id, user_id, ?, ?, ? FROM devices
       WHERE id = ? AND user_id = ? AND is_authorized = 1 AND is_revoked = 0
       ON CONFLICT(device_id) DO UPDATE SET token = excluded.token, updated_at = excluded.updated_at`
    )
      .bind(token, now, now, auth.deviceId, auth.userId)
      .run();
    if (!result.meta?.changes) {
      return errorResponse("Device is not authorized", "DEVICE_NOT_AUTHORIZED", 403);
    }
  } catch {
    return errorResponse("FCM token is already registered to another device", "TOKEN_CONFLICT", 409);
  }
  return jsonResponse({ registered: true });
}

export async function handleRevokeFcmToken(request: Request, env: WorkerEnv): Promise<Response> {
  const { auth, error } = await authenticateRequest(request, env);
  if (error || !auth) return error!;
  if (!(await requireAuthorizedDevice(env, auth))) {
    return errorResponse("Device is not authorized", "DEVICE_NOT_AUTHORIZED", 403);
  }

  await env.DB.prepare(
    `DELETE FROM device_fcm_tokens
     WHERE device_id = ? AND user_id = ?
       AND EXISTS (
         SELECT 1 FROM devices
         WHERE id = ? AND user_id = ? AND is_authorized = 1 AND is_revoked = 0
       )`
  )
    .bind(auth.deviceId, auth.userId, auth.deviceId, auth.userId)
    .run();
  return jsonResponse({ registered: false });
}
