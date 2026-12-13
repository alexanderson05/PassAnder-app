package com.example.data.remote

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

interface PassAnderApiService {

    @POST("api/v1/auth/register")
    suspend fun register(@Body request: RegisterRequestDto): Response<RegisterResponseDto>

    @POST("api/v1/auth/verify-email")
    suspend fun verifyEmail(@Body request: VerifyEmailRequestDto): Response<VerifyEmailResponseDto>

    @POST("api/v1/auth/resend-verification")
    suspend fun resendVerification(
        @Body request: ResendVerificationRequestDto
    ): Response<ResendVerificationResponseDto>

    @POST("api/v1/auth/login")
    suspend fun login(@Body request: LoginRequestDto): Response<AuthSessionResponseDto>

    @POST("api/v1/auth/refresh")
    suspend fun refresh(@Body request: RefreshRequestDto): Response<AuthSessionResponseDto>

    @POST("api/v1/auth/logout")
    suspend fun logout(@Header("Authorization") bearer: String): Response<LogoutResponseDto>

    @POST("api/v1/totp/setup")
    suspend fun setupTotp(@Header("Authorization") bearer: String): Response<TotpSetupResponseDto>

    @POST("api/v1/totp/enable")
    suspend fun enableTotp(
        @Header("Authorization") bearer: String,
        @Body request: TotpCodeRequestDto
    ): Response<TotpStatusResponseDto>

    @POST("api/v1/totp/disable")
    suspend fun disableTotp(
        @Header("Authorization") bearer: String,
        @Body request: TotpCodeRequestDto
    ): Response<TotpStatusResponseDto>

    @GET("api/v1/vault/key-bundle")
    suspend fun getKeyBundle(@Header("Authorization") bearer: String): Response<VaultKeyBundleDto>

    @PUT("api/v1/vault/key-bundle")
    suspend fun putKeyBundle(
        @Header("Authorization") bearer: String,
        @Body bundle: VaultKeyBundleDto
    ): Response<VaultKeyBundleDto>

    @POST("api/v1/vault/sync")
    suspend fun syncVault(
        @Header("Authorization") bearer: String,
        @Body request: SyncRequestDto
    ): Response<SyncResponseDto>

    @GET("api/v1/devices")
    suspend fun listDevices(@Header("Authorization") bearer: String): Response<DeviceListResponseDto>

    @POST("api/v1/devices/{deviceId}/revoke")
    suspend fun revokeDevice(
        @Header("Authorization") bearer: String,
        @Path("deviceId") deviceId: String
    ): Response<RevokeDeviceResponseDto>

    @retrofit2.http.HTTP(method = "DELETE", path = "api/v1/devices/{deviceId}", hasBody = false)
    suspend fun removeDevice(
        @Header("Authorization") bearer: String,
        @Path("deviceId") deviceId: String
    ): Response<RemoveDeviceResponseDto>

    @POST("api/v1/devices/fcm-token")
    suspend fun registerFcmToken(
        @Header("Authorization") bearer: String,
        @Body request: FcmTokenRequestDto
    ): Response<FcmTokenResponseDto>

    @retrofit2.http.HTTP(method = "DELETE", path = "api/v1/devices/fcm-token", hasBody = false)
    suspend fun revokeFcmToken(
        @Header("Authorization") bearer: String
    ): Response<FcmTokenResponseDto>

    @POST("api/v1/security/emergency-lock")
    suspend fun triggerEmergencyLock(
        @Header("Authorization") bearer: String,
        @Body request: EmergencyLockRequestDto
    ): Response<EmergencyLockResponseDto>

    @GET("api/v1/security/events")
    suspend fun listSecurityEvents(
        @Header("Authorization") bearer: String
    ): Response<SecurityEventListResponseDto>

    @POST("api/v1/security/events")
    suspend fun reportSecurityEvent(
        @Header("Authorization") bearer: String,
        @Body request: SecurityEventRequestDto
    ): Response<SecurityEventCreatedResponseDto>

    @GET("api/v1/security/notifications")
    suspend fun listSecurityNotifications(
        @Header("Authorization") bearer: String,
        @Query("afterCreatedAt") afterCreatedAt: Long?,
        @Query("afterId") afterId: String?
    ): Response<SecurityNotificationListResponseDto>

    @POST("api/v1/security/notifications/{eventId}/read")
    suspend fun markSecurityNotificationRead(
        @Header("Authorization") bearer: String,
        @Path("eventId") eventId: String
    ): Response<SecurityNotificationReadResponseDto>

    @POST("api/v1/pairing/initiate")
    suspend fun initiatePairing(
        @Header("Authorization") bearer: String,
        @Body request: PairingInitiateRequestDto
    ): Response<PairingInitiateResponseDto>

    @POST("api/v1/pairing/complete")
    suspend fun completePairing(
        @Header("Authorization") bearer: String,
        @Body request: PairingCompleteRequestDto
    ): Response<PairingStatusResponseDto>

    @GET("api/v1/pairing/{pairingId}")
    suspend fun fetchPairingStatus(
        @Header("Authorization") bearer: String,
        @Path("pairingId") pairingId: String
    ): Response<PairingStatusResponseDto>

    @POST("api/v1/pairing/{pairingId}/ack")
    suspend fun ackPairing(
        @Header("Authorization") bearer: String,
        @Path("pairingId") pairingId: String
    ): Response<PairingAckResponseDto>

    @GET("api/v1/support/tickets")
    suspend fun listSupportTickets(
        @Header("Authorization") bearer: String
    ): Response<SupportTicketListResponseDto>

    @POST("api/v1/support/tickets")
    suspend fun createSupportTicket(
        @Header("Authorization") bearer: String,
        @Body request: SupportTicketRequestDto
    ): Response<SupportTicketDto>
}
