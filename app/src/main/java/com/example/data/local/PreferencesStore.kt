package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import com.example.BuildConfig
import com.example.crypto.AndroidKeystoreDataProtector
import com.example.crypto.LocalDataProtector
import com.example.crypto.SecureLogger
import com.example.domain.model.AppLanguage
import com.example.domain.model.AppThemeMode
import com.example.domain.model.AutoLockTimeout
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class AppPreferencesState(
    val language: AppLanguage = AppLanguage.ENGLISH,
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val autoLockTimeout: AutoLockTimeout = AutoLockTimeout.MINUTES_1,
    val biometricEnabled: Boolean = false,
    val apiBaseUrl: String = BuildConfig.PASSANDER_API_BASE_URL.ifBlank { "https://passander.example.invalid" },
    val activeUserId: String? = null,
    val activeEmail: String? = null,
    val emailVerified: Boolean = false,
    val totpEnabled: Boolean = false,
    val deviceId: String = "",
    val deviceName: String = "",
    val offlineOnlyMode: Boolean = false,
    val lastSyncTimestamp: Long = 0L,
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val newDeviceLoginAlert: String? = null,
    val remoteLockedReason: String? = null,
    val emergencyLockActive: Boolean = false,
    val notificationOnboardingComplete: Boolean = false,
    val notifyNewDeviceLogins: Boolean = true,
    val notifyVaultUnlocks: Boolean = true,
    val notifyNewItems: Boolean = true,
    val notifyDeletions: Boolean = true,
    val notifyBulkDeleteIncidents: Boolean = true,
    val lastSecurityNotificationTimestamp: Long = 0L,
    val lastSecurityNotificationId: String = "",
    val accountReauthenticationRequired: Boolean = false
)

