package com.example.domain.model

import com.example.crypto.EncryptedEnvelope
import kotlinx.serialization.Serializable

enum class EntryType {
    WEBSITE,
    EMAIL,
    GMAIL,
    SENSITIVE_NOTE,
    RECOVERY_CODE,
    SERVER_CREDENTIAL,
    API_KEY,
    WIFI_PASSWORD,
    CUSTOM
}

enum class SyncStatus {
    SYNCED,
    PENDING_UPLOAD,
    PENDING_DELETE,
    CONFLICT
}

enum class AppLanguage(val code: String) {
    ENGLISH("en"),
    PERSIAN("fa")
}

enum class AppThemeMode {
    DARK,
    LIGHT,
    SYSTEM
}

enum class AutoLockTimeout(val seconds: Long) {
    IMMEDIATE(0L),
    SECONDS_30(30L),
    MINUTES_1(60L),
    MINUTES_5(300L),
    MINUTES_15(900L)
}

@Serializable
data class VaultEntryPayload(
    val id: String,
    val entryType: EntryType,
    val title: String,
    val username: String = "",
    val secret: String = "",
    val host: String = "",
    val notes: String = "",
    val folder: String = "Personal",
    val category: String = "General",
    val tags: List<String> = emptyList(),
    val isFavorite: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val passwordUpdatedAt: Long = updatedAt
)

data class VaultEntry(
    val id: String,
    val entryType: EntryType,
    val title: String,
    val username: String,
    val secret: String,
    val host: String,
    val notes: String,
    val folder: String,
    val category: String,
    val tags: List<String>,
    val isFavorite: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val passwordUpdatedAt: Long,
    val version: Int,
    val syncStatus: SyncStatus,
    val conflictRemoteEnvelope: EncryptedEnvelope? = null,
    val conflictRemoteVersion: Int? = null,
    val hasSecret: Boolean = secret.isNotEmpty()
)

data class DeviceInfo(
    val id: String,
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

data class SupportTicketInfo(
    val id: String,
    val accountEmail: String,
    val deviceId: String,
    val subject: String,
    val category: String,
    val description: String,
    val status: String,
    val createdAt: Long
)

data class SecurityEventInfo(
    val id: String,
    val eventType: String,
    val deviceId: String,
    val description: String,
    val createdAt: Long,
    val deviceName: String = "",
    val isRead: Boolean = true,
    val highPriority: Boolean = false
)

data class AuditFinding(
    val entryId: String,
    val entryTitle: String,
    val reason: AuditReason
)

enum class AuditReason {
    WEAK_PASSWORD,
    DUPLICATE_PASSWORD,
    OUTDATED_PASSWORD
}

data class SecurityAuditReport(
    val totalChecked: Int,
    val score: Int,
    val weakEntries: List<AuditFinding>,
    val duplicateGroups: List<List<AuditFinding>>,
    val outdatedEntries: List<AuditFinding>
)
