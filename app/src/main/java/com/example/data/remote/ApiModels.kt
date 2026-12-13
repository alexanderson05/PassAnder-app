package com.example.data.remote

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class RegisterRequestDto(
    val email: String,
    val accountAuthVerifier: String,
    val deviceId: String,
    val deviceName: String,
    val deviceModel: String,
    val osVersion: String,
    val turnstileToken: String? = null
)

@JsonClass(generateAdapter = true)
data class RegisterResponseDto(
    val userId: String,
    val email: String,
    val emailVerified: Boolean,
    val verificationDispatchStatus: String,
    val devVerificationCode: String? = null
)

@JsonClass(generateAdapter = true)
data class VerifyEmailRequestDto(
    val email: String,
    val token: String
)

@JsonClass(generateAdapter = true)
data class VerifyEmailResponseDto(
    val verified: Boolean,
    val email: String
)

@JsonClass(generateAdapter = true)
data class ResendVerificationRequestDto(
    val email: String
)

@JsonClass(generateAdapter = true)
data class ResendVerificationResponseDto(
    val verificationDispatchStatus: String,
    val devVerificationCode: String? = null
)

@JsonClass(generateAdapter = true)
data class LoginRequestDto(
    val email: String,
    val accountAuthVerifier: String,
    val deviceId: String,
    val deviceName: String,
    val deviceModel: String,
    val osVersion: String,
    val totpCode: String? = null,
    val turnstileToken: String? = null
)

@JsonClass(generateAdapter = true)
data class AuthSessionResponseDto(
    val userId: String,
    val email: String,
    val emailVerified: Boolean,
    val totpEnabled: Boolean,
    val accessToken: String,
    val refreshToken: String,
    val expiresInSeconds: Long,
    val isNewDevice: Boolean,
    val newDeviceAlertMessage: String? = null
)

@JsonClass(generateAdapter = true)
data class RefreshRequestDto(
    val refreshToken: String,
    val deviceId: String
)

@JsonClass(generateAdapter = true)
data class LogoutResponseDto(
    val loggedOut: Boolean = true
)

@JsonClass(generateAdapter = true)
data class TotpSetupResponseDto(
    val secret: String,
    val otpauthUri: String
)

@JsonClass(generateAdapter = true)
data class TotpCodeRequestDto(
    val code: String
)

@JsonClass(generateAdapter = true)
data class TotpStatusResponseDto(
    val totpEnabled: Boolean
)

@JsonClass(generateAdapter = true)
data class VaultKeyBundleDto(
    val vaultId: String,
    val wrappedKeyBundleJson: String,
    val keyVersion: Int,
    val updatedAt: Long = 0L
)

@JsonClass(generateAdapter = true)
data class SyncRecordChangeDto(
    val id: String,
    val baseVersion: Int,
    val cryptoVersion: Int? = null,
    val encryptedPayloadJson: String,
    val deleted: Boolean,
    val updatedAt: Long
)

@JsonClass(generateAdapter = true)
data class SyncRequestDto(
    val sinceTimestamp: Long,
    val changes: List<SyncRecordChangeDto>
)

@JsonClass(generateAdapter = true)
data class RemoteVaultRecordDto(
    val id: String,
    val version: Int,
    val cryptoVersion: Int? = null,
    val encryptedPayloadJson: String,
    val deleted: Boolean,
    val updatedAt: Long,
    val updatedByDeviceId: String
)

@JsonClass(generateAdapter = true)
data class SyncAppliedRecordDto(
    val id: String,
    val version: Int,
    val cryptoVersion: Int
)

@JsonClass(generateAdapter = true)
data class SyncConflictDto(
    val id: String,
    val clientBaseVersion: Int,
    val serverRecord: RemoteVaultRecordDto
)

@JsonClass(generateAdapter = true)
data class SyncResponseDto(
    val serverTimestamp: Long,
    val appliedIds: List<String>,
    val appliedRecords: List<SyncAppliedRecordDto> = emptyList(),
    val conflicts: List<SyncConflictDto>,
    val remoteChanges: List<RemoteVaultRecordDto>,
    val remoteLockRequired: Boolean = false
)

@JsonClass(generateAdapter = true)
data class DeviceListResponseDto(
    val devices: List<DeviceDto>
)

