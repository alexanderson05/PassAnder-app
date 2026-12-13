import type { WorkerEnv } from "./types.ts";
import {
  buildCorsHeaders,
  errorResponse,
  jsonResponse,
  withCorsHeaders,
} from "./middleware/rateLimit.ts";
import {
  handleLogin,
  handleLogout,
  handleRefresh,
  handleRegister,
  handleResendVerification,
  handleVerifyEmail,
} from "./routes/auth.ts";
import { handleTotpDisable, handleTotpEnable, handleTotpSetup } from "./routes/totp.ts";
import { handleGetKeyBundle, handlePutKeyBundle, handleSync } from "./routes/vault.ts";
import {
  handleCreateSupportTicket,
  handleEmergencyLock,
  handleListDevices,
  handleListSecurityEvents,
  handleListSupportTickets,
  handlePairingAck,
  handlePairingComplete,
  handlePairingFetch,
  handlePairingInitiate,
  handleRemoveDevice,
  handleRevokeDevice,
} from "./routes/devices.ts";
import {
  handleListNotifications,
  handleMarkNotificationRead,
  handlePostUnlockEvent,
} from "./routes/securityNotifications.ts";
import { handleRegisterFcmToken, handleRevokeFcmToken } from "./routes/fcm.ts";

async function routeRequest(request: Request, env: WorkerEnv): Promise<Response> {
  const url = new URL(request.url);
  const path = url.pathname;
  const method = request.method.toUpperCase();

  if (method === "OPTIONS") {
    return new Response(null, {
      status: 204,
      headers: {
        ...buildCorsHeaders(request, env),
        "Cache-Control": "no-store",
      },
    });
  }

  if (path === "/health" && method === "GET") {
    return jsonResponse({ status: "ok", service: "passander-api", version: "1.0.0" });
  }

  if (path === "/api/v1/auth/register" && method === "POST") {
    return await handleRegister(request, env);
  }
  if (path === "/api/v1/auth/verify-email" && method === "POST") {
    return await handleVerifyEmail(request, env);
  }
  if (path === "/api/v1/auth/resend-verification" && method === "POST") {
    return await handleResendVerification(request, env);
  }
  if (path === "/api/v1/auth/login" && method === "POST") {
    return await handleLogin(request, env);
  }
  if (path === "/api/v1/auth/refresh" && method === "POST") {
    return await handleRefresh(request, env);
  }
  if (path === "/api/v1/auth/logout" && method === "POST") {
    return await handleLogout(request, env);
  }

  if (path === "/api/v1/totp/setup" && method === "POST") {
    return await handleTotpSetup(request, env);
  }
  if (path === "/api/v1/totp/enable" && method === "POST") {
    return await handleTotpEnable(request, env);
  }
  if (path === "/api/v1/totp/disable" && method === "POST") {
    return await handleTotpDisable(request, env);
  }

  if (path === "/api/v1/vault/key-bundle" && method === "GET") {
    return await handleGetKeyBundle(request, env);
  }
  if (path === "/api/v1/vault/key-bundle" && method === "PUT") {
    return await handlePutKeyBundle(request, env);
  }
  if (path === "/api/v1/vault/sync" && method === "POST") {
    return await handleSync(request, env);
  }

  if (path === "/api/v1/devices" && method === "GET") {
    return await handleListDevices(request, env);
  }
  if (path === "/api/v1/devices/fcm-token" && method === "POST") {
    return await handleRegisterFcmToken(request, env);
  }
  if (path === "/api/v1/devices/fcm-token" && method === "DELETE") {
    return await handleRevokeFcmToken(request, env);
  }
  const revokeMatch = path.match(/^\/api\/v1\/devices\/([^/]+)\/revoke$/);
  if (revokeMatch && method === "POST") {
    return await handleRevokeDevice(request, env, decodeURIComponent(revokeMatch[1]));
  }
  const deviceMatch = path.match(/^\/api\/v1\/devices\/([^/]+)$/);
  if (deviceMatch && method === "DELETE") {
    return await handleRemoveDevice(request, env, decodeURIComponent(deviceMatch[1]));
  }
  if (path === "/api/v1/security/emergency-lock" && method === "POST") {
    return await handleEmergencyLock(request, env);
  }
  if (path === "/api/v1/security/events" && method === "GET") {
    return await handleListSecurityEvents(request, env);
  }
  if (path === "/api/v1/security/events" && method === "POST") {
    return await handlePostUnlockEvent(request, env);
  }
  if (path === "/api/v1/security/notifications" && method === "GET") {
    return await handleListNotifications(request, env);
  }
  const notificationReadMatch = path.match(/^\/api\/v1\/security\/notifications\/([^/]+)\/read$/);
  if (notificationReadMatch && method === "POST") {
    return await handleMarkNotificationRead(
      request,
      env,
      decodeURIComponent(notificationReadMatch[1])
    );
  }

  if (path === "/api/v1/pairing/initiate" && method === "POST") {
    return await handlePairingInitiate(request, env);
  }
  if (path === "/api/v1/pairing/complete" && method === "POST") {
    return await handlePairingComplete(request, env);
  }
  const pairingAckMatch = path.match(/^\/api\/v1\/pairing\/([^/]+)\/ack$/);
  if (pairingAckMatch && method === "POST") {
    return await handlePairingAck(request, env, decodeURIComponent(pairingAckMatch[1]));
  }
  const pairingMatch = path.match(/^\/api\/v1\/pairing\/([^/]+)$/);
  if (pairingMatch && method === "GET") {
    return await handlePairingFetch(request, env, decodeURIComponent(pairingMatch[1]));
  }

  if (path === "/api/v1/support/tickets" && method === "GET") {
    return await handleListSupportTickets(request, env);
  }
  if (path === "/api/v1/support/tickets" && method === "POST") {
    return await handleCreateSupportTicket(request, env);
  }

  return errorResponse("Route not found", "NOT_FOUND", 404);
}

export default {
  async fetch(request: Request, env: WorkerEnv): Promise<Response> {
    try {
      const response = await routeRequest(request, env);
      return withCorsHeaders(response, request, env);
    } catch {
      return withCorsHeaders(errorResponse("Internal server error", "INTERNAL_ERROR", 500), request, env);
    }
  },
};
