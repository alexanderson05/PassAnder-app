package com.example.data.repository

import android.content.Context
import android.os.Build
import androidx.room.withTransaction
import com.example.crypto.AndroidKeystoreDataProtector
import com.example.crypto.BiometricWrappedVek
import com.example.crypto.EncryptedEnvelope
import com.example.crypto.EphemeralX25519KeyPair
import com.example.crypto.KdfParams
import com.example.crypto.KeystoreManager
import com.example.crypto.LocalDataProtector
import com.example.crypto.PassAnderCryptoEngine
import com.example.crypto.QrPairingEncryptedBundle
import com.example.crypto.QrPairingRequest
import com.example.crypto.SecureLogger
import com.example.crypto.WrappedVaultKeyBundle
import com.example.crypto.ZeroKnowledgeException
import com.example.R
import com.example.data.local.AppPreferencesState
import com.example.data.local.DeviceCacheEntity
import com.example.data.local.EncryptedVaultEntryEntity
import com.example.data.local.PassAnderDatabase
import com.example.data.local.PreferencesStore
import com.example.data.local.SecurityEventEntity
import com.example.data.local.SupportTicketEntity
import com.example.data.local.VaultKeyMetadataEntity
import com.example.data.remote.EmergencyLockRequestDto
import com.example.data.remote.FcmTokenRequestDto
import com.example.data.remote.LoginRequestDto
import com.example.data.remote.NetworkClientFactory
import com.example.data.remote.PairingCompleteRequestDto
import com.example.data.remote.PairingInitiateRequestDto
import com.example.data.remote.PassAnderApiService
import com.example.data.remote.RefreshRequestDto
import com.example.data.remote.RegisterRequestDto
import com.example.data.remote.ResendVerificationRequestDto
import com.example.data.remote.SecurityNotificationCursorDto
import com.example.data.remote.SecurityNotificationDto
import com.example.data.remote.SecurityEventRequestDto
import com.example.data.remote.SupportTicketRequestDto
import com.example.data.remote.SyncRecordChangeDto
import com.example.data.remote.SyncRequestDto
import com.example.data.remote.TotpCodeRequestDto
import com.example.data.remote.VaultKeyBundleDto
import com.example.data.remote.VerifyEmailRequestDto
import com.example.domain.audit.LocalSecurityAuditor
import com.example.domain.model.DeviceInfo
import com.example.domain.model.EntryType
import com.example.domain.model.SecurityAuditReport
import com.example.domain.model.SecurityEventInfo
import com.example.domain.model.SupportTicketInfo
import com.example.domain.model.SyncStatus
import com.example.domain.model.VaultEntry
import com.example.domain.model.VaultEntryPayload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets
import java.io.IOException
import java.util.UUID
import javax.crypto.Cipher

sealed class SyncState {
    data object Idle : SyncState()
    data object Syncing : SyncState()
    data class Synced(val timestamp: Long) : SyncState()
    data class Offline(val pendingCount: Int) : SyncState()
    data class Conflict(val count: Int) : SyncState()
    data class Error(val message: String) : SyncState()
}

data class ActiveQrPairingSession(
    val request: QrPairingRequest,
    val qrUri: String,
    val keyPair: EphemeralX25519KeyPair
)