class PreferencesStore(
    private val context: Context,
    private val tokenProtector: LocalDataProtector = AndroidKeystoreDataProtector("passander_session_tokens_v1")
) {

    private val dataStore: DataStore<Preferences> = storeFor(context)

    private companion object {
        private val stores = ConcurrentHashMap<String, DataStore<Preferences>>()

        fun storeFor(context: Context): DataStore<Preferences> {
            val file = context.applicationContext.preferencesDataStoreFile("passander_prefs")
            val key = file.canonicalPath
            return stores.computeIfAbsent(key) {
                PreferenceDataStoreFactory.create(produceFile = { file })
            }
        }
    }

    private object Keys {
        val LANGUAGE = stringPreferencesKey("language")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val AUTO_LOCK = stringPreferencesKey("auto_lock")
        val BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
        val API_BASE_URL = stringPreferencesKey("api_base_url")
        val ACTIVE_USER_ID = stringPreferencesKey("active_user_id")
        val ACTIVE_EMAIL = stringPreferencesKey("active_email")
        val EMAIL_VERIFIED = booleanPreferencesKey("email_verified")
        val TOTP_ENABLED = booleanPreferencesKey("totp_enabled")
        val DEVICE_ID = stringPreferencesKey("device_id")
        val DEVICE_NAME = stringPreferencesKey("device_name")
        val OFFLINE_ONLY_MODE = booleanPreferencesKey("offline_only_mode")
        val LAST_SYNC_TS = longPreferencesKey("last_sync_ts")

        // Encrypted token storage keys
        val ENCRYPTED_ACCESS_TOKEN = stringPreferencesKey("enc_access_token")
        val ENCRYPTED_REFRESH_TOKEN = stringPreferencesKey("enc_refresh_token")
        val ENCRYPTED_FCM_TOKEN = stringPreferencesKey("enc_fcm_token")
        val FCM_TOKEN_REGISTERED = booleanPreferencesKey("fcm_token_registered")

        // Legacy plaintext keys scrubbed on write/cleanup and never read
        val LEGACY_ACCESS_TOKEN = stringPreferencesKey("access_token")
        val LEGACY_REFRESH_TOKEN = stringPreferencesKey("refresh_token")

        val NEW_DEVICE_ALERT = stringPreferencesKey("new_device_alert")
        val REMOTE_LOCKED_REASON = stringPreferencesKey("remote_locked_reason")
        val EMERGENCY_LOCK_ACTIVE = booleanPreferencesKey("emergency_lock_active")
        val NOTIFICATION_ONBOARDING_COMPLETE = booleanPreferencesKey("notification_onboarding_complete")
        val NOTIFY_NEW_DEVICE_LOGINS = booleanPreferencesKey("notify_new_device_logins")
        val NOTIFY_VAULT_UNLOCKS = booleanPreferencesKey("notify_vault_unlocks")
        val NOTIFY_NEW_ITEMS = booleanPreferencesKey("notify_new_items")
        val NOTIFY_DELETIONS = booleanPreferencesKey("notify_deletions")
        val NOTIFY_BULK_DELETE_INCIDENTS = booleanPreferencesKey("notify_bulk_delete_incidents")
        val LAST_SECURITY_NOTIFICATION_TS = longPreferencesKey("last_security_notification_ts")
        val LAST_SECURITY_NOTIFICATION_ID = stringPreferencesKey("last_security_notification_id")
        val ACCOUNT_REAUTH_REQUIRED = booleanPreferencesKey("account_reauthentication_required")
    }

    val preferences: Flow<AppPreferencesState> = dataStore.data.map { prefs ->
        val defaultUrl = BuildConfig.PASSANDER_API_BASE_URL.ifBlank { "https://passander.example.invalid" }
        val userId = prefs[Keys.ACTIVE_USER_ID]
        val deviceId = prefs[Keys.DEVICE_ID] ?: ""
        val emergencyLockActive = prefs[Keys.EMERGENCY_LOCK_ACTIVE] ?: false

        val decryptedAccess = if (emergencyLockActive) {
            null
        } else {
            decryptTokenOrNull(
                encoded = prefs[Keys.ENCRYPTED_ACCESS_TOKEN],
                aad = tokenAad("access", userId, deviceId)
            )
        }
        val decryptedRefresh = if (emergencyLockActive) {
            null
        } else {
            decryptTokenOrNull(
                encoded = prefs[Keys.ENCRYPTED_REFRESH_TOKEN],
                aad = tokenAad("refresh", userId, deviceId)
            )
        }

        AppPreferencesState(
            language = prefs[Keys.LANGUAGE]?.let { code ->
                AppLanguage.entries.firstOrNull { it.code == code }
            } ?: AppLanguage.ENGLISH,
            themeMode = prefs[Keys.THEME_MODE]?.let { name ->
                runCatching { AppThemeMode.valueOf(name) }.getOrNull()
            } ?: AppThemeMode.DARK,
            autoLockTimeout = prefs[Keys.AUTO_LOCK]?.let { name ->
                runCatching { AutoLockTimeout.valueOf(name) }.getOrNull()
            } ?: AutoLockTimeout.MINUTES_1,
            biometricEnabled = if (emergencyLockActive) false else (prefs[Keys.BIOMETRIC_ENABLED] ?: false),
            apiBaseUrl = normalizeApiBaseUrl(prefs[Keys.API_BASE_URL], defaultUrl),
            activeUserId = userId,
            activeEmail = prefs[Keys.ACTIVE_EMAIL],
            emailVerified = prefs[Keys.EMAIL_VERIFIED] ?: false,
            totpEnabled = prefs[Keys.TOTP_ENABLED] ?: false,
            deviceId = deviceId,
            deviceName = prefs[Keys.DEVICE_NAME] ?: android.os.Build.MODEL,
            offlineOnlyMode = prefs[Keys.OFFLINE_ONLY_MODE] ?: false,
            lastSyncTimestamp = prefs[Keys.LAST_SYNC_TS] ?: 0L,
            accessToken = decryptedAccess,
            refreshToken = decryptedRefresh,
            newDeviceLoginAlert = prefs[Keys.NEW_DEVICE_ALERT],
            remoteLockedReason = prefs[Keys.REMOTE_LOCKED_REASON],
            emergencyLockActive = emergencyLockActive,
            notificationOnboardingComplete = prefs[Keys.NOTIFICATION_ONBOARDING_COMPLETE] ?: false,
            notifyNewDeviceLogins = prefs[Keys.NOTIFY_NEW_DEVICE_LOGINS] ?: true,
            notifyVaultUnlocks = prefs[Keys.NOTIFY_VAULT_UNLOCKS] ?: true,
            notifyNewItems = prefs[Keys.NOTIFY_NEW_ITEMS] ?: true,
            notifyDeletions = prefs[Keys.NOTIFY_DELETIONS] ?: true,
            notifyBulkDeleteIncidents = prefs[Keys.NOTIFY_BULK_DELETE_INCIDENTS] ?: true,
            lastSecurityNotificationTimestamp = prefs[Keys.LAST_SECURITY_NOTIFICATION_TS] ?: 0L,
            lastSecurityNotificationId = prefs[Keys.LAST_SECURITY_NOTIFICATION_ID] ?: "",
            accountReauthenticationRequired = prefs[Keys.ACCOUNT_REAUTH_REQUIRED] ?: false
        )
    }

    private fun tokenAad(kind: String, userId: String?, deviceId: String): String =
        "passander:v1:$kind:${userId.orEmpty()}:$deviceId"

    private fun fcmTokenAad(deviceId: String): String = "passander:v1:fcm:$deviceId"

    private fun writeProtectedTokens(
        prefs: MutablePreferences,
        accessToken: String?,
        refreshToken: String?,
        userId: String?,
        deviceId: String
    ) {
        // Always scrub any legacy plaintext keys
        prefs.remove(Keys.LEGACY_ACCESS_TOKEN)
        prefs.remove(Keys.LEGACY_REFRESH_TOKEN)

        if (!accessToken.isNullOrEmpty()) {
            val bytes = accessToken.toByteArray(StandardCharsets.UTF_8)
            try {
                prefs[Keys.ENCRYPTED_ACCESS_TOKEN] =
                    tokenProtector.protect(bytes, tokenAad("access", userId, deviceId))
            } finally {
                bytes.fill(0)
            }
        } else {
            prefs.remove(Keys.ENCRYPTED_ACCESS_TOKEN)
        }

        if (!refreshToken.isNullOrEmpty()) {
            val bytes = refreshToken.toByteArray(StandardCharsets.UTF_8)
            try {
                prefs[Keys.ENCRYPTED_REFRESH_TOKEN] =
                    tokenProtector.protect(bytes, tokenAad("refresh", userId, deviceId))
            } finally {
                bytes.fill(0)
            }
        } else {
            prefs.remove(Keys.ENCRYPTED_REFRESH_TOKEN)
        }
    }

    private fun decryptTokenOrNull(encoded: String?, aad: String): String? {
        if (encoded.isNullOrBlank()) return null
        return try {
            val bytes = tokenProtector.unprotect(encoded, aad)
            try {
                String(bytes, StandardCharsets.UTF_8)
            } finally {
                bytes.fill(0)
            }
        } catch (e: Exception) {
            SecureLogger.w("PreferencesStore", "Failed to decrypt session token (${e.javaClass.simpleName}); clearing token")
            null
        }
    }

    suspend fun scrubLegacyPlaintextTokens() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.LEGACY_ACCESS_TOKEN)
            prefs.remove(Keys.LEGACY_REFRESH_TOKEN)
        }
    }

    suspend fun ensureDeviceId(): String {
        var assigned = ""
        dataStore.edit { prefs ->
            val current = prefs[Keys.DEVICE_ID]
            if (current.isNullOrBlank()) {
                val generated = "dev_${UUID.randomUUID()}"
                prefs[Keys.DEVICE_ID] = generated
                prefs[Keys.DEVICE_NAME] = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim()
                assigned = generated
            } else {
                assigned = current
            }
        }
        return assigned
    }

    suspend fun setLanguage(language: AppLanguage) {
        dataStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun setThemeMode(themeMode: AppThemeMode) {
        dataStore.edit { it[Keys.THEME_MODE] = themeMode.name }
    }

    suspend fun setAutoLockTimeout(timeout: AutoLockTimeout) {
        dataStore.edit { it[Keys.AUTO_LOCK] = timeout.name }
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            val emergencyActive = prefs[Keys.EMERGENCY_LOCK_ACTIVE] ?: false
            prefs[Keys.BIOMETRIC_ENABLED] = if (emergencyActive) false else enabled
        }
    }

    suspend fun setNotificationOnboardingComplete() {
        dataStore.edit { it[Keys.NOTIFICATION_ONBOARDING_COMPLETE] = true }
    }

    suspend fun setNotificationCategory(eventType: String, enabled: Boolean) {
        dataStore.edit { prefs ->
            when (eventType) {
                "NEW_DEVICE_LOGIN" -> prefs[Keys.NOTIFY_NEW_DEVICE_LOGINS] = enabled
                "VAULT_UNLOCKED" -> prefs[Keys.NOTIFY_VAULT_UNLOCKS] = enabled
                "VAULT_ITEM_CREATED" -> prefs[Keys.NOTIFY_NEW_ITEMS] = enabled
                "VAULT_ITEM_DELETED" -> prefs[Keys.NOTIFY_DELETIONS] = enabled
                "BULK_DELETE_DETECTED" -> prefs[Keys.NOTIFY_BULK_DELETE_INCIDENTS] = enabled
            }
        }
    }

    suspend fun setLastSecurityNotificationTimestamp(timestamp: Long) {
        dataStore.edit { prefs ->
            val current = prefs[Keys.LAST_SECURITY_NOTIFICATION_TS] ?: 0L
            if (timestamp > current) {
                prefs[Keys.LAST_SECURITY_NOTIFICATION_TS] = timestamp
                prefs[Keys.LAST_SECURITY_NOTIFICATION_ID] = ""
            }
        }
    }

    suspend fun setLastSecurityNotificationCursor(timestamp: Long, id: String) {
        require(id.isNotBlank()) { "Security notification cursor ID must not be blank" }
        dataStore.edit { prefs ->
            val currentTimestamp = prefs[Keys.LAST_SECURITY_NOTIFICATION_TS] ?: 0L
            val currentId = prefs[Keys.LAST_SECURITY_NOTIFICATION_ID].orEmpty()
            if (timestamp > currentTimestamp || (timestamp == currentTimestamp && id > currentId)) {
                prefs[Keys.LAST_SECURITY_NOTIFICATION_TS] = timestamp
                prefs[Keys.LAST_SECURITY_NOTIFICATION_ID] = id
            }
        }
    }

    suspend fun setApiBaseUrl(url: String) {
        val normalized = normalizeApiBaseUrl(url, BuildConfig.PASSANDER_API_BASE_URL)
        dataStore.edit { it[Keys.API_BASE_URL] = normalized }
    }

    private fun normalizeApiBaseUrl(rawUrl: String?, buildDefault: String): String {
        val raw = rawUrl?.trim()?.trimEnd('/')
        val fallback = buildDefault.trim().trimEnd('/')
        if (raw.isNullOrBlank()) return fallback
        if (
            raw.startsWith("https://") &&
            raw.contains("passander-api") &&
            raw.endsWith(".workers.dev") &&
            raw != fallback
        ) return fallback
        return if (raw.startsWith("https://") || raw.startsWith("http://")) {
            raw
        } else {
            "https://$raw".trimEnd('/')
        }
    }

    suspend fun setAccountSession(
        userId: String,
        email: String,
        emailVerified: Boolean,
        totpEnabled: Boolean,
        offlineOnly: Boolean,
        accessToken: String?,
        refreshToken: String?,
        newDeviceAlert: String? = null
    ) {
        dataStore.edit { prefs ->
            val deviceId = prefs[Keys.DEVICE_ID] ?: ""
            if (prefs[Keys.ACTIVE_USER_ID] != userId) {
                prefs[Keys.LAST_SECURITY_NOTIFICATION_TS] = 0L
                prefs[Keys.LAST_SECURITY_NOTIFICATION_ID] = ""
                prefs[Keys.FCM_TOKEN_REGISTERED] = false
            }
            prefs[Keys.ACTIVE_USER_ID] = userId
            prefs[Keys.ACTIVE_EMAIL] = email
            prefs[Keys.EMAIL_VERIFIED] = emailVerified
            prefs[Keys.TOTP_ENABLED] = totpEnabled
            prefs[Keys.OFFLINE_ONLY_MODE] = offlineOnly
            writeProtectedTokens(prefs, accessToken, refreshToken, userId, deviceId)
            if (newDeviceAlert != null) prefs[Keys.NEW_DEVICE_ALERT] = newDeviceAlert
            prefs.remove(Keys.REMOTE_LOCKED_REASON)
            prefs.remove(Keys.ACCOUNT_REAUTH_REQUIRED)
        }
    }

    suspend fun updateTokens(accessToken: String?, refreshToken: String?) {
        dataStore.edit { prefs ->
            val userId = prefs[Keys.ACTIVE_USER_ID]
            val deviceId = prefs[Keys.DEVICE_ID] ?: ""
            writeProtectedTokens(prefs, accessToken, refreshToken, userId, deviceId)
        }
    }

    suspend fun storeFcmToken(token: String) {
        require(token.isNotBlank()) { "FCM token must not be blank" }
        val prefs = dataStore.data.first()
        val deviceId = prefs[Keys.DEVICE_ID].orEmpty()
        require(deviceId.isNotBlank()) { "Device ID is not initialized" }
        if (getStoredFcmToken() == token) return
        val bytes = token.toByteArray(StandardCharsets.UTF_8)
        try {
            val encrypted = tokenProtector.protect(bytes, fcmTokenAad(deviceId))
            dataStore.edit {
                it[Keys.ENCRYPTED_FCM_TOKEN] = encrypted
                it[Keys.FCM_TOKEN_REGISTERED] = false
            }
        } finally {
            bytes.fill(0)
        }
    }

    suspend fun getStoredFcmToken(): String? {
        val prefs = dataStore.data.first()
        val deviceId = prefs[Keys.DEVICE_ID].orEmpty()
        if (deviceId.isBlank()) return null
        return decryptTokenOrNull(
            encoded = prefs[Keys.ENCRYPTED_FCM_TOKEN],
            aad = fcmTokenAad(deviceId)
        )
    }

    suspend fun clearStoredFcmToken() {
        dataStore.edit {
            it.remove(Keys.ENCRYPTED_FCM_TOKEN)
            it[Keys.FCM_TOKEN_REGISTERED] = false
        }
    }

    suspend fun isFcmTokenRegistered(): Boolean =
        dataStore.data.first()[Keys.FCM_TOKEN_REGISTERED] ?: false

    suspend fun setFcmTokenRegistered(registered: Boolean) {
        dataStore.edit { it[Keys.FCM_TOKEN_REGISTERED] = registered }
    }

    suspend fun setEmailVerified(verified: Boolean) {
        dataStore.edit { it[Keys.EMAIL_VERIFIED] = verified }
    }

    suspend fun setTotpEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.TOTP_ENABLED] = enabled }
    }

    suspend fun setLastSyncTimestamp(timestamp: Long) {
        dataStore.edit { it[Keys.LAST_SYNC_TS] = timestamp }
    }

    suspend fun dismissNewDeviceAlert() {
        dataStore.edit { it.remove(Keys.NEW_DEVICE_ALERT) }
    }

    suspend fun markEmergencyOrRemoteLocked(reason: String) {
        dataStore.edit { prefs ->
            prefs[Keys.EMERGENCY_LOCK_ACTIVE] = true
            prefs[Keys.BIOMETRIC_ENABLED] = false
            prefs[Keys.REMOTE_LOCKED_REASON] = reason
            prefs.remove(Keys.ENCRYPTED_ACCESS_TOKEN)
            prefs.remove(Keys.ENCRYPTED_REFRESH_TOKEN)
            prefs.remove(Keys.LEGACY_ACCESS_TOKEN)
            prefs.remove(Keys.LEGACY_REFRESH_TOKEN)
        }
    }

    suspend fun requireAccountReauthentication(reason: String) {
        dataStore.edit { prefs ->
            prefs[Keys.ACCOUNT_REAUTH_REQUIRED] = true
            prefs[Keys.REMOTE_LOCKED_REASON] = reason
            prefs.remove(Keys.ENCRYPTED_ACCESS_TOKEN)
            prefs.remove(Keys.ENCRYPTED_REFRESH_TOKEN)
            prefs.remove(Keys.LEGACY_ACCESS_TOKEN)
            prefs.remove(Keys.LEGACY_REFRESH_TOKEN)
        }
    }

    suspend fun clearEmergencyLockAfterMasterUnlock() {
        dataStore.edit { prefs ->
            prefs[Keys.EMERGENCY_LOCK_ACTIVE] = false
            prefs.remove(Keys.REMOTE_LOCKED_REASON)
        }
    }

    suspend fun clearSessionTokensOnly() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.ENCRYPTED_ACCESS_TOKEN)
            prefs.remove(Keys.ENCRYPTED_REFRESH_TOKEN)
            prefs.remove(Keys.LEGACY_ACCESS_TOKEN)
            prefs.remove(Keys.LEGACY_REFRESH_TOKEN)
        }
    }

    suspend fun clearAllAccountSession() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.ACTIVE_USER_ID)
            prefs.remove(Keys.ACTIVE_EMAIL)
            prefs.remove(Keys.EMAIL_VERIFIED)
            prefs.remove(Keys.TOTP_ENABLED)
            prefs.remove(Keys.OFFLINE_ONLY_MODE)
            prefs.remove(Keys.ENCRYPTED_ACCESS_TOKEN)
            prefs.remove(Keys.ENCRYPTED_REFRESH_TOKEN)
            prefs.remove(Keys.LEGACY_ACCESS_TOKEN)
            prefs.remove(Keys.LEGACY_REFRESH_TOKEN)
            prefs.remove(Keys.LAST_SYNC_TS)
            prefs[Keys.LAST_SECURITY_NOTIFICATION_TS] = 0L
            prefs[Keys.LAST_SECURITY_NOTIFICATION_ID] = ""
            prefs.remove(Keys.NEW_DEVICE_ALERT)
            prefs.remove(Keys.REMOTE_LOCKED_REASON)
            prefs.remove(Keys.EMERGENCY_LOCK_ACTIVE)
            prefs.remove(Keys.ACCOUNT_REAUTH_REQUIRED)
            prefs[Keys.BIOMETRIC_ENABLED] = false
            prefs[Keys.FCM_TOKEN_REGISTERED] = false
        }
    }
}
