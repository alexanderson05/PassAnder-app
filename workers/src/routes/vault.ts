import type { WorkerEnv } from "../types.ts";
import { authenticateRequest, errorResponse, jsonResponse } from "../middleware/rateLimit.ts";
import {
  emitVaultNotificationFromBatch,
  triggerBulkDeleteIncident,
} from "./securityNotifications.ts";
import { deliverNotificationsForEvent } from "./fcm.ts";

export async function handleGetKeyBundle(request: Request, env: WorkerEnv): Promise<Response> {
  const { auth, error } = await authenticateRequest(request, env);
  if (error || !auth) return error!;

  const row = await env.DB.prepare(
    "SELECT vault_id, wrapped_vek_bundle_json, key_version, updated_at FROM vault_key_bundles WHERE user_id = ?"
  )
    .bind(auth.userId)
    .first<{
      vault_id: string;
      wrapped_vek_bundle_json: string;
      key_version: number;
      updated_at: number;
    }>();

  if (!row) {
    return errorResponse("Vault key bundle not initialized", "NOT_FOUND", 404);
  }

  return jsonResponse({
    vaultId: row.vault_id,
    wrappedKeyBundleJson: row.wrapped_vek_bundle_json,
    keyVersion: row.key_version,
    updatedAt: row.updated_at,
  });
}

export async function handlePutKeyBundle(request: Request, env: WorkerEnv): Promise<Response> {
  const { auth, error } = await authenticateRequest(request, env);
  if (error || !auth) return error!;

  let body: { vaultId?: string; wrappedKeyBundleJson?: string; keyVersion?: number };
  try {
    body = await request.json();
  } catch {
    return errorResponse("Invalid JSON body", "BAD_REQUEST", 400);
  }

  const keyVersion = body.keyVersion;
  if (
    !body.vaultId ||
    !body.wrappedKeyBundleJson ||
    typeof keyVersion !== "number" ||
    !Number.isInteger(keyVersion) ||
    keyVersion < 1
  ) {
    return errorResponse("Missing or invalid wrapped key bundle fields", "BAD_REQUEST", 400);
  }

  let parsed: { wrappedVekCiphertext?: string; vaultSalt?: string };
  try {
    parsed = JSON.parse(body.wrappedKeyBundleJson) as {
      wrappedVekCiphertext?: string;
      vaultSalt?: string;
    };
  } catch {
    return errorResponse("Malformed wrapped key bundle JSON", "BAD_REQUEST", 400);
  }
  if (!parsed || !parsed.wrappedVekCiphertext || !parsed.vaultSalt) {
    return errorResponse("Malformed wrapped key bundle", "BAD_REQUEST", 400);
  }

  const existing = await env.DB.prepare(
    "SELECT vault_id, wrapped_vek_bundle_json, key_version, updated_at FROM vault_key_bundles WHERE user_id = ?"
  )
    .bind(auth.userId)
    .first<{
      vault_id: string;
      wrapped_vek_bundle_json: string;
      key_version: number;
      updated_at: number;
    }>();

  if (existing) {
    if (keyVersion < existing.key_version) {
      return errorResponse(
        `Stale keyVersion ${keyVersion}; server holds version ${existing.key_version}`,
        "KEY_VERSION_CONFLICT",
        409
      );
    }
    if (keyVersion === existing.key_version) {
      if (
        existing.wrapped_vek_bundle_json === body.wrappedKeyBundleJson &&
        existing.vault_id === body.vaultId
      ) {
        return jsonResponse({
          vaultId: existing.vault_id,
          keyVersion: existing.key_version,
          updatedAt: existing.updated_at,
        });
      }
      return errorResponse(
        `Key bundle conflict at keyVersion ${keyVersion}; increment keyVersion before rotating`,
        "KEY_VERSION_CONFLICT",
        409
      );
    }
  }

  const now = Date.now();
  await env.DB.prepare(
    `INSERT OR REPLACE INTO vault_key_bundles (user_id, vault_id, wrapped_vek_bundle_json, key_version, updated_at)
     VALUES (?, ?, ?, ?, ?)`
  )
    .bind(auth.userId, body.vaultId, body.wrappedKeyBundleJson, keyVersion, now)
    .run();

  return jsonResponse({
    vaultId: body.vaultId,
    keyVersion,
    updatedAt: now,
  });
}