sealed interface AccountSessionRestoreOutcome {
    data object NoAccount : AccountSessionRestoreOutcome
    data object Ready : AccountSessionRestoreOutcome
    data object LoginRequired : AccountSessionRestoreOutcome
    data object RemoteLockRequired : AccountSessionRestoreOutcome
    data class TemporarilyUnavailable(val message: String) : AccountSessionRestoreOutcome
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class VaultRepository(
    context: Context,
    private val db: PassAnderDatabase = PassAnderDatabase.getInstance(context),
    val preferencesStore: PreferencesStore = PreferencesStore(context),
    val keystoreManager: KeystoreManager = KeystoreManager(),
    private val metadataProtector: LocalDataProtector = AndroidKeystoreDataProtector("passander_room_meta_v1"),
    private val apiProvider: (String) -> PassAnderApiService = { url -> NetworkClientFactory.createApiService(url) }
) {
    private val appContext = context.applicationContext
    private val dao = db.vaultDao()
    private val syncMutex = Mutex()
    private val securityNotificationMutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    // Decrypted VEK resides strictly in volatile memory while unlocked.
    @Volatile
    private var inMemoryVek: ByteArray? = null

    private val emptyAuditReport = SecurityAuditReport(0, 100, emptyList(), emptyList(), emptyList())

    private val _isVaultUnlocked = MutableStateFlow(false)
    val isVaultUnlocked: StateFlow<Boolean> = _isVaultUnlocked.asStateFlow()

    private val _syncState = MutableStateFlow<SyncState>(SyncState.Idle)
    val syncState: StateFlow<SyncState> = _syncState.asStateFlow()

    /**
     * Emits redacted entry summaries (`secret = ""`, `notes = ""`, `hasSecret = Boolean`) so list/search
     * Compose states do not retain decrypted secrets in memory. Full entry secrets are decrypted on demand
     * via [decryptEntryById] or [extractEntrySecretChars].
     */
    private val _decryptedEntries = MutableStateFlow<List<VaultEntry>>(emptyList())
    val decryptedEntries: StateFlow<List<VaultEntry>> = _decryptedEntries.asStateFlow()

    private val _auditReport = MutableStateFlow(emptyAuditReport)
    val auditReport: StateFlow<SecurityAuditReport> = _auditReport.asStateFlow()

    val preferencesFlow: Flow<AppPreferencesState> = preferencesStore.preferences

    val devicesFlow: Flow<List<DeviceInfo>> = preferencesFlow.flatMapLatest { prefs ->
        val uid = prefs.activeUserId ?: return@flatMapLatest flowOf(emptyList())
        dao.observeDevices(uid).map { list ->
            list.map {
                DeviceInfo(
                    id = it.id,
                    deviceName = unprotectMeta(it.deviceName, deviceAad(uid, it.id, "name")),
                    deviceModel = unprotectMeta(it.deviceModel, deviceAad(uid, it.id, "model")),
                    osVersion = unprotectMeta(it.osVersion, deviceAad(uid, it.id, "os")),
                    isCurrentDevice = it.isCurrentDevice || it.id == prefs.deviceId,
                    isAuthorized = it.isAuthorized,
                    isRevoked = it.isRevoked,
                    remoteLockRequired = it.remoteLockRequired,
                    lastSyncAt = it.lastSyncAt,
                    createdAt = it.createdAt
                )
            }
        }
    }

    val securityEventsFlow: Flow<List<SecurityEventInfo>> = preferencesFlow.flatMapLatest { prefs ->
        val uid = prefs.activeUserId ?: return@flatMapLatest flowOf(emptyList())
        dao.observeSecurityEvents(uid).map { list ->
            list.map { event ->
                SecurityEventInfo(
                    id = event.id,
                    eventType = event.eventType,
                    deviceId = event.deviceId,
                    description = unprotectMeta(event.description, eventAad(uid, event.id)),
                    createdAt = event.createdAt,
                    deviceName = event.deviceName.takeIf { name -> name.isNotBlank() }?.let { encryptedName ->
                        unprotectMeta(encryptedName, eventNameAad(uid, event.id))
                    }.orEmpty(),
                    isRead = event.isRead,
                    highPriority = event.highPriority
                )
            }
        }
    }

    val supportTicketsFlow: Flow<List<SupportTicketInfo>> = preferencesFlow.flatMapLatest { prefs ->
        val uid = prefs.activeUserId ?: return@flatMapLatest flowOf(emptyList())
        dao.observeSupportTickets(uid).map { list ->
            list.map {
                SupportTicketInfo(
                    id = it.id,
                    accountEmail = unprotectMeta(it.accountEmail, ticketAad(uid, it.id, "email")),
                    deviceId = it.deviceId,
                    subject = unprotectMeta(it.subject, ticketAad(uid, it.id, "subject")),
                    category = it.category,
                    description = unprotectMeta(it.description, ticketAad(uid, it.id, "desc")),
                    status = it.status,
                    createdAt = it.createdAt
                )
            }
        }
    }

    val hasVaultInitializedFlow: Flow<Boolean> = preferencesFlow.flatMapLatest { prefs ->
        val uid = prefs.activeUserId ?: return@flatMapLatest flowOf(false)
        dao.observeVaultKeyMetadata(uid).map { it != null }
    }

    suspend fun getCurrentPreferences(): AppPreferencesState = preferencesStore.preferences.first()

    suspend fun registerFcmToken(token: String) = withContext(Dispatchers.IO) {
        require(token.isNotBlank() && token.length <= 4096) { "Invalid FCM registration token" }
        preferencesStore.ensureDeviceId()
        preferencesStore.storeFcmToken(token)
        val prefs = getCurrentPreferences()
        if (prefs.activeUserId == null || prefs.offlineOnlyMode || prefs.accessToken == null) return@withContext
        if (preferencesStore.isFcmTokenRegistered()) return@withContext
        val response = withValidBearer(prefs) { bearer ->
            apiProvider(prefs.apiBaseUrl).registerFcmToken(bearer, FcmTokenRequestDto(token))
        }
        if (response.code() == 401 || response.code() == 423) {
            throw handleAuthenticationFailure(
                prefs.activeUserId,
                response.code(),
                response.errorBody()?.string()
            )
        }
        if (!response.isSuccessful) {
            throw IOException("FCM device registration failed (${response.code()})")
        }
        preferencesStore.setFcmTokenRegistered(true)
    }

    suspend fun registerStoredFcmToken() {
        val token = preferencesStore.getStoredFcmToken() ?: return
        registerFcmToken(token)
    }

    private suspend fun revokeFcmTokenIfRegistered(prefs: AppPreferencesState) {
        if (prefs.activeUserId == null || prefs.offlineOnlyMode || prefs.accessToken == null ||
            !preferencesStore.isFcmTokenRegistered()
        ) return
        val response = withValidBearer(prefs) { bearer ->
            apiProvider(prefs.apiBaseUrl).revokeFcmToken(bearer)
        }
        if (response.code() == 401 || response.code() == 423) {
            throw handleAuthenticationFailure(
                prefs.activeUserId,
                response.code(),
                response.errorBody()?.string()
            )
        }
        if (!response.isSuccessful) {
            throw IOException("FCM device revocation failed (${response.code()})")
        }
    }

    suspend fun restoreAccountSession(): AccountSessionRestoreOutcome = withContext(Dispatchers.IO) {
        val prefs = getCurrentPreferences()
        val userId = prefs.activeUserId ?: return@withContext AccountSessionRestoreOutcome.NoAccount
        if (prefs.accountReauthenticationRequired) {
            lockVault()
            return@withContext AccountSessionRestoreOutcome.LoginRequired
        }
        if (prefs.offlineOnlyMode || prefs.emergencyLockActive) {
            return@withContext AccountSessionRestoreOutcome.Ready
        }

        val api = apiProvider(prefs.apiBaseUrl)
        try {
            val accessToken = prefs.accessToken
            if (!accessToken.isNullOrBlank()) {
                val validation = api.listDevices("Bearer $accessToken")
                when {
                    validation.isSuccessful -> return@withContext AccountSessionRestoreOutcome.Ready
                    validation.code() == 423 -> {
                        enforceEmergencyOrRemoteLockState(userId, "Remote lock is active")
                        return@withContext AccountSessionRestoreOutcome.RemoteLockRequired
                    }
                    validation.code() != 401 -> {
                        return@withContext AccountSessionRestoreOutcome.TemporarilyUnavailable(
                            "Session validation failed (${validation.code()})"
                        )
                    }
                }
            }

            val refreshToken = prefs.refreshToken
            if (refreshToken.isNullOrBlank() || prefs.deviceId.isBlank()) {
                lockVault()
                preferencesStore.clearAllAccountSession()
                return@withContext AccountSessionRestoreOutcome.LoginRequired
            }

            val refresh = api.refresh(RefreshRequestDto(refreshToken, prefs.deviceId))
            when {
                refresh.code() == 401 -> {
                    lockVault()
                    preferencesStore.clearAllAccountSession()
                    AccountSessionRestoreOutcome.LoginRequired
                }
                refresh.code() == 423 -> {
                    enforceEmergencyOrRemoteLockState(userId, "Remote lock is active")
                    AccountSessionRestoreOutcome.RemoteLockRequired
                }
                !refresh.isSuccessful || refresh.body() == null ->
                    AccountSessionRestoreOutcome.TemporarilyUnavailable(
                        "Session refresh failed (${refresh.code()})"
                    )
                refresh.body()!!.userId != userId -> {
                    lockVault()
                    preferencesStore.clearAllAccountSession()
                    AccountSessionRestoreOutcome.LoginRequired
                }
                else -> {
                    val session = refresh.body()!!
                    preferencesStore.updateTokens(session.accessToken, session.refreshToken)
                    AccountSessionRestoreOutcome.Ready
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            AccountSessionRestoreOutcome.TemporarilyUnavailable(
                "Could not validate the account session while offline"
            )
        }
    }

    suspend fun registerCloudAccount(
        email: String,
        accountPassword: CharArray,
        deviceName: String,
        turnstileToken: String? = null
    ): Result<String?> = withContext(Dispatchers.IO) {
        try {
            runCatching {
                val prefs = getCurrentPreferences()
                val deviceId = preferencesStore.ensureDeviceId()
                val verifier = PassAnderCryptoEngine.deriveAccountAuthVerifier(email, accountPassword)
                val api = apiProvider(prefs.apiBaseUrl)
                val response = api.register(
                    RegisterRequestDto(
                        email = email.trim().lowercase(),
                        accountAuthVerifier = verifier,
                        deviceId = deviceId,
                        deviceName = deviceName.ifBlank { prefs.deviceName },
                        deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
                        osVersion = "Android ${Build.VERSION.RELEASE}",
                        turnstileToken = turnstileToken?.takeIf { it.isNotBlank() }
                    )
                )
                if (!response.isSuccessful) {
                    throw IllegalStateException("Registration failed (${response.code()})")
                }
                val body = response.body() ?: throw IllegalStateException("Empty server response")
                preferencesStore.setAccountSession(
                    userId = body.userId,
                    email = body.email,
                    emailVerified = body.emailVerified,
                    totpEnabled = false,
                    offlineOnly = false,
                    accessToken = null,
                    refreshToken = null
                )
                body.devVerificationCode
            }
        } finally {
            PassAnderCryptoEngine.wipeChars(accountPassword)
        }
    }

    suspend fun verifyEmail(email: String, token: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val prefs = getCurrentPreferences()
            val api = apiProvider(prefs.apiBaseUrl)
            val res = api.verifyEmail(VerifyEmailRequestDto(email.trim().lowercase(), token.trim()))
            if (!res.isSuccessful) {
                throw IllegalStateException("Verification failed (${res.code()})")
            }
            preferencesStore.setEmailVerified(true)
        }
    }

    suspend fun resendVerification(email: String): Result<String?> = withContext(Dispatchers.IO) {
        runCatching {
            val prefs = getCurrentPreferences()
            val api = apiProvider(prefs.apiBaseUrl)
            val res = api.resendVerification(ResendVerificationRequestDto(email.trim().lowercase()))
            if (!res.isSuccessful) {
                throw IllegalStateException("Resend failed (${res.code()})")
            }
            res.body()?.devVerificationCode
        }
    }

    suspend fun loginCloudAccount(
        email: String,
        accountPassword: CharArray,
        totpCode: String?,
        turnstileToken: String? = null
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        try {
            runCatching {
                val prefs = getCurrentPreferences()
                val deviceId = preferencesStore.ensureDeviceId()
                val verifier = PassAnderCryptoEngine.deriveAccountAuthVerifier(email, accountPassword)
                val api = apiProvider(prefs.apiBaseUrl)
                val res = api.login(
                    LoginRequestDto(
                        email = email.trim().lowercase(),
                        accountAuthVerifier = verifier,
                        deviceId = deviceId,
                        deviceName = prefs.deviceName.ifBlank { Build.MODEL },
                        deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
                        osVersion = "Android ${Build.VERSION.RELEASE}",
                        totpCode = totpCode?.takeIf { it.isNotBlank() },
                        turnstileToken = turnstileToken?.takeIf { it.isNotBlank() }
                    )
                )
                if (!res.isSuccessful) {
                    val errorBody = res.errorBody()?.string()
                    val msg = when (res.code()) {
                        401 -> "Invalid credentials or 2FA code required"
                        403 -> "Email verification required or device revoked"
                        429 -> "Too many attempts. Try again later."
                        423 -> securityCooldownMessage(errorBody)
                            ?: "Account temporarily locked. Try again later."
                        else -> "Login failed (${res.code()})"
                    }
                    throw IllegalStateException(msg)
                }
                val session = res.body() ?: throw IllegalStateException("Missing session response")
                preferencesStore.setAccountSession(
                    userId = session.userId,
                    email = session.email,
                    emailVerified = session.emailVerified,
                    totpEnabled = session.totpEnabled,
                    offlineOnly = false,
                    accessToken = session.accessToken,
                    refreshToken = session.refreshToken,
                    newDeviceAlert = session.newDeviceAlertMessage
                )

                var hasRemoteBundle = false
                val bundleRes = api.getKeyBundle("Bearer ${session.accessToken}")
                if (bundleRes.isSuccessful && bundleRes.body() != null) {
                    val dto = bundleRes.body()!!
                    val existingMeta = dao.getVaultKeyMetadata(session.userId)
                    dao.upsertVaultKeyMetadata(
                        VaultKeyMetadataEntity(
                            userId = session.userId,
                            vaultId = dto.vaultId,
                            wrappedKeyBundleJson = dto.wrappedKeyBundleJson,
                            biometricCiphertextBase64 = existingMeta?.biometricCiphertextBase64,
                            biometricIvBase64 = existingMeta?.biometricIvBase64,
                            biometricAad = existingMeta?.biometricAad,
                            isOfflineOnly = false,
                            updatedAt = dto.updatedAt,
                            pendingCloudUpload = false,
                            cloudKeyVersion = dto.keyVersion
                        )
                    )
                    hasRemoteBundle = true
                }
                val localMeta = dao.getVaultKeyMetadata(session.userId)
                hasRemoteBundle || localMeta != null
            }
        } finally {
            PassAnderCryptoEngine.wipeChars(accountPassword)
        }
    }

    suspend fun setupOfflineOnlyVault(emailLabel: String): String = withContext(Dispatchers.IO) {
        val deviceId = preferencesStore.ensureDeviceId()
        val userId = "local_${UUID.randomUUID()}"
        val now = System.currentTimeMillis()
        preferencesStore.setAccountSession(
            userId = userId,
            email = emailLabel.ifBlank { "local-vault@device" },
            emailVerified = true,
            totpEnabled = false,
            offlineOnly = true,
            accessToken = null,
            refreshToken = null
        )
        dao.upsertDevices(
            listOf(
                DeviceCacheEntity(
                    id = deviceId,
                    userId = userId,
                    deviceName = protectMeta(Build.MODEL, deviceAad(userId, deviceId, "name")),
                    deviceModel = protectMeta("${Build.MANUFACTURER} ${Build.MODEL}", deviceAad(userId, deviceId, "model")),
                    osVersion = protectMeta("Android ${Build.VERSION.RELEASE}", deviceAad(userId, deviceId, "os")),
                    isCurrentDevice = true,
                    isAuthorized = true,
                    isRevoked = false,
                    remoteLockRequired = false,
                    lastSyncAt = now,
                    createdAt = now
                )
            )
        )
        recordLocalEvent(userId, "OFFLINE_VAULT_CREATED", "Offline zero-knowledge vault initialized on device")
        userId
    }

    suspend fun initializeMasterPassword(
        masterPassword: CharArray,
        kdfParams: KdfParams = KdfParams()
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            runCatching {
                val prefs = getCurrentPreferences()
                val userId = prefs.activeUserId ?: throw IllegalStateException("No active account")
                val vaultId = "vault_${UUID.randomUUID()}"
                val vek = PassAnderCryptoEngine.generateVaultEncryptionKey()
                val wrappedBundle = PassAnderCryptoEngine.wrapVekWithMasterPassword(
                    vek = vek,
                    masterPassword = masterPassword,
                    vaultId = vaultId,
                    kdfParams = kdfParams
                )
                val bundleJson = json.encodeToString(wrappedBundle)
                val now = System.currentTimeMillis()

                var pendingUpload = !prefs.offlineOnlyMode
                if (!prefs.offlineOnlyMode && prefs.accessToken != null) {
                    val putRes = runCatching {
                        withValidBearer(prefs) { bearer ->
                            apiProvider(prefs.apiBaseUrl).putKeyBundle(
                                bearer,
                                VaultKeyBundleDto(
                                    vaultId = vaultId,
                                    wrappedKeyBundleJson = bundleJson,
                                    keyVersion = wrappedBundle.keyVersion,
                                    updatedAt = now
                                )
                            )
                        }
                    }.getOrNull()
                    if (putRes?.isSuccessful == true) {
                        pendingUpload = false
                    }
                }

                dao.upsertVaultKeyMetadata(
                    VaultKeyMetadataEntity(
                        userId = userId,
                        vaultId = vaultId,
                        wrappedKeyBundleJson = bundleJson,
                        isOfflineOnly = prefs.offlineOnlyMode,
                        updatedAt = now,
                        pendingCloudUpload = pendingUpload,
                        cloudKeyVersion = if (!pendingUpload) wrappedBundle.keyVersion else 0
                    )
                )

                preferencesStore.clearEmergencyLockAfterMasterUnlock()
                setUnlockedVek(vek)
                refreshDecryptedEntriesFromRoom(userId, vek)
                recordLocalEvent(userId, "VAULT_INITIALIZED", "Zero-knowledge vault key created")
                Unit
            }
        } finally {
            PassAnderCryptoEngine.wipeChars(masterPassword)
        }
    }

    suspend fun unlockWithMasterPassword(masterPassword: CharArray): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                runCatching {
                    val prefs = getCurrentPreferences()
                    val userId = prefs.activeUserId ?: throw IllegalStateException("No active account")
                    val meta = dao.getVaultKeyMetadata(userId)
                        ?: throw IllegalStateException("Vault key bundle not found")
                    val bundle = json.decodeFromString<WrappedVaultKeyBundle>(meta.wrappedKeyBundleJson)
                    val vek = PassAnderCryptoEngine.unwrapVekWithMasterPassword(bundle, masterPassword)

                    // Only fresh Master Password authentication clears emergency lock state
                    if (prefs.emergencyLockActive) {
                        preferencesStore.clearEmergencyLockAfterMasterUnlock()
                    }
                    setUnlockedVek(vek)
                    refreshDecryptedEntriesFromRoom(userId, vek)
                    recordLocalEvent(
                        userId,
                        "VAULT_UNLOCKED",
                        "Vault unlocked with Master Password",
                        serverReported = false
                    )
                    val refreshedPrefs = getCurrentPreferences()
                    if (!refreshedPrefs.offlineOnlyMode && refreshedPrefs.accessToken != null) {
                        syncWithBackend()
                    }
                    Unit
                }
            } finally {
                PassAnderCryptoEngine.wipeChars(masterPassword)
            }
        }

    suspend fun canUseBiometricUnlock(): Boolean = withContext(Dispatchers.IO) {
        val prefs = getCurrentPreferences()
        if (prefs.emergencyLockActive) return@withContext false
        val uid = prefs.activeUserId ?: return@withContext false
        if (!prefs.biometricEnabled) return@withContext false
        val meta = dao.getVaultKeyMetadata(uid) ?: return@withContext false
        !meta.biometricCiphertextBase64.isNullOrBlank() &&
            !meta.biometricIvBase64.isNullOrBlank() &&
            meta.biometricAad == KeystoreManager.expectedBiometricAad(uid) &&
            keystoreManager.hasBiometricKey(uid)
    }

    suspend fun createBiometricDecryptCipher(): Cipher = withContext(Dispatchers.IO) {
        val prefs = getCurrentPreferences()
        if (prefs.emergencyLockActive) {
            throw ZeroKnowledgeException("Emergency lock active; Master Password required")
        }
        val uid = prefs.activeUserId ?: throw ZeroKnowledgeException("No active account")
        val meta = dao.getVaultKeyMetadata(uid)
            ?: throw ZeroKnowledgeException("Vault metadata missing")
        val iv = meta.biometricIvBase64
            ?: throw ZeroKnowledgeException("Biometric enrollment missing")
        try {
            keystoreManager.createDecryptCipher(uid, iv)
        } catch (e: ZeroKnowledgeException) {
            dao.clearBiometricBlob(uid)
            preferencesStore.setBiometricEnabled(false)
            throw e
        }
    }

    suspend fun createBiometricEncryptCipher(): Cipher = withContext(Dispatchers.IO) {
        val prefs = getCurrentPreferences()
        if (prefs.emergencyLockActive) {
            throw ZeroKnowledgeException("Unlock with Master Password before enrolling biometrics")
        }
        val uid = prefs.activeUserId ?: throw ZeroKnowledgeException("No active account")
        keystoreManager.createEncryptCipher(uid)
    }

    suspend fun completeBiometricEnrollment(authenticatedCipher: Cipher): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val prefs = getCurrentPreferences()
                if (prefs.emergencyLockActive) {
                    throw ZeroKnowledgeException("Emergency lock active; Master Password required")
                }
                val uid = prefs.activeUserId ?: throw IllegalStateException("No active account")
                val vek = inMemoryVek ?: throw ZeroKnowledgeException("Unlock vault first")
                val meta = dao.getVaultKeyMetadata(uid)
                    ?: throw IllegalStateException("Vault key metadata missing")
                val wrapped = keystoreManager.wrapVekWithAuthenticatedCipher(uid, vek, authenticatedCipher)
                dao.upsertVaultKeyMetadata(
                    meta.copy(
                        biometricCiphertextBase64 = wrapped.ciphertextBase64,
                        biometricIvBase64 = wrapped.ivBase64,
                        biometricAad = wrapped.aad,
                        updatedAt = System.currentTimeMillis()
                    )
                )
                preferencesStore.setBiometricEnabled(true)
                recordLocalEvent(uid, "BIOMETRIC_ENABLED", "Hardware Keystore biometric unlock enrolled")
                Unit
            }
        }

    suspend fun disableBiometricUnlock() = withContext(Dispatchers.IO) {
        val prefs = getCurrentPreferences()
        val uid = prefs.activeUserId
        if (uid != null) {
            keystoreManager.deleteBiometricKey(uid)
            dao.clearBiometricBlob(uid)
        }
        preferencesStore.setBiometricEnabled(false)
    }

    suspend fun unlockWithBiometricCipher(authenticatedCipher: Cipher): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val prefs = getCurrentPreferences()
                if (prefs.emergencyLockActive) {
                    throw ZeroKnowledgeException("Biometric unlock blocked after emergency lock; Master Password required")
                }
                val uid = prefs.activeUserId ?: throw IllegalStateException("No active account")
                if (!prefs.biometricEnabled) {
                    throw ZeroKnowledgeException("Biometric unlock is disabled")
                }
                val meta = dao.getVaultKeyMetadata(uid)
                    ?: throw IllegalStateException("Vault metadata missing")
                val wrapped = BiometricWrappedVek(
                    ciphertextBase64 = meta.biometricCiphertextBase64
                        ?: throw ZeroKnowledgeException("Biometric blob missing"),
                    ivBase64 = meta.biometricIvBase64
                        ?: throw ZeroKnowledgeException("Biometric IV missing"),
                    aad = meta.biometricAad
                        ?: throw ZeroKnowledgeException("Biometric AAD missing")
                )
                val vek = keystoreManager.unwrapVekWithAuthenticatedCipher(uid, wrapped, authenticatedCipher)
                setUnlockedVek(vek)
                refreshDecryptedEntriesFromRoom(uid, vek)
                recordLocalEvent(
                    uid,
                    "VAULT_UNLOCKED",
                    "Vault unlocked with biometrics",
                    serverReported = false
                )
                if (!prefs.offlineOnlyMode && prefs.accessToken != null) {
                    syncWithBackend()
                }
                Unit
            }
        }

    suspend fun changeMasterPassword(
        oldPassword: CharArray,
        newPassword: CharArray
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            runCatching {
                val prefs = getCurrentPreferences()
                val uid = prefs.activeUserId ?: throw IllegalStateException("No active account")
                val meta = dao.getVaultKeyMetadata(uid)
                    ?: throw IllegalStateException("Vault metadata missing")
                val oldBundle = json.decodeFromString<WrappedVaultKeyBundle>(meta.wrappedKeyBundleJson)
                val newBundle = PassAnderCryptoEngine.rewrapVekWithNewMasterPassword(
                    existingBundle = oldBundle,
                    oldMasterPassword = oldPassword,
                    newMasterPassword = newPassword
                )
                val newBundleJson = json.encodeToString(newBundle)
                val now = System.currentTimeMillis()

                // Persist locally with pendingCloudUpload so interrupted/offline rotation converges on sync
                val needsCloudPush = !prefs.offlineOnlyMode
                var cloudSynced = !needsCloudPush
                var lastCloudVersion = meta.cloudKeyVersion

                dao.upsertVaultKeyMetadata(
                    meta.copy(
                        wrappedKeyBundleJson = newBundleJson,
                        updatedAt = now,
                        pendingCloudUpload = needsCloudPush,
                        cloudKeyVersion = lastCloudVersion
                    )
                )

                if (needsCloudPush && prefs.accessToken != null) {
                    val putRes = runCatching {
                        withValidBearer(prefs) { bearer ->
                            apiProvider(prefs.apiBaseUrl).putKeyBundle(
                                bearer,
                                VaultKeyBundleDto(
                                    vaultId = meta.vaultId,
                                    wrappedKeyBundleJson = newBundleJson,
                                    keyVersion = newBundle.keyVersion,
                                    updatedAt = now
                                )
                            )
                        }
                    }.getOrNull()

                    if (putRes != null) {
                        if (putRes.isSuccessful) {
                            cloudSynced = true
                            lastCloudVersion = newBundle.keyVersion
                        } else if (putRes.code() == 423 || putRes.code() == 401) {
                            enforceEmergencyOrRemoteLockState(uid, "Session revoked during Master Password update")
                            throw SecurityException("Device locked or revoked by server")
                        } else if (putRes.code() == 409) {
                            throw IllegalStateException("Cloud key version conflict; sync before rotating again")
                        }
                    }
                }

                if (cloudSynced && needsCloudPush) {
                    dao.upsertVaultKeyMetadata(
                        dao.getVaultKeyMetadata(uid)!!.copy(
                            pendingCloudUpload = false,
                            cloudKeyVersion = lastCloudVersion
                        )
                    )
                }

                recordLocalEvent(
                    uid,
                    "MASTER_PASSWORD_ROTATED",
                    if (cloudSynced) "VEK re-wrapped and synced under new Master Password"
                    else "VEK re-wrapped locally; cloud sync queued"
                )
                Unit
            }
        } finally {
            PassAnderCryptoEngine.wipeChars(oldPassword)
            PassAnderCryptoEngine.wipeChars(newPassword)
        }
    }

    fun lockVault() {
        inMemoryVek?.fill(0)
        inMemoryVek = null
        _isVaultUnlocked.value = false
        _decryptedEntries.value = emptyList()
        _auditReport.value = emptyAuditReport
    }

    suspend fun decryptEntryById(entryId: String): Result<VaultEntry> = withContext(Dispatchers.IO) {
        val result = runCatching {
            val prefs = getCurrentPreferences()
            val uid = prefs.activeUserId ?: throw IllegalStateException("No active account")
            val vek = inMemoryVek ?: throw ZeroKnowledgeException("Vault is locked")
            val entity = dao.getEntryById(uid, entryId)
                ?: throw NoSuchElementException("Entry not found")
            if (entity.deleted) {
                throw NoSuchElementException("Entry deleted")
            }
            val env = json.decodeFromString<EncryptedEnvelope>(entity.encryptedEnvelopeJson)
            val pt = PassAnderCryptoEngine.decryptPayload(vek, env, entity.id, entity.version)
            val payload = try {
                json.decodeFromString<VaultEntryPayload>(String(pt, StandardCharsets.UTF_8))
            } finally {
                pt.fill(0)
            }
            val conflictEnv = entity.conflictRemoteEnvelopeJson?.let {
                runCatching { json.decodeFromString<EncryptedEnvelope>(it) }.getOrNull()
            }
            VaultEntry(
                id = payload.id,
                entryType = payload.entryType,
                title = payload.title,
                username = payload.username,
                secret = payload.secret,
                host = payload.host,
                notes = payload.notes,
                folder = payload.folder,
                category = payload.category,
                tags = payload.tags,
                isFavorite = payload.isFavorite,
                createdAt = payload.createdAt,
                updatedAt = payload.updatedAt,
                passwordUpdatedAt = payload.passwordUpdatedAt,
                version = entity.version,
                syncStatus = entity.syncStatus,
                conflictRemoteEnvelope = conflictEnv,
                conflictRemoteVersion = entity.conflictRemoteVersion,
                hasSecret = payload.secret.isNotBlank()
            )
        }
        val failure = result.exceptionOrNull()
        if (failure is CancellationException) throw failure
        result
    }

    suspend fun extractEntrySecretChars(entryId: String): Result<CharArray> = withContext(Dispatchers.IO) {
        decryptEntryById(entryId).map { it.secret.toCharArray() }
    }

    suspend fun saveEntry(
        existingId: String?,
        entryType: EntryType,
        title: String,
        username: String,
        secret: String,
        host: String,
        notes: String,
        folder: String,
        category: String,
        tags: List<String>,
        isFavorite: Boolean
    ): Result<VaultEntry> = withContext(Dispatchers.IO) {
        runCatching {
            val prefs = getCurrentPreferences()
            val uid = prefs.activeUserId ?: throw IllegalStateException("No active account")
            val vek = inMemoryVek ?: throw ZeroKnowledgeException("Vault is locked")
            val now = System.currentTimeMillis()

            val entryId = existingId ?: "ent_${UUID.randomUUID()}"
            db.withTransaction {
                val existingEntity = existingId?.let { id ->
                    dao.getEntryById(uid, id)?.takeUnless { it.deleted }
                        ?: throw NoSuchElementException("Entry not found")
                }
                val existingPayload = existingEntity?.let {
                    val env = json.decodeFromString<EncryptedEnvelope>(it.encryptedEnvelopeJson)
                    val pt = PassAnderCryptoEngine.decryptPayload(vek, env, it.id, it.version)
                    val decoded = try {
                        json.decodeFromString<VaultEntryPayload>(String(pt, StandardCharsets.UTF_8))
                    } finally {
                        pt.fill(0)
                    }
                    decoded
                }

                val nextCryptoVersion = (existingEntity?.version ?: 0) + 1
                val preservedSyncedVersion = existingEntity?.syncedVersion ?: 0
                val passwordChanged = existingPayload == null || existingPayload.secret != secret

                val payload = VaultEntryPayload(
                    id = entryId,
                    entryType = entryType,
                    title = if (title == existingPayload?.title) title else title.trim(),
                    username = if (username == existingPayload?.username) username else username.trim(),
                    secret = secret,
                    host = if (host == existingPayload?.host) host else host.trim(),
                    notes = notes,
                    folder = if (folder == existingPayload?.folder) folder else folder.ifBlank { "Personal" },
                    category = if (category == existingPayload?.category) category else category.ifBlank { entryType.name },
                    tags = if (tags == existingPayload?.tags) tags else tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
                    isFavorite = isFavorite,
                    createdAt = existingPayload?.createdAt ?: now,
                    updatedAt = now,
                    passwordUpdatedAt = if (passwordChanged) now else existingPayload.passwordUpdatedAt
                )

                val plaintext = json.encodeToString(payload).toByteArray(StandardCharsets.UTF_8)
                val envelope = try {
                    PassAnderCryptoEngine.encryptPayload(vek, entryId, nextCryptoVersion, plaintext)
                } finally {
                    plaintext.fill(0)
                }

                val entity = EncryptedVaultEntryEntity(
                    id = entryId,
                    userId = uid,
                    version = nextCryptoVersion,
                    encryptedEnvelopeJson = json.encodeToString(envelope),
                    deleted = false,
                    syncStatus = if (prefs.offlineOnlyMode) SyncStatus.SYNCED else SyncStatus.PENDING_UPLOAD,
                    updatedAt = now,
                    syncedVersion = preservedSyncedVersion
                )
                dao.upsertEntry(entity)
            }
            refreshDecryptedEntriesFromRoom(uid, vek)
            if (existingId == null) {
                recordLocalEvent(uid, "VAULT_ITEM_CREATED", "A new secure item was added.")
            }

            if (!prefs.offlineOnlyMode && prefs.accessToken != null && !prefs.emergencyLockActive) {
                syncWithBackend()
            }

            _decryptedEntries.value.first { it.id == entryId }
        }
    }

    suspend fun deleteEntry(entryId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val prefs = getCurrentPreferences()
            val uid = prefs.activeUserId ?: throw IllegalStateException("No active account")
            val vek = inMemoryVek ?: throw ZeroKnowledgeException("Vault is locked")
            val existing = dao.getEntryById(uid, entryId) ?: return@runCatching
            if (existing.deleted) return@runCatching
            val now = System.currentTimeMillis()
            val nextCryptoVersion = existing.version + 1

            val tombstonePayload = VaultEntryPayload(
                id = entryId,
                entryType = EntryType.CUSTOM,
                title = "",
                createdAt = now,
                updatedAt = now
            )
            val pt = json.encodeToString(tombstonePayload).toByteArray(StandardCharsets.UTF_8)
            val envelope = try {
                PassAnderCryptoEngine.encryptPayload(vek, entryId, nextCryptoVersion, pt)
            } finally {
                pt.fill(0)
            }

            dao.upsertEntry(
                existing.copy(
                    version = nextCryptoVersion,
                    encryptedEnvelopeJson = json.encodeToString(envelope),
                    deleted = true,
                    syncStatus = if (prefs.offlineOnlyMode) SyncStatus.SYNCED else SyncStatus.PENDING_DELETE,
                    updatedAt = now
                )
            )
            recordLocalEvent(uid, "VAULT_ITEM_DELETED", "A secure item was deleted.")
            if (prefs.offlineOnlyMode) {
                dao.purgeSyncedTombstones(uid)
            }
            refreshDecryptedEntriesFromRoom(uid, vek)
            if (!prefs.offlineOnlyMode && prefs.accessToken != null && !prefs.emergencyLockActive) {
                syncWithBackend()
            }
        }
    }

    suspend fun resolveConflict(entryId: String, keepLocal: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val prefs = getCurrentPreferences()
                val uid = prefs.activeUserId ?: throw IllegalStateException("No active account")
                val vek = inMemoryVek ?: throw ZeroKnowledgeException("Vault is locked")
                val entity = dao.getEntryById(uid, entryId) ?: return@runCatching
                val remoteVersion = entity.conflictRemoteVersion ?: entity.syncedVersion
                val now = System.currentTimeMillis()

                if (keepLocal) {
                    val localEnv = json.decodeFromString<EncryptedEnvelope>(entity.encryptedEnvelopeJson)
                    val pt = PassAnderCryptoEngine.decryptPayload(vek, localEnv, entity.id, entity.version)
                    val nextCryptoVersion = maxOf(entity.version + 1, remoteVersion + 1)
                    val reEncrypted = try {
                        PassAnderCryptoEngine.encryptPayload(vek, entity.id, nextCryptoVersion, pt)
                    } finally {
                        pt.fill(0)
                    }
                    dao.upsertEntry(
                        entity.copy(
                            version = nextCryptoVersion,
                            syncedVersion = remoteVersion,
                            encryptedEnvelopeJson = json.encodeToString(reEncrypted),
                            syncStatus = SyncStatus.PENDING_UPLOAD,
                            conflictRemoteEnvelopeJson = null,
                            conflictRemoteVersion = null,
                            updatedAt = now
                        )
                    )
                } else {
                    val remoteJson = entity.conflictRemoteEnvelopeJson
                        ?: throw IllegalStateException("Remote conflict payload missing")
                    val remoteEnv = json.decodeFromString<EncryptedEnvelope>(remoteJson)
                    val aadVersion = parseEnvelopeAadVersion(remoteEnv.aad, remoteVersion)
                    dao.upsertEntry(
                        entity.copy(
                            version = aadVersion,
                            syncedVersion = remoteVersion,
                            encryptedEnvelopeJson = remoteJson,
                            syncStatus = SyncStatus.SYNCED,
                            conflictRemoteEnvelopeJson = null,
                            conflictRemoteVersion = null,
                            updatedAt = now
                        )
                    )
                }
                refreshDecryptedEntriesFromRoom(uid, vek)
                if (!prefs.offlineOnlyMode && prefs.accessToken != null && !prefs.emergencyLockActive) {
                    syncWithBackend()
                }
            }
        }

    suspend fun syncWithBackend(): Result<Unit> = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            val result = runCatching {
                val prefs = getCurrentPreferences()
                val uid = prefs.activeUserId ?: return@runCatching
                if (prefs.emergencyLockActive) {
                    lockVault()
                    throw SecurityException("Emergency lock active; fresh Master Password sign-in required")
                }
                if (prefs.offlineOnlyMode) {
                    dao.purgeSyncedTombstones(uid)
                    _syncState.value = SyncState.Offline(0)
                    return@runCatching
                }
                if (prefs.accessToken == null) {
                    val pending = dao.getEntriesBySyncStatus(
                        uid,
                        listOf(SyncStatus.PENDING_UPLOAD, SyncStatus.PENDING_DELETE)
                    ).size
                    _syncState.value = SyncState.Offline(pending)
                    return@runCatching
                }

                _syncState.value = SyncState.Syncing

                // Flush any pending Master Password key-bundle rotation before vault record sync
                val localMeta = dao.getVaultKeyMetadata(uid)
                if (localMeta != null && localMeta.pendingCloudUpload) {
                    val localBundle = json.decodeFromString<WrappedVaultKeyBundle>(localMeta.wrappedKeyBundleJson)
                    val pushBundleRes = withValidBearer(prefs) { bearer ->
                        apiProvider(prefs.apiBaseUrl).putKeyBundle(
                            bearer,
                            VaultKeyBundleDto(
                                vaultId = localMeta.vaultId,
                                wrappedKeyBundleJson = localMeta.wrappedKeyBundleJson,
                                keyVersion = localBundle.keyVersion,
                                updatedAt = localMeta.updatedAt
                            )
                        )
                    }
                    if (pushBundleRes.code() == 423 || pushBundleRes.code() == 401) {
                        throw handleAuthenticationFailure(uid, pushBundleRes.code(), pushBundleRes.errorBody()?.string())
                    }
                    if (pushBundleRes.isSuccessful) {
                        dao.upsertVaultKeyMetadata(
                            localMeta.copy(
                                pendingCloudUpload = false,
                                cloudKeyVersion = localBundle.keyVersion
                            )
                        )
                    } else if (pushBundleRes.code() != 409) {
                        val pendingCount = dao.getEntriesBySyncStatus(
                            uid,
                            listOf(SyncStatus.PENDING_UPLOAD, SyncStatus.PENDING_DELETE)
                        ).size
                        _syncState.value = SyncState.Offline(pendingCount)
                        throw IllegalStateException("Key bundle sync failed (${pushBundleRes.code()})")
                    }
                }

                // Pull latest wrapped key bundle if newer on server
                val keyBundleRes = withValidBearer(prefs) { bearer ->
                    apiProvider(prefs.apiBaseUrl).getKeyBundle(bearer)
                }
                if (keyBundleRes.code() == 423 || keyBundleRes.code() == 401) {
                    throw handleAuthenticationFailure(uid, keyBundleRes.code(), keyBundleRes.errorBody()?.string())
                }
                if (keyBundleRes.isSuccessful && keyBundleRes.body() != null) {
                    val remoteBundle = keyBundleRes.body()!!
                    val latestLocalMeta = dao.getVaultKeyMetadata(uid)
                    if (latestLocalMeta != null && !latestLocalMeta.pendingCloudUpload &&
                        remoteBundle.keyVersion > latestLocalMeta.cloudKeyVersion
                    ) {
                        dao.upsertVaultKeyMetadata(
                            latestLocalMeta.copy(
                                vaultId = remoteBundle.vaultId,
                                wrappedKeyBundleJson = remoteBundle.wrappedKeyBundleJson,
                                updatedAt = remoteBundle.updatedAt,
                                cloudKeyVersion = remoteBundle.keyVersion
                            )
                        )
                    }
                }

                val latestPrefs = getCurrentPreferences()
                val pending = dao.getEntriesBySyncStatus(
                    uid,
                    listOf(SyncStatus.PENDING_UPLOAD, SyncStatus.PENDING_DELETE)
                )
                val changes = pending.map {
                    SyncRecordChangeDto(
                        id = it.id,
                        baseVersion = it.syncedVersion,
                        cryptoVersion = it.version,
                        encryptedPayloadJson = it.encryptedEnvelopeJson,
                        deleted = it.deleted,
                        updatedAt = it.updatedAt
                    )
                }

                val syncResponse = withValidBearer(latestPrefs) { bearer ->
                    apiProvider(latestPrefs.apiBaseUrl).syncVault(
                        bearer,
                        SyncRequestDto(sinceTimestamp = latestPrefs.lastSyncTimestamp, changes = changes)
                    )
                }

                if (syncResponse.code() == 423 || syncResponse.code() == 401) {
                    throw handleAuthenticationFailure(uid, syncResponse.code(), syncResponse.errorBody()?.string())
                }

                if (!syncResponse.isSuccessful) {
                    _syncState.value = SyncState.Offline(pending.size)
                    throw IllegalStateException("Sync failed (${syncResponse.code()})")
                }

                val body = syncResponse.body() ?: throw IllegalStateException("Empty sync payload")
                if (body.remoteLockRequired) {
                    enforceEmergencyOrRemoteLockState(uid, "Remote emergency lock executed")
                    return@runCatching
                }

                val appliedVersionMap = body.appliedRecords.associateBy { it.id }
                for (appliedId in body.appliedIds) {
                    dao.getEntryById(uid, appliedId)?.let { existing ->
                        val syncedVer = appliedVersionMap[appliedId]?.version ?: (existing.syncedVersion + 1)
                        val cryptoVer = appliedVersionMap[appliedId]?.cryptoVersion ?: existing.version
                        dao.upsertEntry(
                            existing.copy(
                                version = cryptoVer,
                                syncedVersion = syncedVer,
                                syncStatus = SyncStatus.SYNCED
                            )
                        )
                    }
                }

                for (conflict in body.conflicts) {
                    dao.getEntryById(uid, conflict.id)?.let { existing ->
                        dao.upsertEntry(
                            existing.copy(
                                syncStatus = SyncStatus.CONFLICT,
                                conflictRemoteEnvelopeJson = conflict.serverRecord.encryptedPayloadJson,
                                conflictRemoteVersion = conflict.serverRecord.version
                            )
                        )
                    }
                }

                for (remote in body.remoteChanges) {
                    val local = dao.getEntryById(uid, remote.id)
                    if (local == null || local.syncStatus == SyncStatus.SYNCED) {
                        if (remote.deleted) {
                            if (local != null) {
                                dao.upsertEntry(
                                    local.copy(
                                        version = remote.cryptoVersion ?: remote.version,
                                        syncedVersion = remote.version,
                                        encryptedEnvelopeJson = remote.encryptedPayloadJson,
                                        deleted = true,
                                        syncStatus = SyncStatus.SYNCED,
                                        updatedAt = remote.updatedAt
                                    )
                                )
                            }
                        } else {
                            val resolvedCryptoVersion = remote.cryptoVersion ?: runCatching {
                                val env = json.decodeFromString<EncryptedEnvelope>(remote.encryptedPayloadJson)
                                parseEnvelopeAadVersion(env.aad, remote.version)
                            }.getOrDefault(remote.version)
                            dao.upsertEntry(
                                EncryptedVaultEntryEntity(
                                    id = remote.id,
                                    userId = uid,
                                    version = resolvedCryptoVersion,
                                    encryptedEnvelopeJson = remote.encryptedPayloadJson,
                                    deleted = false,
                                    syncStatus = SyncStatus.SYNCED,
                                    updatedAt = remote.updatedAt,
                                    syncedVersion = remote.version
                                )
                            )
                        }
                    }
                }

                dao.purgeSyncedTombstones(uid)
                preferencesStore.setLastSyncTimestamp(body.serverTimestamp)
                refreshDevicesAndEvents(latestPrefs)
                inMemoryVek?.let { refreshDecryptedEntriesFromRoom(uid, it) }

                _syncState.value = if (body.conflicts.isNotEmpty()) {
                    SyncState.Conflict(body.conflicts.size)
                } else {
                    SyncState.Synced(body.serverTimestamp)
                }
            }
            result.onFailure { err ->
                if (err is CancellationException) throw err
                val pendingCount = runCatching {
                    val prefs = getCurrentPreferences()
                    prefs.activeUserId?.let { uid ->
                        dao.getEntriesBySyncStatus(
                            uid,
                            listOf(SyncStatus.PENDING_UPLOAD, SyncStatus.PENDING_DELETE)
                        ).size
                    } ?: 0
                }.getOrDefault(0)
                SecureLogger.w("VaultRepository", "Sync error: ${err.javaClass.simpleName}")
                _syncState.value = SyncState.Error(
                    if (pendingCount > 0) {
                        "Sync failed. $pendingCount encrypted change(s) remain pending."
                    } else {
                        "Sync failed. Check the connection and retry."
                    }
                )
            }
            result
        }
    }

    suspend fun refreshDevicesAndEvents(prefsOverride: AppPreferencesState? = null): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val prefs = prefsOverride ?: getCurrentPreferences()
                val uid = prefs.activeUserId ?: return@runCatching
                if (prefs.offlineOnlyMode || prefs.accessToken == null || prefs.emergencyLockActive) return@runCatching

                val devRes = withValidBearer(prefs) { bearer ->
                    apiProvider(prefs.apiBaseUrl).listDevices(bearer)
                }
                if (!devRes.isSuccessful) {
                    throw IOException("Device list refresh failed (${devRes.code()})")
                }
                val list = devRes.body()?.devices
                    ?: throw IOException("Device list response was empty")
                val cachedDevices = list.map {
                    DeviceCacheEntity(
                        id = it.id,
                        userId = uid,
                        deviceName = protectMeta(it.deviceName, deviceAad(uid, it.id, "name")),
                        deviceModel = protectMeta(it.deviceModel, deviceAad(uid, it.id, "model")),
                        osVersion = protectMeta(it.osVersion, deviceAad(uid, it.id, "os")),
                        isCurrentDevice = it.id == prefs.deviceId,
                        isAuthorized = it.isAuthorized,
                        isRevoked = it.isRevoked,
                        remoteLockRequired = it.remoteLockRequired,
                        lastSyncAt = it.lastSyncAt,
                        createdAt = it.createdAt
                    )
                }
                dao.clearDevices(uid)
                dao.upsertDevices(cachedDevices)

                Unit
            }
        }

    suspend fun syncSecurityNotifications(): List<SecurityEventInfo> = withContext(Dispatchers.IO) {
        securityNotificationMutex.withLock {
            val prefs = getCurrentPreferences()
            val uid = prefs.activeUserId ?: return@withLock emptyList()
            if (prefs.offlineOnlyMode || prefs.accessToken == null || prefs.emergencyLockActive) {
                return@withLock emptyList()
            }

            for (event in dao.getPendingVaultUnlockEvents(uid)) {
                val currentPrefs = getCurrentPreferences()
                val response = withValidBearer(currentPrefs) { bearer ->
                    apiProvider(currentPrefs.apiBaseUrl).reportSecurityEvent(
                        bearer,
                        SecurityEventRequestDto(eventType = "VAULT_UNLOCKED", eventId = event.id)
                    )
                }
                if (response.code() == 401 || response.code() == 423) {
                    throw handleAuthenticationFailure(uid, response.code(), response.errorBody()?.string())
                }
                if (!response.isSuccessful) {
                    throw IOException("Security event delivery failed (${response.code()})")
                }
                dao.markSecurityEventReported(uid, event.id)
            }

            for (event in dao.getPendingSecurityReadReceipts(uid)) {
                val currentPrefs = getCurrentPreferences()
                val response = withValidBearer(currentPrefs) { bearer ->
                    apiProvider(currentPrefs.apiBaseUrl).markSecurityNotificationRead(bearer, event.id)
                }
                if (response.code() == 401 || response.code() == 423) {
                    throw handleAuthenticationFailure(uid, response.code(), response.errorBody()?.string())
                }
                if (!response.isSuccessful) {
                    throw IOException("Security notification acknowledgement failed (${response.code()})")
                }
                dao.markSecurityReadReceiptReported(uid, event.id)
            }

            val latestPrefs = getCurrentPreferences()
            val newNotifications = mutableListOf<SecurityEventInfo>()
            var cursorTimestamp = latestPrefs.lastSecurityNotificationTimestamp.takeIf { it > 0L }
            var cursorId = latestPrefs.lastSecurityNotificationId.takeIf { it.isNotBlank() }
            while (true) {
                val currentPrefs = getCurrentPreferences()
                val response = withValidBearer(currentPrefs) { bearer ->
                    apiProvider(currentPrefs.apiBaseUrl).listSecurityNotifications(
                        bearer,
                        cursorTimestamp,
                        cursorId
                    )
                }
                if (response.code() == 401 || response.code() == 423) {
                    throw handleAuthenticationFailure(uid, response.code(), response.errorBody()?.string())
                }
                if (!response.isSuccessful) {
                    throw IOException("Security notification retrieval failed (${response.code()})")
                }

                val page = response.body()
                    ?: throw IOException("Security notification retrieval returned an empty payload")
                val notifications = page.events
                val entities = notifications.map { item ->
                    SecurityEventEntity(
                        id = item.id,
                        userId = uid,
                        eventType = item.eventType,
                        deviceId = item.deviceId,
                        description = protectMeta(item.description, eventAad(uid, item.id)),
                        createdAt = item.createdAt,
                        deviceName = protectMeta(item.deviceName, eventNameAad(uid, item.id)),
                        isRead = item.isRead,
                        highPriority = item.highPriority,
                        isRemote = true,
                        serverReported = true,
                        readReceiptPending = false
                    )
                }
                val insertedRowIds = dao.insertRemoteSecurityEvents(entities)
                newNotifications += notifications.zip(insertedRowIds)
                    .filter { (_, rowId) -> rowId >= 0L }
                    .map { (item, _) ->
                        SecurityEventInfo(
                            id = item.id,
                            eventType = item.eventType,
                            deviceId = item.deviceId,
                            description = item.description,
                            createdAt = item.createdAt,
                            deviceName = item.deviceName,
                            isRead = item.isRead,
                            highPriority = item.highPriority
                        )
                    }

                val lastEvent = notifications.maxWithOrNull(
                    compareBy<SecurityNotificationDto> { it.createdAt }.thenBy { it.id }
                )
                val progressCursor = page.nextCursor ?: lastEvent?.let {
                    SecurityNotificationCursorDto(it.createdAt, it.id)
                }
                if (progressCursor != null) {
                    val advances = cursorTimestamp == null ||
                        progressCursor.createdAt > cursorTimestamp ||
                        (progressCursor.createdAt == cursorTimestamp && progressCursor.id > cursorId.orEmpty())
                    if (!advances) {
                        throw IOException("Security notification cursor did not advance")
                    }
                    if (lastEvent != null &&
                        (progressCursor.createdAt < lastEvent.createdAt ||
                            (progressCursor.createdAt == lastEvent.createdAt && progressCursor.id < lastEvent.id))
                    ) {
                        throw IOException("Security notification cursor precedes the last event")
                    }
                    preferencesStore.setLastSecurityNotificationCursor(
                        progressCursor.createdAt,
                        progressCursor.id
                    )
                    cursorTimestamp = progressCursor.createdAt
                    cursorId = progressCursor.id
                }
                if (page.nextCursor == null) break
                if (notifications.isEmpty()) {
                    throw IOException("Security notification page has a cursor but no events")
                }
            }
            newNotifications
        }
    }

    suspend fun getUndeliveredSecurityNotifications(): List<SecurityEventInfo> = withContext(Dispatchers.IO) {
        val uid = getCurrentPreferences().activeUserId ?: return@withContext emptyList()
        dao.getUndeliveredRemoteSecurityNotifications(uid).map { event ->
            SecurityEventInfo(
                id = event.id,
                eventType = event.eventType,
                deviceId = event.deviceId,
                description = unprotectMeta(event.description, eventAad(uid, event.id)),
                createdAt = event.createdAt,
                deviceName = event.deviceName.takeIf { it.isNotBlank() }
                    ?.let { unprotectMeta(it, eventNameAad(uid, event.id)) }.orEmpty(),
                isRead = event.isRead,
                highPriority = event.highPriority
            )
        }
    }

    suspend fun markSecurityNotificationHandled(eventId: String) = withContext(Dispatchers.IO) {
        val uid = getCurrentPreferences().activeUserId ?: return@withContext
        dao.markSecurityNotificationHandled(uid, eventId)
    }

    suspend fun markSecurityNotificationRead(eventId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val prefs = getCurrentPreferences()
                val uid = prefs.activeUserId ?: throw IllegalStateException("No active account")
                val event = dao.getSecurityEvent(uid, eventId)
                    ?: throw IllegalArgumentException("Security notification not found")
                dao.markSecurityEventRead(uid, eventId)
                if (event.isRemote && !prefs.offlineOnlyMode && !prefs.emergencyLockActive) {
                    val response = withValidBearer(prefs) { bearer ->
                        apiProvider(prefs.apiBaseUrl).markSecurityNotificationRead(bearer, eventId)
                    }
                    if (response.code() == 401 || response.code() == 423) {
                        enforceEmergencyOrRemoteLockState(uid, "Account session revoked by server")
                        throw SecurityException("Account session revoked")
                    }
                    if (response.isSuccessful) {
                        dao.markSecurityReadReceiptReported(uid, eventId)
                    } else {
                        throw IOException("Security notification acknowledgement failed (${response.code()})")
                    }
                }
            }
        }

    suspend fun revokeDevice(targetDeviceId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val prefs = getCurrentPreferences()
            val uid = prefs.activeUserId ?: throw IllegalStateException("No active account")
            if (targetDeviceId == prefs.deviceId) {
                throw IllegalArgumentException("The current device cannot be revoked here")
            }
            if (prefs.offlineOnlyMode || prefs.accessToken.isNullOrBlank()) {
                throw IOException("Online account authentication is required to revoke a device")
            }
            val res = withValidBearer(prefs) { bearer ->
                apiProvider(prefs.apiBaseUrl).revokeDevice(bearer, targetDeviceId)
            }
            if (!res.isSuccessful) {
                throw IOException("Device revocation failed (${res.code()})")
            }
            if (res.body()?.revokedDeviceId != targetDeviceId) {
                throw IOException("Device revocation was not confirmed by the server")
            }
            dao.markDeviceRevoked(uid, targetDeviceId)
            recordLocalEvent(uid, "DEVICE_REVOKED", "Revoked access for device $targetDeviceId")
            Unit
        }
    }

    suspend fun removeRevokedDevice(targetDeviceId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val prefs = getCurrentPreferences()
            val uid = prefs.activeUserId ?: throw IllegalStateException("No active account")
            if (targetDeviceId == prefs.deviceId) {
                throw IllegalArgumentException("The current device cannot be removed")
            }
            if (prefs.offlineOnlyMode || prefs.accessToken.isNullOrBlank()) {
                throw IOException("Online account authentication is required to remove a device")
            }
            val response = withValidBearer(prefs) { bearer ->
                apiProvider(prefs.apiBaseUrl).removeDevice(bearer, targetDeviceId)
            }
            if (!response.isSuccessful) {
                throw IOException("Device removal failed (${response.code()})")
            }
            if (response.body()?.removedDeviceId != targetDeviceId) {
                throw IOException("Device removal was not confirmed by the server")
            }
            dao.removeCachedDevice(uid, targetDeviceId)
        }
    }

    suspend fun triggerEmergencyLock(revokeOtherDevices: Boolean): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val prefs = getCurrentPreferences()
                val uid = prefs.activeUserId
                val capturedAccessToken = prefs.accessToken
                var notice = "Vault locked locally, biometrics disabled, and sessions revoked. Offline devices will lock when they next connect."

                if (uid != null) {
                    recordLocalEvent(
                        uid,
                        "EMERGENCY_LOCK",
                        "Emergency lock activated: biometrics invalidated and sessions revoked"
                    )
                }

                // Always lock, purge biometrics/Keystore key, and persist emergency-lock state BEFORE network I/O
                enforceEmergencyOrRemoteLockState(
                    uid,
                    "Emergency lock active; Master Password required"
                )

                if (!prefs.offlineOnlyMode && capturedAccessToken != null) {
                    runCatching {
                        val res = apiProvider(prefs.apiBaseUrl).triggerEmergencyLock(
                            "Bearer $capturedAccessToken",
                            EmergencyLockRequestDto(revokeOtherDevices = revokeOtherDevices)
                        )
                        if (res.isSuccessful) {
                            res.body()?.offlineLimitationNotice?.let { notice = it }
                        }
                    }
                }
                notice
            }
        }

    private suspend fun enforceEmergencyOrRemoteLockState(userId: String?, reason: String) {
        lockVault()
        if (userId != null) {
            keystoreManager.deleteBiometricKey(userId)
            dao.clearBiometricBlob(userId)
        }
        preferencesStore.markEmergencyOrRemoteLocked(reason)
    }

    private suspend fun handleAuthenticationFailure(
        userId: String,
        statusCode: Int,
        errorBody: String?
    ): SecurityException {
        val code = extractApiErrorCode(errorBody)
        val reason = when {
            statusCode == 423 && code == "SECURITY_COOLDOWN" ->
                appContext.getString(R.string.security_cooldown_account_required)
            statusCode == 401 ->
                appContext.getString(R.string.account_session_revoked)
            else -> null
        }
        if (reason != null) {
            lockVault()
            preferencesStore.requireAccountReauthentication(reason)
            return SecurityException(reason)
        }
        enforceEmergencyOrRemoteLockState(userId, "Remote security lock active; Master Password required")
        return SecurityException("Device locked or revoked by server")
    }

    private fun securityCooldownMessage(errorBody: String?): String? =
        if (extractApiErrorCode(errorBody) == "SECURITY_COOLDOWN") {
            appContext.getString(R.string.security_cooldown_account_required)
        } else {
            null
        }

    private fun extractApiErrorCode(errorBody: String?): String? = runCatching {
        org.json.JSONObject(errorBody.orEmpty()).optString("code").takeIf { it.isNotBlank() }
    }.getOrNull()

    suspend fun initiateQrPairing(): Result<ActiveQrPairingSession> = withContext(Dispatchers.IO) {
        runCatching {
            val prefs = getCurrentPreferences()
            val deviceId = preferencesStore.ensureDeviceId()
            val keyPair = PassAnderCryptoEngine.generateX25519KeyPair()
            val nonce = PassAnderCryptoEngine.encodeBase64Url(PassAnderCryptoEngine.generateRandomBytes(16))

            val res = withValidBearer(prefs) { bearer ->
                apiProvider(prefs.apiBaseUrl).initiatePairing(
                    bearer,
                    PairingInitiateRequestDto(
                        targetDeviceId = deviceId,
                        targetDeviceName = prefs.deviceName,
                        ephemeralPublicKey = keyPair.publicKeyBase64(),
                        pairingNonce = nonce
                    )
                )
            }
            if (!res.isSuccessful || res.body() == null) {
                keyPair.wipe()
                throw IllegalStateException("Failed to initiate QR pairing (${res.code()})")
            }
            val body = res.body()!!
            val req = QrPairingRequest(
                version = 1,
                pairingId = body.pairingId,
                targetDeviceId = deviceId,
                targetDeviceName = prefs.deviceName,
                ephemeralPublicKey = keyPair.publicKeyBase64(),
                pairingNonce = nonce,
                expiresAtEpochMs = body.expiresAtEpochMs
            )
            val encodedPayload = PassAnderCryptoEngine.encodeBase64Url(
                json.encodeToString(req).toByteArray(StandardCharsets.UTF_8)
            )
            ActiveQrPairingSession(
                request = req,
                qrUri = "passander://pair?v=1&payload=$encodedPayload",
                keyPair = keyPair
            )
        }
    }

    fun parseQrPairingRequest(qrUri: String): Result<QrPairingRequest> = runCatching {
        val trimmed = qrUri.trim()
        require(trimmed.startsWith("passander://pair")) { "Unrecognized QR scheme" }
        val payloadParam = trimmed.substringAfter("payload=", "").substringBefore("&").trim()
        require(payloadParam.isNotEmpty()) { "Missing pairing payload" }
        val reqJson = String(PassAnderCryptoEngine.decodeBase64Url(payloadParam), StandardCharsets.UTF_8)
        val req = json.decodeFromString<QrPairingRequest>(reqJson)
        if (req.expiresAtEpochMs <= System.currentTimeMillis()) {
            throw ZeroKnowledgeException("QR pairing request has expired")
        }
        req
    }

    suspend fun approveQrPairing(qrUri: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val prefs = getCurrentPreferences()
            val uid = prefs.activeUserId ?: throw IllegalStateException("No active account")
            val vek = inMemoryVek ?: throw ZeroKnowledgeException("Unlock vault before approving device")
            val meta = dao.getVaultKeyMetadata(uid)
                ?: throw IllegalStateException("Vault key bundle missing")
            val bundle = json.decodeFromString<WrappedVaultKeyBundle>(meta.wrappedKeyBundleJson)
            val pairingRequest = parseQrPairingRequest(qrUri).getOrThrow()

            val encryptedBundle = PassAnderCryptoEngine.encryptVekForQrPairing(
                vek = vek,
                wrappedVaultKeyBundle = bundle,
                pairingRequest = pairingRequest,
                nowMillis = System.currentTimeMillis()
            )
            val res = withValidBearer(prefs) { bearer ->
                apiProvider(prefs.apiBaseUrl).completePairing(
                    bearer,
                    PairingCompleteRequestDto(
                        pairingId = pairingRequest.pairingId,
                        encryptedKeyBundleJson = json.encodeToString(encryptedBundle)
                    )
                )
            }
            if (!res.isSuccessful) {
                throw IllegalStateException("Failed to approve QR pairing (${res.code()})")
            }
            refreshDevicesAndEvents(prefs)
            Unit
        }
    }

    suspend fun pollAndCompleteQrPairing(session: ActiveQrPairingSession): Result<Boolean> =
        withContext(Dispatchers.IO) {
            runCatching {
                val now = System.currentTimeMillis()
                if (session.request.expiresAtEpochMs <= now) {
                    session.keyPair.wipe()
                    throw ZeroKnowledgeException("QR pairing session expired")
                }
                val prefs = getCurrentPreferences()
                val uid = prefs.activeUserId ?: throw IllegalStateException("No active account")
                val res = withValidBearer(prefs) { bearer ->
                    apiProvider(prefs.apiBaseUrl).fetchPairingStatus(bearer, session.request.pairingId)
                }
                if (!res.isSuccessful) return@runCatching false
                val body = res.body() ?: return@runCatching false
                val bundleJson = body.encryptedKeyBundleJson ?: return@runCatching false

                val encryptedBundle = json.decodeFromString<QrPairingEncryptedBundle>(bundleJson)
                val (vek, wrappedBundle) = PassAnderCryptoEngine.decryptVekFromQrPairing(
                    encryptedBundle = encryptedBundle,
                    myPrivateKeyBytes = session.keyPair.privateKeyBytes,
                    pairingNonceBase64 = session.request.pairingNonce,
                    myDeviceId = session.request.targetDeviceId,
                    nowMillis = System.currentTimeMillis()
                )
                session.keyPair.wipe()

                // Acknowledge receipt only after local decryption succeeds so server wipes bundle
                runCatching {
                    withValidBearer(prefs) { bearer ->
                        apiProvider(prefs.apiBaseUrl).ackPairing(bearer, session.request.pairingId)
                    }
                }

                dao.upsertVaultKeyMetadata(
                    VaultKeyMetadataEntity(
                        userId = uid,
                        vaultId = wrappedBundle.vaultId,
                        wrappedKeyBundleJson = json.encodeToString(wrappedBundle),
                        isOfflineOnly = false,
                        updatedAt = System.currentTimeMillis(),
                        pendingCloudUpload = false,
                        cloudKeyVersion = wrappedBundle.keyVersion
                    )
                )
                preferencesStore.clearEmergencyLockAfterMasterUnlock()
                setUnlockedVek(vek)
                refreshDecryptedEntriesFromRoom(uid, vek)
                syncWithBackend()
                true
            }
        }

    suspend fun setupTotp(): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val prefs = getCurrentPreferences()
            val res = withValidBearer(prefs) { bearer ->
                apiProvider(prefs.apiBaseUrl).setupTotp(bearer)
            }
            if (!res.isSuccessful || res.body() == null) {
                throw IllegalStateException("TOTP setup failed (${res.code()})")
            }
            res.body()!!.secret to res.body()!!.otpauthUri
        }
    }

    suspend fun confirmEnableTotp(code: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val prefs = getCurrentPreferences()
            val res = withValidBearer(prefs) { bearer ->
                apiProvider(prefs.apiBaseUrl).enableTotp(bearer, TotpCodeRequestDto(code.trim()))
            }
            if (!res.isSuccessful) {
                throw IllegalStateException("Invalid 2FA verification code")
            }
            preferencesStore.setTotpEnabled(true)
        }
    }

    suspend fun disableTotp(code: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val prefs = getCurrentPreferences()
            val res = withValidBearer(prefs) { bearer ->
                apiProvider(prefs.apiBaseUrl).disableTotp(bearer, TotpCodeRequestDto(code.trim()))
            }
            if (!res.isSuccessful) {
                throw IllegalStateException("Invalid 2FA verification code")
            }
            preferencesStore.setTotpEnabled(false)
        }
    }

    suspend fun submitSupportTicket(
        subject: String,
        category: String,
        description: String
    ): Result<SupportTicketInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val prefs = getCurrentPreferences()
            val uid = prefs.activeUserId ?: throw IllegalStateException("No active account")
            val email = prefs.activeEmail ?: "unknown@device"
            val deviceId = preferencesStore.ensureDeviceId()
            val now = System.currentTimeMillis()

            val plainEmail: String
            val plainSubject: String
            val plainDesc: String
            val ticketId: String
            val ticketStatus: String
            val ticketCreatedAt: Long
            val resolvedDeviceId: String

            if (!prefs.offlineOnlyMode && prefs.accessToken != null && !prefs.emergencyLockActive) {
                val res = withValidBearer(prefs) { bearer ->
                    apiProvider(prefs.apiBaseUrl).createSupportTicket(
                        bearer,
                        SupportTicketRequestDto(subject.trim(), category.trim(), description.trim())
                    )
                }
                if (!res.isSuccessful || res.body() == null) {
                    throw IllegalStateException("Support ticket submission failed (${res.code()})")
                }
                val dto = res.body()!!
                ticketId = dto.id
                plainEmail = dto.accountEmail ?: dto.account_email ?: email
                resolvedDeviceId = dto.deviceId ?: dto.device_id ?: deviceId
                plainSubject = dto.subject
                plainDesc = dto.description
                ticketStatus = dto.status
                ticketCreatedAt = dto.createdAt ?: dto.created_at ?: now
            } else {
                ticketId = "tkt_local_${UUID.randomUUID()}"
                plainEmail = email
                resolvedDeviceId = deviceId
                plainSubject = subject.trim()
                plainDesc = description.trim()
                ticketStatus = "QUEUED_OFFLINE"
                ticketCreatedAt = now
            }

            val entity = SupportTicketEntity(
                id = ticketId,
                userId = uid,
                accountEmail = protectMeta(plainEmail, ticketAad(uid, ticketId, "email")),
                deviceId = resolvedDeviceId,
                subject = protectMeta(plainSubject, ticketAad(uid, ticketId, "subject")),
                category = category.trim(),
                description = protectMeta(plainDesc, ticketAad(uid, ticketId, "desc")),
                status = ticketStatus,
                createdAt = ticketCreatedAt
            )
            dao.upsertSupportTickets(listOf(entity))
            SupportTicketInfo(
                id = ticketId,
                accountEmail = plainEmail,
                deviceId = resolvedDeviceId,
                subject = plainSubject,
                category = category.trim(),
                description = plainDesc,
                status = ticketStatus,
                createdAt = ticketCreatedAt
            )
        }
    }

    suspend fun signOutAccount(): Result<Unit> = withContext(Dispatchers.IO) {
        val prefs = getCurrentPreferences()
        val uid = prefs.activeUserId
        var revocationFailure: Exception? = null
        var cancellation: CancellationException? = null
        if (!prefs.offlineOnlyMode && prefs.accessToken != null) {
            try {
                revokeFcmTokenIfRegistered(prefs)
            } catch (e: CancellationException) {
                cancellation = e
            } catch (e: Exception) {
                SecureLogger.w("FCM", "Device token removal failed before logout: ${e.javaClass.simpleName}")
            }
            try {
                val response =
                    withValidBearer(prefs) { bearer ->
                        apiProvider(prefs.apiBaseUrl).logout(bearer)
                    }
                if (!response.isSuccessful) {
                    throw IOException("Server logout failed (${response.code()})")
                }
            } catch (e: CancellationException) {
                cancellation = e
            } catch (e: Exception) {
                revocationFailure = e
            }
        }
        var localCleanupFailure: Exception? = null
        withContext(NonCancellable) {
            lockVault()
            try {
                if (uid != null) {
                    keystoreManager.deleteBiometricKey(uid)
                    dao.clearBiometricBlob(uid)
                }
            } catch (e: Exception) {
                localCleanupFailure = e
            } finally {
                preferencesStore.clearAllAccountSession()
            }
        }
        cancellation?.let { throw it }
        val failure = revocationFailure ?: localCleanupFailure
        if (failure != null) {
            Result.failure(
                IOException(
                    if (revocationFailure != null) {
                        "This device was signed out, but server session revocation could not be confirmed."
                    } else {
                        "This device was signed out, but biometric cleanup did not complete."
                    },
                    failure
                )
            )
        } else {
            Result.success(Unit)
        }
    }

    private fun setUnlockedVek(vek: ByteArray) {
        inMemoryVek?.fill(0)
        inMemoryVek = vek
        _isVaultUnlocked.value = true
    }

    private suspend fun refreshDecryptedEntriesFromRoom(userId: String, vek: ByteArray) {
        val entities = dao.getAllEntriesForUser(userId).filter { !it.deleted }
        val auditPayloads = ArrayList<VaultEntryPayload>(entities.size)
        val summaries = entities.mapNotNull { entity ->
            runCatching {
                val env = json.decodeFromString<EncryptedEnvelope>(entity.encryptedEnvelopeJson)
                val pt = PassAnderCryptoEngine.decryptPayload(vek, env, entity.id, entity.version)
                val payload = try {
                    json.decodeFromString<VaultEntryPayload>(String(pt, StandardCharsets.UTF_8))
                } finally {
                    pt.fill(0)
                }
                auditPayloads += payload
                val conflictEnv = entity.conflictRemoteEnvelopeJson?.let {
                    runCatching { json.decodeFromString<EncryptedEnvelope>(it) }.getOrNull()
                }
                // Redact secret and notes from shared UI list state
                VaultEntry(
                    id = payload.id,
                    entryType = payload.entryType,
                    title = payload.title,
                    username = payload.username,
                    secret = "",
                    host = payload.host,
                    notes = "",
                    folder = payload.folder,
                    category = payload.category,
                    tags = payload.tags,
                    isFavorite = payload.isFavorite,
                    createdAt = payload.createdAt,
                    updatedAt = payload.updatedAt,
                    passwordUpdatedAt = payload.passwordUpdatedAt,
                    version = entity.version,
                    syncStatus = entity.syncStatus,
                    conflictRemoteEnvelope = conflictEnv,
                    conflictRemoteVersion = entity.conflictRemoteVersion,
                    hasSecret = payload.secret.isNotBlank()
                )
            }.getOrNull()
        }.sortedByDescending { it.updatedAt }

        _auditReport.value = LocalSecurityAuditor.analyzePayloads(auditPayloads)
        auditPayloads.clear()
        _decryptedEntries.value = summaries
    }

    private suspend fun recordLocalEvent(
        userId: String,
        type: String,
        description: String,
        serverReported: Boolean = true
    ): String {
        val prefs = getCurrentPreferences()
        val deviceId = preferencesStore.ensureDeviceId()
        val eventId = "evt_${UUID.randomUUID()}"
        dao.insertSecurityEvent(
            SecurityEventEntity(
                id = eventId,
                userId = userId,
                eventType = type,
                deviceId = deviceId,
                description = protectMeta(description, eventAad(userId, eventId)),
                createdAt = System.currentTimeMillis(),
                deviceName = protectMeta(prefs.deviceName, eventNameAad(userId, eventId)),
                serverReported = serverReported
            )
        )
        return eventId
    }

    private fun protectMeta(plaintext: String, aad: String): String {
        val bytes = plaintext.toByteArray(StandardCharsets.UTF_8)
        return try {
            metadataProtector.protect(bytes, aad)
        } finally {
            bytes.fill(0)
        }
    }

    private fun unprotectMeta(stored: String, aad: String): String {
        if (!stored.startsWith("enc:v1:")) return stored
        return try {
            val bytes = metadataProtector.unprotect(stored, aad)
            try {
                String(bytes, StandardCharsets.UTF_8)
            } finally {
                bytes.fill(0)
            }
        } catch (_: Exception) {
            "[Encrypted]"
        }
    }

    private fun parseEnvelopeAadVersion(aad: String, fallback: Int): Int {
        val marker = ":v"
        val idx = aad.lastIndexOf(marker)
        if (idx < 0) return fallback
        return aad.substring(idx + marker.length).toIntOrNull() ?: fallback
    }

    private fun deviceAad(userId: String, deviceId: String, field: String): String =
        "passander:v1:room:device:$userId:$deviceId:$field"

    private fun eventAad(userId: String, eventId: String): String =
        "passander:v1:room:event:$userId:$eventId"

    private fun eventNameAad(userId: String, eventId: String): String =
        "passander:v1:room:event:$userId:$eventId:device-name"

    private fun ticketAad(userId: String, ticketId: String, field: String): String =
        "passander:v1:room:ticket:$userId:$ticketId:$field"

    private suspend fun <T> withValidBearer(
        prefs: AppPreferencesState,
        call: suspend (String) -> retrofit2.Response<T>
    ): retrofit2.Response<T> {
        if (prefs.emergencyLockActive) {
            throw SecurityException("Emergency lock active")
        }
        val token = prefs.accessToken ?: throw IllegalStateException("Not authenticated")
        val firstRes = call("Bearer $token")
        if (firstRes.code() == 423) {
            val userId = prefs.activeUserId
            if (userId != null) {
                throw handleAuthenticationFailure(userId, 423, firstRes.errorBody()?.string())
            }
        }
        if (firstRes.code() != 401) {
            return firstRes
        }
        if (prefs.refreshToken == null) {
            val userId = prefs.activeUserId
            if (userId != null) {
                throw handleAuthenticationFailure(userId, 401, firstRes.errorBody()?.string())
            }
            throw SecurityException("Account session revoked")
        }
        val refreshRes = apiProvider(prefs.apiBaseUrl).refresh(
            RefreshRequestDto(
                refreshToken = prefs.refreshToken,
                deviceId = prefs.deviceId
            )
        )
        if (refreshRes.code() == 423 || refreshRes.code() == 401) {
            val userId = prefs.activeUserId
            if (userId != null) {
                throw handleAuthenticationFailure(userId, refreshRes.code(), refreshRes.errorBody()?.string())
            }
            throw SecurityException("Session or device revoked")
        }
        if (!refreshRes.isSuccessful || refreshRes.body() == null) {
            throw java.io.IOException("Session refresh failed (${refreshRes.code()})")
        }
        val newSession = refreshRes.body()!!
        preferencesStore.updateTokens(newSession.accessToken, newSession.refreshToken)
        val retryResponse = call("Bearer ${newSession.accessToken}")
        if (retryResponse.code() == 401 || retryResponse.code() == 423) {
            val userId = prefs.activeUserId
            if (userId != null) {
                throw handleAuthenticationFailure(
                    userId,
                    retryResponse.code(),
                    retryResponse.errorBody()?.string()
                )
            }
            throw SecurityException("Account session revoked")
        }
        return retryResponse
    }
}