@JsonClass(generateAdapter = true)
data class DeviceDto(
    val id: String,
    val deviceName: String,
    val deviceModel: String,
    val osVersion: String,
    val isAuthorized: Boolean,
    val isRevoked: Boolean,
    val remoteLockRequired: Boolean,
    val lastSyncAt: Long? = null,
    val createdAt: Long
)

@JsonClass(generateAdapter = true)
data class RevokeDeviceResponseDto(
    val revokedDeviceId: String,
    val revokedAt: Long
)

@JsonClass(generateAdapter = true)
data class RemoveDeviceResponseDto(
    val removedDeviceId: String
)

@JsonClass(generateAdapter = true)
data class FcmTokenRequestDto(
    val token: String
)

@JsonClass(generateAdapter = true)
data class FcmTokenResponseDto(
    val registered: Boolean
)

@JsonClass(generateAdapter = true)
data class EmergencyLockRequestDto(
    val revokeOtherDevices: Boolean,
    val targetDeviceIds: List<String> = emptyList(),
    val reason: String? = null
)

@JsonClass(generateAdapter = true)
data class EmergencyLockResponseDto(
    val emergencyLocked: Boolean,
    val revokedAt: Long,
    val offlineLimitationNotice: String
)

@JsonClass(generateAdapter = true)
data class PairingInitiateRequestDto(
    val targetDeviceId: String,
    val targetDeviceName: String,
    val ephemeralPublicKey: String,
    val pairingNonce: String
)

@JsonClass(generateAdapter = true)
data class PairingInitiateResponseDto(
    val pairingId: String,
    val expiresAtEpochMs: Long
)

@JsonClass(generateAdapter = true)
data class PairingCompleteRequestDto(
    val pairingId: String,
    val encryptedKeyBundleJson: String
)

@JsonClass(generateAdapter = true)
data class PairingStatusResponseDto(
    val pairingId: String,
    val status: String,
    val encryptedKeyBundleJson: String? = null
)

@JsonClass(generateAdapter = true)
data class PairingAckResponseDto(
    val pairingId: String,
    val status: String,
    val acknowledged: Boolean
)

@JsonClass(generateAdapter = true)
data class SupportTicketRequestDto(
    val subject: String,
    val category: String,
    val description: String
)

@JsonClass(generateAdapter = true)
data class SupportTicketDto(
    val id: String,
    val accountEmail: String? = null,
    val account_email: String? = null,
    val deviceId: String? = null,
    val device_id: String? = null,
    val subject: String,
    val category: String,
    val description: String,
    val status: String,
    val createdAt: Long? = null,
    val created_at: Long? = null
)

@JsonClass(generateAdapter = true)
data class SupportTicketListResponseDto(
    val tickets: List<SupportTicketDto>
)

@JsonClass(generateAdapter = true)
data class SecurityEventDto(
    val id: String,
    val event_type: String,
    val device_id: String,
    val description: String,
    val created_at: Long
)

@JsonClass(generateAdapter = true)
data class SecurityEventListResponseDto(
    val events: List<SecurityEventDto>
)

@JsonClass(generateAdapter = true)
data class SecurityEventRequestDto(
    val eventType: String,
    val eventId: String
)

@JsonClass(generateAdapter = true)
data class SecurityEventCreatedResponseDto(
    val accepted: Boolean,
    val eventId: String,
    val createdAt: Long
)

@JsonClass(generateAdapter = true)
data class SecurityNotificationDto(
    val id: String,
    val eventType: String,
    val deviceId: String,
    val deviceName: String,
    val description: String,
    val createdAt: Long,
    val isRead: Boolean,
    val highPriority: Boolean,
    val recipientDeviceName: String = ""
)

@JsonClass(generateAdapter = true)
data class SecurityNotificationListResponseDto(
    val events: List<SecurityNotificationDto>,
    val nextCursor: SecurityNotificationCursorDto? = null
)

@JsonClass(generateAdapter = true)
data class SecurityNotificationCursorDto(
    val createdAt: Long,
    val id: String
)

@JsonClass(generateAdapter = true)
data class SecurityNotificationReadResponseDto(
    val id: String,
    val isRead: Boolean
)