interface SyncChangeInput {
  id: string;
  baseVersion: number;
  cryptoVersion?: number;
  encryptedPayloadJson: string;
  deleted: boolean;
  updatedAt: number;
}

function isValidEncryptedPayload(payloadJson: string): boolean {
  try {
    const obj = JSON.parse(payloadJson) as Record<string, unknown>;
    if (!obj || typeof obj !== "object") return false;
    const hasCt = typeof obj.ct === "string" || typeof obj.ciphertext === "string";
    const hasIv = typeof obj.iv === "string" || typeof obj.nonce === "string";
    return hasCt && hasIv;
  } catch {
    return false;
  }
}

export async function handleSync(request: Request, env: WorkerEnv): Promise<Response> {
  const { auth, error } = await authenticateRequest(request, env);
  if (error || !auth) return error!;

  let body: { sinceTimestamp?: number; changes?: SyncChangeInput[] };
  try {
    body = await request.json();
  } catch {
    return errorResponse("Invalid JSON body", "BAD_REQUEST", 400);
  }

  const sinceTimestamp = Number(body.sinceTimestamp || 0);
  const changes = Array.isArray(body.changes) ? body.changes : [];
  const now = Date.now();
  await env.DB.prepare(
    "INSERT OR IGNORE INTO account_security_state (user_id, bulk_delete_cooldown_until) VALUES (?, 0)"
  ).bind(auth.userId).run();

  const appliedIds: string[] = [];
  const appliedRecords: Array<{ id: string; version: number; cryptoVersion: number }> = [];
  const conflicts: Array<{
    id: string;
    clientBaseVersion: number;
    serverRecord: {
      id: string;
      version: number;
      cryptoVersion: number;
      encryptedPayloadJson: string;
      deleted: boolean;
      updatedAt: number;
      updatedByDeviceId: string;
    };
  }> = [];
  let successfulDeleteTransition = false;

  for (const change of changes) {
    if (
      typeof change.id !== "string" ||
      change.id.length === 0 ||
      typeof change.baseVersion !== "number" ||
      !Number.isSafeInteger(change.baseVersion) ||
      change.baseVersion < 0 ||
      typeof change.encryptedPayloadJson !== "string" ||
      !change.encryptedPayloadJson ||
      typeof change.deleted !== "boolean" ||
      !isValidEncryptedPayload(change.encryptedPayloadJson)
    ) {
      return errorResponse("Invalid sync change payload", "BAD_REQUEST", 400);
    }

    const existing = await env.DB.prepare(
      `SELECT id, version, crypto_version, encrypted_payload_json, deleted, updated_at, updated_by_device_id
       FROM vault_records WHERE user_id = ? AND id = ?`
    )
      .bind(auth.userId, change.id)
      .first<{
        id: string;
        version: number;
        crypto_version: number;
        encrypted_payload_json: string;
        deleted: number;
        updated_at: number;
        updated_by_device_id: string;
      }>();

    const requestedCryptoVersion =
      typeof change.cryptoVersion === "number" &&
      Number.isInteger(change.cryptoVersion) &&
      change.cryptoVersion >= 1
        ? change.cryptoVersion
        : Math.max(1, (existing?.version ?? change.baseVersion) + 1);

    if (!existing) {
      const newVersion = Math.max(1, change.baseVersion + 1);
      const createStatements = [
        env.DB.prepare(
          `INSERT OR IGNORE INTO vault_records
             (id, user_id, version, crypto_version, encrypted_payload_json, deleted, updated_at, updated_by_device_id)
           VALUES (?, ?, ?, ?, ?, ?, ?, ?)`
        ).bind(
          change.id,
          auth.userId,
          newVersion,
          requestedCryptoVersion,
          change.encryptedPayloadJson,
          change.deleted ? 1 : 0,
          now,
          auth.deviceId
        ),
      ];
      const createResult = await env.DB.batch(createStatements);
      if (createResult[0]?.meta?.changes) {
        appliedIds.push(change.id);
        appliedRecords.push({ id: change.id, version: newVersion, cryptoVersion: requestedCryptoVersion });
        if (!change.deleted) {
          try {
            const noticeResults = await env.DB.batch([
              emitVaultNotificationFromBatch(env, {
                eventId: `vault-create:${auth.userId}:${change.id}:${newVersion}`,
                userId: auth.userId,
                sourceDeviceId: auth.deviceId,
                eventType: "VAULT_ITEM_CREATED",
                description: "A new secure item was added.",
                createdAt: now,
              }),
            ]);
            if (noticeResults[0]?.meta?.changes) {
              await deliverNotificationsForEvent(env, `vault-create:${auth.userId}:${change.id}:${newVersion}`);
            }
          } catch {
            // Vault state remains committed when notification storage is unavailable.
          }
        }
        continue;
      }

      const racedRecord = await env.DB.prepare(
        `SELECT id, version, crypto_version, encrypted_payload_json, deleted, updated_at, updated_by_device_id
         FROM vault_records WHERE user_id = ? AND id = ?`
      )
        .bind(auth.userId, change.id)
        .first<{
          id: string;
          version: number;
          crypto_version: number;
          encrypted_payload_json: string;
          deleted: number;
          updated_at: number;
          updated_by_device_id: string;
        }>();
      if (
        racedRecord &&
        racedRecord.encrypted_payload_json === change.encryptedPayloadJson &&
        (racedRecord.deleted === 1) === change.deleted
      ) {
        appliedIds.push(change.id);
        appliedRecords.push({
          id: change.id,
          version: racedRecord.version,
          cryptoVersion: racedRecord.crypto_version || racedRecord.version,
        });
      } else if (racedRecord) {
        conflicts.push({
          id: change.id,
          clientBaseVersion: change.baseVersion,
          serverRecord: {
            id: racedRecord.id,
            version: racedRecord.version,
            cryptoVersion: racedRecord.crypto_version || racedRecord.version,
            encryptedPayloadJson: racedRecord.encrypted_payload_json,
            deleted: racedRecord.deleted === 1,
            updatedAt: racedRecord.updated_at,
            updatedByDeviceId: racedRecord.updated_by_device_id,
          },
        });
      }
    } else if (existing.version === change.baseVersion) {
      const nextVersion = existing.version + 1;
      const isTombstoneTransition = change.deleted && existing.deleted === 0;
      const updateStatement = env.DB.prepare(
        `UPDATE vault_records
         SET version = ?, crypto_version = ?, encrypted_payload_json = ?, deleted = ?, updated_at = ?, updated_by_device_id = ?
         WHERE user_id = ? AND id = ? AND version = ? ${isTombstoneTransition ? "AND deleted = 0" : ""}`
      ).bind(
          nextVersion,
          requestedCryptoVersion,
          change.encryptedPayloadJson,
          change.deleted ? 1 : 0,
          now,
          auth.deviceId,
          auth.userId,
          change.id,
          existing.version
        );
      const updateStatements = [updateStatement];
      if (isTombstoneTransition) {
        updateStatements.push(
          env.DB.prepare(
            `INSERT OR IGNORE INTO vault_delete_transitions
               (id, user_id, record_id, record_version, device_id, created_at)
             SELECT ?, ?, ?, ?, ?, ? WHERE changes() > 0`
          ).bind(
            `delete:${auth.userId}:${change.id}:${nextVersion}`,
            auth.userId,
            change.id,
            nextVersion,
            auth.deviceId,
            now
          )
        );
      }
      const updateResults = await env.DB.batch(updateStatements);
      if (!updateResults[0]?.meta?.changes) {
        const latest = await env.DB.prepare(
          `SELECT id, version, crypto_version, encrypted_payload_json, deleted, updated_at, updated_by_device_id
           FROM vault_records WHERE user_id = ? AND id = ?`
        )
          .bind(auth.userId, change.id)
          .first<{
            id: string;
            version: number;
            crypto_version: number;
            encrypted_payload_json: string;
            deleted: number;
            updated_at: number;
            updated_by_device_id: string;
          }>();
        if (
          latest &&
          latest.encrypted_payload_json === change.encryptedPayloadJson &&
          (latest.deleted === 1) === change.deleted
        ) {
          appliedIds.push(change.id);
          appliedRecords.push({
            id: change.id,
            version: latest.version,
            cryptoVersion: latest.crypto_version || latest.version,
          });
        } else if (latest) {
          conflicts.push({
            id: change.id,
            clientBaseVersion: change.baseVersion,
            serverRecord: {
              id: latest.id,
              version: latest.version,
              cryptoVersion: latest.crypto_version || latest.version,
              encryptedPayloadJson: latest.encrypted_payload_json,
              deleted: latest.deleted === 1,
              updatedAt: latest.updated_at,
              updatedByDeviceId: latest.updated_by_device_id,
            },
          });
        }
        continue;
      }
      successfulDeleteTransition ||= isTombstoneTransition && Boolean(updateResults[1]?.meta?.changes);
      appliedIds.push(change.id);
      appliedRecords.push({ id: change.id, version: nextVersion, cryptoVersion: requestedCryptoVersion });
      if (isTombstoneTransition && updateResults[1]?.meta?.changes) {
        try {
          const noticeResults = await env.DB.batch([
            emitVaultNotificationFromBatch(env, {
              eventId: `vault-delete:${auth.userId}:${change.id}:${nextVersion}`,
              userId: auth.userId,
              sourceDeviceId: auth.deviceId,
              eventType: "VAULT_ITEM_DELETED",
              description: "A secure item was deleted.",
              createdAt: now,
            }),
          ]);
          if (noticeResults[0]?.meta?.changes) {
            await deliverNotificationsForEvent(env, `vault-delete:${auth.userId}:${change.id}:${nextVersion}`);
          }
        } catch {
          // Vault state remains committed when notification storage is unavailable.
        }
      }
    } else if (
      existing.encrypted_payload_json === change.encryptedPayloadJson &&
      (existing.deleted === 1) === change.deleted
    ) {
      appliedIds.push(change.id);
      appliedRecords.push({
        id: change.id,
        version: existing.version,
        cryptoVersion: existing.crypto_version || existing.version,
      });
    } else {
      conflicts.push({
        id: change.id,
        clientBaseVersion: change.baseVersion,
        serverRecord: {
          id: existing.id,
          version: existing.version,
          cryptoVersion: existing.crypto_version || existing.version,
          encryptedPayloadJson: existing.encrypted_payload_json,
          deleted: existing.deleted === 1,
          updatedAt: existing.updated_at,
          updatedByDeviceId: existing.updated_by_device_id,
        },
      });
    }
  }

  if (successfulDeleteTransition) {
    const securityCooldownTriggered = await triggerBulkDeleteIncident(env, auth.userId, auth.deviceId, now);
    if (securityCooldownTriggered) {
      return errorResponse(
        "Unusual vault deletion activity was detected. Sessions were signed out; try again after the temporary cooldown.",
        "SECURITY_COOLDOWN",
        423
      );
    }
  }

  const remoteRows = await env.DB.prepare(
    `SELECT id, version, crypto_version, encrypted_payload_json, deleted, updated_at, updated_by_device_id
     FROM vault_records WHERE user_id = ? AND updated_at > ? ORDER BY updated_at ASC`
  )
    .bind(auth.userId, sinceTimestamp)
    .all<{
      id: string;
      version: number;
      crypto_version: number;
      encrypted_payload_json: string;
      deleted: number;
      updated_at: number;
      updated_by_device_id: string;
    }>();

  await env.DB.prepare("UPDATE devices SET last_sync_at = ?, updated_at = ? WHERE id = ? AND user_id = ?")
    .bind(now, now, auth.deviceId, auth.userId)
    .run();

  return jsonResponse({
    serverTimestamp: now,
    appliedIds,
    appliedRecords,
    conflicts,
    remoteChanges: remoteRows.results.map((r) => ({
      id: r.id,
      version: r.version,
      cryptoVersion: r.crypto_version || r.version,
      encryptedPayloadJson: r.encrypted_payload_json,
      deleted: r.deleted === 1,
      updatedAt: r.updated_at,
      updatedByDeviceId: r.updated_by_device_id,
    })),
    remoteLockRequired: false,
  });
}
