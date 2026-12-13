package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.domain.model.SyncStatus

/**
 * Stores ONLY encrypted vault payloads locally.
 * `version` is the local cryptoVersion bound in the AEAD envelope AAD.
 * `syncedVersion` tracks the last confirmed Cloudflare D1 sync version for optimistic concurrency.
 */
@Entity(tableName = "encrypted_vault_entries")
data class EncryptedVaultEntryEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val version: Int,
    val encryptedEnvelopeJson: String,
    val deleted: Boolean,
    val syncStatus: SyncStatus,
    val updatedAt: Long,
    val conflictRemoteEnvelopeJson: String? = null,
    val conflictRemoteVersion: Int? = null,
    val syncedVersion: Int = 0
)

@Entity(tableName = "vault_key_metadata")
data class VaultKeyMetadataEntity(
    @PrimaryKey val userId: String,
    val vaultId: String,
    val wrappedKeyBundleJson: String,
    val biometricCiphertextBase64: String? = null,
    val biometricIvBase64: String? = null,
    val biometricAad: String? = null,
    val isOfflineOnly: Boolean = false,
    val updatedAt: Long,
    val pendingCloudUpload: Boolean = false,
    val cloudKeyVersion: Int = 1
)

@Entity(tableName = "cached_devices")
data class DeviceCacheEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val deviceName: String,
    val deviceModel: String,
    val osVersion: String,
    val isCurrentDevice: Boolean,
    val isAuthorized: Boolean,
    val isRevoked: Boolean,
    val remoteLockRequired: Boolean,
    val lastSyncAt: Long?,
    val createdAt: Long
)

@Entity(tableName = "security_events")
data class SecurityEventEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val eventType: String,
    val deviceId: String,
    val description: String,
    val createdAt: Long,
    val deviceName: String = "",
    val isRead: Boolean = true,
    val highPriority: Boolean = false,
    val isRemote: Boolean = false,
    val serverReported: Boolean = true,
    val readReceiptPending: Boolean = false,
    val notificationHandled: Boolean = false
)

@Entity(tableName = "support_tickets")
data class SupportTicketEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val accountEmail: String,
    val deviceId: String,
    val subject: String,
    val category: String,
    val description: String,
    val status: String,
    val createdAt: Long
)
