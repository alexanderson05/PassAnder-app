package com.example

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.example.crypto.AesGcmLocalDataProtector
import com.example.crypto.BiometricWrappedVek
import com.example.crypto.EncryptedEnvelope
import com.example.crypto.KdfParams
import com.example.crypto.KeystoreManager
import com.example.crypto.PassAnderCryptoEngine
import com.example.crypto.QrPairingRequest
import com.example.crypto.SecureLogger
import com.example.crypto.ZeroKnowledgeException
import com.example.crypto.WrappedVaultKeyBundle
import com.example.data.local.DeviceCacheEntity
import com.example.data.local.PassAnderDatabase
import com.example.data.local.PreferencesStore
import com.example.data.local.SecurityEventEntity
import com.example.data.local.SupportTicketEntity
import com.example.data.remote.AuthSessionResponseDto
import com.example.data.remote.DeviceDto
import com.example.data.remote.DeviceListResponseDto
import com.example.data.remote.EmergencyLockRequestDto
import com.example.data.remote.EmergencyLockResponseDto
import com.example.data.remote.LoginRequestDto
import com.example.data.remote.LogoutResponseDto
import com.example.data.remote.PairingAckResponseDto
import com.example.data.remote.PairingCompleteRequestDto
import com.example.data.remote.PairingInitiateRequestDto
import com.example.data.remote.PairingInitiateResponseDto
import com.example.data.remote.PairingStatusResponseDto
import com.example.data.remote.PassAnderApiService
import com.example.data.remote.RefreshRequestDto
import com.example.data.remote.RegisterRequestDto
import com.example.data.remote.RegisterResponseDto
import com.example.data.remote.RemoteVaultRecordDto
import com.example.data.remote.ResendVerificationRequestDto
import com.example.data.remote.ResendVerificationResponseDto
import com.example.data.remote.RevokeDeviceResponseDto
import com.example.data.remote.RemoveDeviceResponseDto
import com.example.data.remote.SecurityNotificationCursorDto
import com.example.data.remote.SecurityEventListResponseDto
import com.example.data.remote.SecurityNotificationDto
import com.example.data.remote.SecurityNotificationListResponseDto
import com.example.data.remote.SupportTicketDto
import com.example.data.remote.SupportTicketListResponseDto
import com.example.data.remote.SupportTicketRequestDto
import com.example.data.remote.SyncAppliedRecordDto
import com.example.data.remote.SyncConflictDto
import com.example.data.remote.SyncRequestDto
import com.example.data.remote.SyncResponseDto
import com.example.data.remote.TotpCodeRequestDto
import com.example.data.remote.TotpSetupResponseDto
import com.example.data.remote.TotpStatusResponseDto
import com.example.data.remote.VaultKeyBundleDto
import com.example.data.remote.VerifyEmailRequestDto
import com.example.data.remote.VerifyEmailResponseDto
import com.example.data.repository.AccountSessionRestoreOutcome
import com.example.data.repository.SyncState
import com.example.data.repository.VaultRepository
import com.example.domain.model.EntryType
import com.example.domain.model.SyncStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.decodeFromString
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response
import java.io.File
import java.io.IOException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class SecurityRemediationTest {

    private lateinit var context: Context
    private lateinit var db: PassAnderDatabase
    private lateinit var tokenProtector: AesGcmLocalDataProtector
    private lateinit var metaProtector: AesGcmLocalDataProtector
    private lateinit var prefs: PreferencesStore
    private lateinit var fakeApi: RemediationFakeApi
    private lateinit var repository: VaultRepository

    private val fastKdf = KdfParams(memoryKiB = 4096, iterations = 1, parallelism = 1, outputLengthBytes = 32)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, PassAnderDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        tokenProtector = AesGcmLocalDataProtector()
        metaProtector = AesGcmLocalDataProtector()
        prefs = PreferencesStore(context, tokenProtector)
        fakeApi = RemediationFakeApi()
        repository = VaultRepository(
            context = context,
            db = db,
            preferencesStore = prefs,
            keystoreManager = KeystoreManager(),
            metadataProtector = metaProtector,
            apiProvider = { fakeApi }
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `FCM token registration is authenticated, encrypted locally, and replaces refreshed tokens`() = runTest {
        prefs.ensureDeviceId()
        prefs.clearStoredFcmToken()
        prefs.setAccountSession(
            userId = "usr_fcm",
            email = "fcm@passander.test",
            emailVerified = true,
            totpEnabled = false,
            offlineOnly = false,
            accessToken = "jwt_access_fcm",
            refreshToken = "jwt_refresh_fcm"
        )
        val session = prefs.preferences.first()
        assertEquals("usr_fcm", session.activeUserId)
        assertFalse(session.offlineOnlyMode)
        assertEquals("jwt_access_fcm", session.accessToken)
        assertFalse(prefs.isFcmTokenRegistered())

        repository.registerFcmToken("registration-token-one")
        assertEquals("registration-token-one", fakeApi.registeredFcmToken)
        assertEquals("Bearer jwt_access_fcm", fakeApi.lastFcmRegistrationBearer)
        assertEquals(1, fakeApi.fcmRegistrationCalls)
        assertTrue(prefs.isFcmTokenRegistered())
        assertEquals("registration-token-one", prefs.getStoredFcmToken())

        repository.registerFcmToken("registration-token-one")
        assertEquals(1, fakeApi.fcmRegistrationCalls)
        repository.registerFcmToken("registration-token-two")
        assertEquals("registration-token-two", fakeApi.registeredFcmToken)
        assertEquals(2, fakeApi.fcmRegistrationCalls)
    }

    @Test
    fun `emergency lock blocks offline biometrics across restarts and requires fresh master password`() = runTest {
        prefs.setAccountSession(
            userId = "usr_emerg",
            email = "emerg@passander.test",
            emailVerified = true,
            totpEnabled = false,
            offlineOnly = false,
            accessToken = "jwt_secret_access_1",
            refreshToken = "jwt_secret_refresh_1"
        )
        repository.initializeMasterPassword("MasterEmerg#2026!".toCharArray(), fastKdf).getOrThrow()

        // Simulate enrolled biometric key metadata & enabled preference
        val meta = db.vaultDao().getVaultKeyMetadata("usr_emerg")!!
        db.vaultDao().upsertVaultKeyMetadata(
            meta.copy(
                biometricCiphertextBase64 = "fake_ct",
                biometricIvBase64 = "fake_iv",
                biometricAad = KeystoreManager.expectedBiometricAad("usr_emerg")
            )
        )
        prefs.setBiometricEnabled(true)
        assertTrue(prefs.preferences.first().biometricEnabled)

        // Trigger emergency lock (even when offline/backend unreachable)
        fakeApi.failEmergencyLock = true
        repository.triggerEmergencyLock(revokeOtherDevices = true).getOrThrow()

        assertFalse(repository.isVaultUnlocked.value)
        assertNull(prefs.preferences.first().accessToken)
        assertNull(prefs.preferences.first().refreshToken)
        assertFalse(prefs.preferences.first().biometricEnabled)
        assertTrue(prefs.preferences.first().emergencyLockActive)

        // Recreate PreferencesStore & VaultRepository (simulating full app restart offline)
        val restartedPrefs = PreferencesStore(context, tokenProtector)
        val restartedRepo = VaultRepository(
            context = context,
            db = db,
            preferencesStore = restartedPrefs,
            keystoreManager = KeystoreManager(),
            metadataProtector = metaProtector,
            apiProvider = { fakeApi }
        )
        assertFalse(restartedRepo.canUseBiometricUnlock())

        // Attempting biometric cipher creation or unlock while emergencyLockActive must fail
        val aesKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val dummyCipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, aesKey)
        }
        val bioUnlockRes = restartedRepo.unlockWithBiometricCipher(dummyCipher)
        assertTrue(bioUnlockRes.isFailure)

        // Only fresh Master Password unlock clears emergencyLockActive
        restartedRepo.unlockWithMasterPassword("MasterEmerg#2026!".toCharArray()).getOrThrow()
        assertFalse(restartedPrefs.preferences.first().emergencyLockActive)
        assertTrue(restartedRepo.isVaultUnlocked.value)
    }

    @Test
    fun `token storage encrypts bearer and refresh tokens and fails closed on key invalidation`() = runTest {
        prefs.ensureDeviceId()
        prefs.setAccountSession(
            userId = "usr_tok",
            email = "tok@passander.test",
            emailVerified = true,
            totpEnabled = false,
            offlineOnly = false,
            accessToken = "secret_access_token_xyz",
            refreshToken = "secret_refresh_token_abc"
        )

        val loaded = prefs.preferences.first()
        assertEquals("secret_access_token_xyz", loaded.accessToken)
        assertEquals("secret_refresh_token_abc", loaded.refreshToken)

        // Inspect raw DataStore file on disk: must contain ZERO plaintext tokens
        val dsFile = File(context.filesDir, "datastore/passander_prefs.preferences_pb")
        assertTrue(dsFile.exists())
        val rawBytesText = String(dsFile.readBytes())
        assertFalse(rawBytesText.contains("secret_access_token_xyz"))
        assertFalse(rawBytesText.contains("secret_refresh_token_abc"))

        // Rotate/invalidate local key -> decrypt fails closed (null tokens, no plaintext fallback)
        tokenProtector.rotateOrInvalidateKey(null)
        val invalidated = prefs.preferences.first()
        assertNull(invalidated.accessToken)
        assertNull(invalidated.refreshToken)
    }

    @Test
    fun `restored cloud session stays authenticated while vault remains locked`() = runTest {
        prefs.ensureDeviceId()
        prefs.setAccountSession(
            userId = "usr_persist",
            email = "persist@passander.test",
            emailVerified = true,
            totpEnabled = false,
            offlineOnly = false,
            accessToken = "persist_access",
            refreshToken = "persist_refresh"
        )
        repository.initializeMasterPassword("PersistMaster#2026!".toCharArray(), fastKdf).getOrThrow()
        repository.lockVault()

        assertEquals(AccountSessionRestoreOutcome.Ready, repository.restoreAccountSession())
        assertEquals(0, fakeApi.refreshCalls)
        assertEquals("persist_access", prefs.preferences.first().accessToken)
        assertEquals("persist_refresh", prefs.preferences.first().refreshToken)

        val restartedRepository = VaultRepository(
            context = context,
            db = db,
            preferencesStore = PreferencesStore(context, tokenProtector),
            keystoreManager = KeystoreManager(),
            metadataProtector = metaProtector,
            apiProvider = { fakeApi }
        )
        assertFalse(restartedRepository.isVaultUnlocked.value)
        assertEquals("usr_persist", restartedRepository.getCurrentPreferences().activeUserId)
        assertTrue(restartedRepository.hasVaultInitializedFlow.first())
        restartedRepository.unlockWithMasterPassword("PersistMaster#2026!".toCharArray()).getOrThrow()
        assertTrue(restartedRepository.isVaultUnlocked.value)
    }

    @Test
    fun `expired access token is refreshed and encrypted token pair is replaced`() = runTest {
        prefs.ensureDeviceId()
        prefs.setAccountSession(
            userId = "usr_refresh",
            email = "refresh@passander.test",
            emailVerified = true,
            totpEnabled = false,
            offlineOnly = false,
            accessToken = "expired_access",
            refreshToken = "valid_refresh"
        )
        fakeApi.deviceValidationCode = 401
        fakeApi.refreshedSession = AuthSessionResponseDto(
            "usr_refresh", "refresh@passander.test", true, false,
            "new_access", "new_refresh", 3600L, false, null
        )

        assertEquals(AccountSessionRestoreOutcome.Ready, repository.restoreAccountSession())
        assertEquals(1, fakeApi.refreshCalls)
        assertEquals("valid_refresh", fakeApi.lastRefreshRequest?.refreshToken)
        val restored = prefs.preferences.first()
        assertEquals("new_access", restored.accessToken)
        assertEquals("new_refresh", restored.refreshToken)
    }

    @Test
    fun `revoked refresh token clears account session and requires login`() = runTest {
        prefs.ensureDeviceId()
        prefs.setAccountSession(
            userId = "usr_revoked",
            email = "revoked@passander.test",
            emailVerified = true,
            totpEnabled = false,
            offlineOnly = false,
            accessToken = "expired_access",
            refreshToken = "revoked_refresh"
        )
        fakeApi.deviceValidationCode = 401
        fakeApi.refreshResponseCode = 401

        assertEquals(AccountSessionRestoreOutcome.LoginRequired, repository.restoreAccountSession())
        val cleared = prefs.preferences.first()
        assertNull(cleared.activeUserId)
        assertNull(cleared.accessToken)
        assertNull(cleared.refreshToken)
        assertFalse(repository.isVaultUnlocked.value)
    }

    @Test
    fun `explicit account logout revokes session and clears locally persisted tokens`() = runTest {
        prefs.ensureDeviceId()
        prefs.setAccountSession(
            userId = "usr_logout",
            email = "logout@passander.test",
            emailVerified = true,
            totpEnabled = false,
            offlineOnly = false,
            accessToken = "logout_access",
            refreshToken = "logout_refresh"
        )
        repository.initializeMasterPassword("LogoutMaster#2026!".toCharArray(), fastKdf).getOrThrow()

        repository.signOutAccount()

        assertEquals("Bearer logout_access", fakeApi.lastLogoutBearer)
        assertFalse(repository.isVaultUnlocked.value)
        val cleared = prefs.preferences.first()
        assertNull(cleared.activeUserId)
        assertNull(cleared.accessToken)
        assertNull(cleared.refreshToken)
    }

    @Test
    fun `logout reports server revocation failure while preserving encrypted vault data`() = runTest {
        prefs.ensureDeviceId()
        prefs.setAccountSession(
            userId = "usr_logout_failure",
            email = "logout-failure@passander.test",
            emailVerified = true,
            totpEnabled = false,
            offlineOnly = false,
            accessToken = "logout_failure_access",
            refreshToken = "logout_failure_refresh"
        )
        repository.initializeMasterPassword("LogoutFailure#2026!".toCharArray(), fastKdf).getOrThrow()
        fakeApi.logoutResponseCode = 503

        val result = repository.signOutAccount()

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("revocation could not be confirmed") == true)
        val cleared = prefs.preferences.first()
        assertNull(cleared.activeUserId)
        assertNull(cleared.accessToken)
        assertNull(cleared.refreshToken)
        assertNotNull(db.vaultDao().getVaultKeyMetadata("usr_logout_failure"))
    }

    @Test
    fun `notification onboarding and category preferences persist across store recreation`() = runTest {
        prefs.setNotificationOnboardingComplete()
        prefs.setNotificationCategory("NEW_DEVICE_LOGIN", false)
        prefs.setNotificationCategory("VAULT_ITEM_DELETED", false)

        val restored = PreferencesStore(context, tokenProtector).preferences.first()
        assertTrue(restored.notificationOnboardingComplete)
        assertFalse(restored.notifyNewDeviceLogins)
        assertFalse(restored.notifyDeletions)
        assertTrue(restored.notifyVaultUnlocks)
    }

    @Test
    fun `remote notifications are stored idempotently and read state is acknowledged`() = runTest {
        prefs.setAccountSession(
            userId = "usr_notify",
            email = "notify@passander.test",
            emailVerified = true,
            totpEnabled = false,
            offlineOnly = false,
            accessToken = "notify_access",
            refreshToken = "notify_refresh"
        )
        fakeApi.notificationsToReturn = listOf(
            SecurityNotificationDto(
                id = "evt_remote_1",
                eventType = "NEW_DEVICE_LOGIN",
                deviceId = "dev_other",
                deviceName = "Other phone",
                description = "A new device signed in.",
                createdAt = System.currentTimeMillis(),
                isRead = false,
                highPriority = false
            )
        )

        val firstPoll = repository.syncSecurityNotifications()
        assertEquals(1, firstPoll.size)
        assertEquals("Other phone", firstPoll.single().deviceName)
        assertFalse(db.vaultDao().getSecurityEvent("usr_notify", "evt_remote_1")!!.isRead)

        assertTrue(repository.syncSecurityNotifications().isEmpty())
        repository.markSecurityNotificationRead("evt_remote_1").getOrThrow()
        val readEvent = db.vaultDao().getSecurityEvent("usr_notify", "evt_remote_1")!!
        assertTrue(readEvent.isRead)
        assertFalse(readEvent.readReceiptPending)
        assertEquals(listOf("evt_remote_1"), fakeApi.readNotificationIds)
    }

    @Test
    fun `same timestamp notifications resume after the persisted compound cursor`() = runTest {
        prefs.setAccountSession(
            userId = "usr_notify_cursor",
            email = "cursor@passander.test",
            emailVerified = true,
            totpEnabled = false,
            offlineOnly = false,
            accessToken = "cursor_access",
            refreshToken = "cursor_refresh"
        )
        val timestamp = 1_700_000_000_000L
        prefs.setLastSecurityNotificationCursor(timestamp, "evt_a")
        fakeApi.notificationsToReturn = listOf(
            SecurityNotificationDto(
                id = "evt_a",
                eventType = "NEW_DEVICE_LOGIN",
                deviceId = "dev_other",
                deviceName = "Other phone",
                description = "A new device signed in.",
                createdAt = timestamp,
                isRead = false,
                highPriority = false
            ),
            SecurityNotificationDto(
                id = "evt_b",
                eventType = "VAULT_UNLOCKED",
                deviceId = "dev_other",
                deviceName = "Other phone",
                description = "The vault was unlocked.",
                createdAt = timestamp,
                isRead = false,
                highPriority = false
            )
        )

        val retrieved = repository.syncSecurityNotifications()

        assertEquals(listOf("evt_b"), retrieved.map { it.id })
        val cursor = prefs.preferences.first()
        assertEquals(timestamp, cursor.lastSecurityNotificationTimestamp)
        assertEquals("evt_b", cursor.lastSecurityNotificationId)
    }

    @Test
    fun `legacy timestamp-only notification cursor replays its boundary`() = runTest {
        prefs.setAccountSession(
            userId = "usr_notify_legacy",
            email = "legacy@passander.test",
            emailVerified = true,
            totpEnabled = false,
            offlineOnly = false,
            accessToken = "legacy_access",
            refreshToken = "legacy_refresh"
        )
        val timestamp = 1_700_000_000_000L
        prefs.setLastSecurityNotificationTimestamp(timestamp)
        fakeApi.notificationsToReturn = listOf(
            SecurityNotificationDto(
                id = "evt_boundary",
                eventType = "NEW_DEVICE_LOGIN",
                deviceId = "dev_other",
                deviceName = "Other phone",
                description = "A new device signed in.",
                createdAt = timestamp,
                isRead = false,
                highPriority = false
            )
        )

        val retrieved = repository.syncSecurityNotifications()

        assertEquals(listOf("evt_boundary"), retrieved.map { it.id })
        assertEquals("evt_boundary", prefs.preferences.first().lastSecurityNotificationId)
    }

    @Test
    fun `vault unlock event is queued with stable id until server accepts it`() = runTest {
        prefs.ensureDeviceId()
        prefs.setAccountSession(
            userId = "usr_unlock_event",
            email = "unlock@passander.test",
            emailVerified = true,
            totpEnabled = false,
            offlineOnly = false,
            accessToken = "unlock_access",
            refreshToken = "unlock_refresh"
        )
        val master = "UnlockEvent#2026!".toCharArray()
        repository.initializeMasterPassword(master.copyOf(), fastKdf).getOrThrow()
        repository.lockVault()
        repository.unlockWithMasterPassword(master.copyOf()).getOrThrow()
        val pending = db.vaultDao().getPendingVaultUnlockEvents("usr_unlock_event").single()

        repository.syncSecurityNotifications()

        assertEquals("VAULT_UNLOCKED", fakeApi.reportedSecurityEvents.single().eventType)
        assertEquals(pending.id, fakeApi.reportedSecurityEvents.single().eventId)
        assertTrue(db.vaultDao().getPendingVaultUnlockEvents("usr_unlock_event").isEmpty())
        master.fill('\u0000')
    }

    @Test
    fun `server session revocation locks vault and requires account authentication without deleting encrypted records`() = runTest {
        prefs.ensureDeviceId()
        prefs.setAccountSession(
            userId = "usr_revoked_runtime",
            email = "runtime@passander.test",
            emailVerified = true,
            totpEnabled = false,
            offlineOnly = true,
            accessToken = null,
            refreshToken = null
        )
        repository.initializeMasterPassword("RuntimeMaster#2026!".toCharArray(), fastKdf).getOrThrow()
        val saved = repository.saveEntry(
            existingId = null,
            entryType = EntryType.WEBSITE,
            title = "Safe local test item",
            username = "",
            secret = "not-a-real-credential",
            host = "",
            notes = "",
            folder = "Personal",
            category = "Test",
            tags = emptyList(),
            isFavorite = false
        ).getOrThrow()
        val encryptedBefore = db.vaultDao().getEntryById("usr_revoked_runtime", saved.id)!!.encryptedEnvelopeJson

        repository.lockVault()
        prefs.setAccountSession(
            userId = "usr_revoked_runtime",
            email = "runtime@passander.test",
            emailVerified = true,
            totpEnabled = false,
            offlineOnly = false,
            accessToken = "revoked_access",
            refreshToken = "revoked_refresh"
        )
        fakeApi.deviceValidationCode = 401
        fakeApi.refreshResponseCode = 401
        assertTrue(repository.refreshDevicesAndEvents().isFailure)

        assertFalse(repository.isVaultUnlocked.value)
        assertTrue(prefs.preferences.first().accountReauthenticationRequired)
        assertEquals("usr_revoked_runtime", prefs.preferences.first().activeUserId)
        assertNull(prefs.preferences.first().accessToken)
        assertEquals(encryptedBefore, db.vaultDao().getEntryById("usr_revoked_runtime", saved.id)!!.encryptedEnvelopeJson)
    }

    @Test
    fun `temporary session validation failure preserves encrypted session for offline vault use`() = runTest {
        prefs.ensureDeviceId()
        prefs.setAccountSession(
            userId = "usr_offline_restore",
            email = "offline@passander.test",
            emailVerified = true,
            totpEnabled = false,
            offlineOnly = false,
            accessToken = "offline_access",
            refreshToken = "offline_refresh"
        )
        repository.initializeMasterPassword("OfflineRestore#2026!".toCharArray(), fastKdf).getOrThrow()
        repository.lockVault()
        fakeApi.failDeviceValidation = true

        assertTrue(repository.restoreAccountSession() is AccountSessionRestoreOutcome.TemporarilyUnavailable)
        val preserved = prefs.preferences.first()
        assertEquals("usr_offline_restore", preserved.activeUserId)
        assertEquals("offline_access", preserved.accessToken)
        assertEquals("offline_refresh", preserved.refreshToken)
        assertFalse(repository.isVaultUnlocked.value)
        repository.unlockWithMasterPassword("OfflineRestore#2026!".toCharArray()).getOrThrow()
        assertTrue(repository.isVaultUnlocked.value)
    }

    @Test
    fun `biometric unwrap failure keeps vault locked and master password remains fallback`() = runTest {
        prefs.setAccountSession(
            userId = "usr_bio_flow",
            email = "bio@passander.test",
            emailVerified = true,
            totpEnabled = false,
            offlineOnly = true,
            accessToken = null,
            refreshToken = null
        )
        val masterPassword = "BioFallback#2026!".toCharArray()
        repository.initializeMasterPassword(masterPassword.copyOf(), fastKdf).getOrThrow()

        val metadata = db.vaultDao().getVaultKeyMetadata("usr_bio_flow")!!
        val masterWrapped = kotlinx.serialization.json.Json.decodeFromString<WrappedVaultKeyBundle>(
            metadata.wrappedKeyBundleJson
        )
        val vek = PassAnderCryptoEngine.unwrapVekWithMasterPassword(
            masterWrapped,
            masterPassword.copyOf()
        )
        val aesKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val encryptCipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, aesKey)
        }
        val validBiometricBlob = repository.keystoreManager.wrapVekWithAuthenticatedCipher(
            "usr_bio_flow",
            vek,
            encryptCipher
        )
        vek.fill(0)
        val enrolledMetadata = metadata.copy(
            biometricCiphertextBase64 = validBiometricBlob.ciphertextBase64,
            biometricIvBase64 = validBiometricBlob.ivBase64,
            biometricAad = validBiometricBlob.aad
        )
        db.vaultDao().upsertVaultKeyMetadata(enrolledMetadata)
        prefs.setBiometricEnabled(true)
        repository.lockVault()

        val tamperedBytes = PassAnderCryptoEngine.decodeBase64Url(validBiometricBlob.ciphertextBase64)
        tamperedBytes[0] = (tamperedBytes[0].toInt() xor 1).toByte()
        db.vaultDao().upsertVaultKeyMetadata(
            enrolledMetadata.copy(
                biometricCiphertextBase64 = PassAnderCryptoEngine.encodeBase64Url(tamperedBytes)
            )
        )
        val failedCipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(
                Cipher.DECRYPT_MODE,
                aesKey,
                GCMParameterSpec(
                    128,
                    PassAnderCryptoEngine.decodeBase64Url(validBiometricBlob.ivBase64)
                )
            )
        }
        assertTrue(repository.unlockWithBiometricCipher(failedCipher).isFailure)
        assertFalse(repository.isVaultUnlocked.value)
        repository.unlockWithMasterPassword(masterPassword.copyOf()).getOrThrow()
        assertTrue(repository.isVaultUnlocked.value)

        repository.lockVault()
        db.vaultDao().upsertVaultKeyMetadata(enrolledMetadata)
        val validCipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(
                Cipher.DECRYPT_MODE,
                aesKey,
                GCMParameterSpec(
                    128,
                    PassAnderCryptoEngine.decodeBase64Url(validBiometricBlob.ivBase64)
                )
            )
        }
        assertTrue(repository.unlockWithBiometricCipher(validCipher).isSuccess)
        assertTrue(repository.isVaultUnlocked.value)
        masterPassword.fill('\u0000')
    }

    @Test
    fun `disabling biometric quick unlock preserves encrypted vault entries`() = runTest {
        prefs.setAccountSession(
            userId = "usr_bio_disable",
            email = "bio-disable@passander.test",
            emailVerified = true,
            totpEnabled = false,
            offlineOnly = true,
            accessToken = null,
            refreshToken = null
        )
        repository.initializeMasterPassword("BioDisable#2026!".toCharArray(), fastKdf).getOrThrow()
        val entry = repository.saveEntry(
            existingId = null,
            entryType = EntryType.API_KEY,
            title = "Disposable test item",
            username = "",
            secret = "test-only",
            host = "",
            notes = "",
            folder = "Personal",
            category = "Test",
            tags = emptyList(),
            isFavorite = false
        ).getOrThrow()
        val storedBefore = db.vaultDao().getEntryById("usr_bio_disable", entry.id)!!
        val keyMetadata = db.vaultDao().getVaultKeyMetadata("usr_bio_disable")!!
        db.vaultDao().upsertVaultKeyMetadata(
            keyMetadata.copy(
                biometricCiphertextBase64 = "test-wrapped-key",
                biometricIvBase64 = "test-iv",
                biometricAad = KeystoreManager.expectedBiometricAad("usr_bio_disable")
            )
        )
        prefs.setBiometricEnabled(true)

        repository.disableBiometricUnlock()

        val storedAfter = db.vaultDao().getEntryById("usr_bio_disable", entry.id)!!
        assertEquals(storedBefore.encryptedEnvelopeJson, storedAfter.encryptedEnvelopeJson)
        assertEquals(storedBefore.version, storedAfter.version)
        assertTrue(db.vaultDao().getVaultKeyMetadata("usr_bio_disable")!!.biometricCiphertextBase64 == null)
        assertFalse(prefs.preferences.first().biometricEnabled)
    }

    @Test
    fun `qr pairing enforces expiration and binds ciphertext to target device and expiration`() {
        val vek = PassAnderCryptoEngine.generateVaultEncryptionKey()
        val bundle = PassAnderCryptoEngine.wrapVekWithMasterPassword(
            vek = vek,
            masterPassword = "QrMaster#2026!".toCharArray(),
            vaultId = "vault_qr_1",
            kdfParams = fastKdf
        )
        val keyPair = PassAnderCryptoEngine.generateX25519KeyPair()
        val nonce = PassAnderCryptoEngine.encodeBase64Url(PassAnderCryptoEngine.generateRandomBytes(16))
        val now = 1_800_000_000_000L

        val validReq = QrPairingRequest(
            version = 1,
            pairingId = "pair_exp_test",
            targetDeviceId = "dev_new",
            targetDeviceName = "Pixel 9",
            ephemeralPublicKey = keyPair.publicKeyBase64(),
            pairingNonce = nonce,
            expiresAtEpochMs = now + 120_000L
        )
        val encrypted = PassAnderCryptoEngine.encryptVekForQrPairing(vek, bundle, validReq, nowMillis = now)

        // Expired QR request fails before encryption
        val expiredReq = validReq.copy(expiresAtEpochMs = now - 1L)
        assertThrows(ZeroKnowledgeException::class.java) {
            PassAnderCryptoEngine.encryptVekForQrPairing(vek, bundle, expiredReq, nowMillis = now)
        }

        // Expired bundle fails decryption even with valid private key
        assertThrows(ZeroKnowledgeException::class.java) {
            PassAnderCryptoEngine.decryptVekFromQrPairing(
                encryptedBundle = encrypted,
                myPrivateKeyBytes = keyPair.privateKeyBytes,
                pairingNonceBase64 = nonce,
                myDeviceId = "dev_new",
                nowMillis = now + 120_001L
            )
        }

        // Tampering expiration timestamp fails AEAD check
        val tamperedExpiry = encrypted.copy(expiresAtEpochMs = validReq.expiresAtEpochMs + 1000L)
        assertThrows(ZeroKnowledgeException::class.java) {
            PassAnderCryptoEngine.decryptVekFromQrPairing(
                encryptedBundle = tamperedExpiry,
                myPrivateKeyBytes = keyPair.privateKeyBytes,
                pairingNonceBase64 = nonce,
                myDeviceId = "dev_new",
                nowMillis = now
            )
        }
    }

    @Test
    fun `offline multiple edits preserve crypto AAD version and server baseVersion separately`() = runTest {
        prefs.setAccountSession(
            userId = "usr_sync",
            email = "sync@passander.test",
            emailVerified = true,
            totpEnabled = false,
            offlineOnly = false,
            accessToken = null,
            refreshToken = null
        )
        repository.initializeMasterPassword("SyncMaster#2026!".toCharArray(), fastKdf).getOrThrow()

        // Create entry offline, edit twice more offline before first sync
        val e1 = repository.saveEntry(
            null, EntryType.WEBSITE, "Bank", "user1", "Pass#One!1",
            "https://bank.example", "n1", "Finance", "Banking", listOf("bank"), false
        ).getOrThrow()
        repository.saveEntry(
            e1.id, EntryType.WEBSITE, "Bank", "user1", "Pass#Two!2",
            "https://bank.example", "n2", "Finance", "Banking", listOf("bank"), false
        ).getOrThrow()
        repository.saveEntry(
            e1.id, EntryType.WEBSITE, "Bank", "user1", "Pass#Three!3",
            "https://bank.example", "n3", "Finance", "Banking", listOf("bank"), true
        ).getOrThrow()

        val rawBeforeSync = db.vaultDao().getEntryById("usr_sync", e1.id)!!
        assertEquals(3, rawBeforeSync.version) // 3 local crypto edits
        assertEquals(0, rawBeforeSync.syncedVersion) // never synced yet!

        // Reconnect and sync (concurrent calls serialized via Mutex)
        prefs.updateTokens("acc_sync", "ref_sync")
        val syncJobs = listOf(
            async { repository.syncWithBackend() },
            async { repository.syncWithBackend() }
        )
        syncJobs.awaitAll().forEach { it.getOrThrow() }

        val rawAfterSync = db.vaultDao().getEntryById("usr_sync", e1.id)!!
        assertEquals(3, rawAfterSync.version)
        assertEquals(1, rawAfterSync.syncedVersion) // server bumped 0 -> 1 cleanly!
        assertEquals(SyncStatus.SYNCED, rawAfterSync.syncStatus)
        assertEquals("Pass#Three!3", repository.decryptEntryById(e1.id).getOrThrow().secret)
    }

    @Test
    fun `offline master password rotation marks pendingCloudUpload and flushes on next sync`() = runTest {
        prefs.setAccountSession(
            userId = "usr_rot",
            email = "rot@passander.test",
            emailVerified = true,
            totpEnabled = false,
            offlineOnly = false,
            accessToken = "acc_rot",
            refreshToken = "ref_rot"
        )
        repository.initializeMasterPassword("InitialMaster#2026!".toCharArray(), fastKdf).getOrThrow()
        assertEquals(1, fakeApi.storedBundle?.keyVersion)

        // Simulate offline during Master Password rotation
        prefs.updateTokens(null, null)
        repository.changeMasterPassword(
            "InitialMaster#2026!".toCharArray(),
            "RotatedMaster#2026!".toCharArray()
        ).getOrThrow()

        val metaAfterOfflineRotate = db.vaultDao().getVaultKeyMetadata("usr_rot")!!
        assertTrue(metaAfterOfflineRotate.pendingCloudUpload)
        assertEquals(1, metaAfterOfflineRotate.cloudKeyVersion)

        // Reconnect -> sync pushes rotated version 2 bundle before sync completes
        prefs.updateTokens("acc_rot", "ref_rot")
        repository.syncWithBackend().getOrThrow()

        val metaAfterSync = db.vaultDao().getVaultKeyMetadata("usr_rot")!!
        assertFalse(metaAfterSync.pendingCloudUpload)
        assertEquals(2, metaAfterSync.cloudKeyVersion)
        assertEquals(2, fakeApi.storedBundle?.keyVersion)
    }

    @Test
    fun `sensitive memory protection redacts list summaries and encrypts Room metadata tables`() = runTest {
        prefs.setAccountSession(
            userId = "usr_mem",
            email = "mem@passander.test",
            emailVerified = true,
            totpEnabled = false,
            offlineOnly = false,
            accessToken = "acc_mem",
            refreshToken = "ref_mem"
        )
        repository.initializeMasterPassword("MemoryGuard#2026!".toCharArray(), fastKdf).getOrThrow()
        val saved = repository.saveEntry(
            null, EntryType.API_KEY, "Stripe Live", "ops@corp", "sk_live_SensitiveSecret999",
            "https://stripe.com", "Top secret deployment note", "Work", "API", emptyList(), false
        ).getOrThrow()

        // Summary list must not hold secret or notes in memory
        val summary = repository.decryptedEntries.value.single()
        assertEquals("", summary.secret)
        assertEquals("", summary.notes)
        assertTrue(summary.hasSecret)

        // On-demand decryption yields full secret
        val full = repository.decryptEntryById(saved.id).getOrThrow()
        assertEquals("sk_live_SensitiveSecret999", full.secret)
        assertEquals("Top secret deployment note", full.notes)

        // Audit report still caught weak/outdated metrics from full payloads
        assertEquals(1, repository.auditReport.value.totalChecked)

        // Security events & support tickets stored in Room are AEAD ciphertext, not plaintext
        val ticket = repository.submitSupportTicket(
            "Locked Account",
            "ACCOUNT_ACCESS",
            "My secret description shouldn't sit plaintext in SQLite"
        ).getOrThrow()
        assertEquals("My secret description shouldn't sit plaintext in SQLite", ticket.description)

        val rawTickets = db.vaultDao().observeSupportTickets("usr_mem").first()
        assertTrue(rawTickets.single().description.startsWith("enc:v1:"))
        assertFalse(rawTickets.single().description.contains("plaintext in SQLite"))
        assertTrue(rawTickets.single().accountEmail.startsWith("enc:v1:"))

        val rawEvents = db.vaultDao().observeSecurityEvents("usr_mem").first()
        assertTrue(rawEvents.isNotEmpty())
        assertTrue(rawEvents.all { it.description.startsWith("enc:v1:") })
    }

    @Test
    fun `secure logger redacts bearer tokens emails and secret fields`() {
        val sample = "Auth Bearer eyJhbGciOiJIUzI1NiJ9.payload.sig email user@example.com " +
            """{"password":"MyPassword123","refreshToken":"rt_secret_val"}"""
        val sanitized = SecureLogger.sanitize(sample)
        assertFalse(sanitized.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse(sanitized.contains("user@example.com"))
        assertFalse(sanitized.contains("MyPassword123"))
        assertFalse(sanitized.contains("rt_secret_val"))
    }

    @Test
    fun `room migrations preserve entries and security event history`() = runTest {
        val sdb = db.openHelper.writableDatabase
        listOf(
            "encrypted_vault_entries",
            "vault_key_metadata",
            "cached_devices",
            "security_events",
            "support_tickets"
        ).forEach { sdb.execSQL("DROP TABLE IF EXISTS $it") }
        run {
            sdb.execSQL(
                """
                CREATE TABLE IF NOT EXISTS encrypted_vault_entries (
                    id TEXT NOT NULL PRIMARY KEY,
                    userId TEXT NOT NULL,
                    version INTEGER NOT NULL,
                    encryptedEnvelopeJson TEXT NOT NULL,
                    deleted INTEGER NOT NULL,
                    syncStatus TEXT NOT NULL,
                    updatedAt INTEGER NOT NULL,
                    conflictRemoteEnvelopeJson TEXT,
                    conflictRemoteVersion INTEGER
                )
                """.trimIndent()
            )
            sdb.execSQL(
                """
                CREATE TABLE IF NOT EXISTS vault_key_metadata (
                    userId TEXT NOT NULL PRIMARY KEY,
                    vaultId TEXT NOT NULL,
                    wrappedKeyBundleJson TEXT NOT NULL,
                    biometricCiphertextBase64 TEXT,
                    biometricIvBase64 TEXT,
                    biometricAad TEXT,
                    isOfflineOnly INTEGER NOT NULL,
                    updatedAt INTEGER NOT NULL
                )
                """.trimIndent()
            )
            sdb.execSQL(
                """
                CREATE TABLE IF NOT EXISTS cached_devices (
                    id TEXT NOT NULL PRIMARY KEY,
                    userId TEXT NOT NULL,
                    deviceName TEXT NOT NULL,
                    deviceModel TEXT NOT NULL,
                    osVersion TEXT NOT NULL,
                    isCurrentDevice INTEGER NOT NULL,
                    isAuthorized INTEGER NOT NULL,
                    isRevoked INTEGER NOT NULL,
                    remoteLockRequired INTEGER NOT NULL,
                    lastSyncAt INTEGER,
                    createdAt INTEGER NOT NULL
                )
                """.trimIndent()
            )
            sdb.execSQL(
                """
                CREATE TABLE IF NOT EXISTS security_events (
                    id TEXT NOT NULL PRIMARY KEY,
                    userId TEXT NOT NULL,
                    eventType TEXT NOT NULL,
                    deviceId TEXT NOT NULL,
                    description TEXT NOT NULL,
                    createdAt INTEGER NOT NULL
                )
                """.trimIndent()
            )
            sdb.execSQL(
                """
                CREATE TABLE IF NOT EXISTS support_tickets (
                    id TEXT NOT NULL PRIMARY KEY,
                    userId TEXT NOT NULL,
                    accountEmail TEXT NOT NULL,
                    deviceId TEXT NOT NULL,
                    subject TEXT NOT NULL,
                    category TEXT NOT NULL,
                    description TEXT NOT NULL,
                    status TEXT NOT NULL,
                    createdAt INTEGER NOT NULL
                )
                """.trimIndent()
            )
            sdb.execSQL(
                "INSERT INTO encrypted_vault_entries VALUES ('e_synced', 'u1', 4, '{}', 0, 'SYNCED', 1000, NULL, NULL)"
            )
            sdb.execSQL(
                "INSERT INTO encrypted_vault_entries VALUES ('e_pending', 'u1', 3, '{}', 0, 'PENDING_UPLOAD', 1000, NULL, NULL)"
            )
            sdb.execSQL(
                "INSERT INTO encrypted_vault_entries VALUES ('e_tombstone_old', 'u1', 2, '{}', 1, 'SYNCED', 500, NULL, NULL)"
            )
            sdb.execSQL(
                "INSERT INTO encrypted_vault_entries VALUES ('e_tombstone_pending', 'u1', 2, '{}', 1, 'PENDING_UPLOAD', 500, NULL, NULL)"
            )
            sdb.execSQL(
                "INSERT INTO vault_key_metadata VALUES ('u1', 'v1', '{}', NULL, NULL, NULL, 0, 1000)"
            )
            sdb.execSQL(
                "INSERT INTO security_events VALUES ('evt_existing', 'u1', 'ACCOUNT_LOGIN', 'dev_old', 'Protected event', 900)"
            )
            sdb.version = 1
        }

        PassAnderDatabase.MIGRATION_1_2.migrate(sdb)
        PassAnderDatabase.MIGRATION_2_3.migrate(sdb)
        PassAnderDatabase.MIGRATION_3_4.migrate(sdb)
        val dao = db.vaultDao()
        assertEquals(4, dao.getEntryById("u1", "e_synced")!!.syncedVersion)
        assertEquals(2, dao.getEntryById("u1", "e_pending")!!.syncedVersion)
        val meta = dao.getVaultKeyMetadata("u1")!!
        assertFalse(meta.pendingCloudUpload)
        assertEquals(1, meta.cloudKeyVersion)
        val preservedEvent = dao.getSecurityEvent("u1", "evt_existing")!!
        assertEquals("Protected event", preservedEvent.description)
        assertTrue(preservedEvent.isRead)
        assertEquals("", preservedEvent.deviceName)
        assertFalse(preservedEvent.notificationHandled)
        dao.insertSecurityEvent(preservedEvent.copy(isRemote = true, isRead = false))
        assertEquals(
            listOf("evt_existing"),
            dao.getUndeliveredRemoteSecurityNotifications("u1").map { it.id }
        )
        dao.markSecurityNotificationHandled("u1", "evt_existing")
        assertTrue(dao.getUndeliveredRemoteSecurityNotifications("u1").isEmpty())

        val purgedCount = dao.purgeSyncedTombstones("u1")
        assertEquals(1, purgedCount)
        assertNull(dao.getEntryById("u1", "e_tombstone_old"))
        assertNotEquals(null, dao.getEntryById("u1", "e_tombstone_pending"))
        assertEquals(4, dao.getEntryById("u1", "e_synced")!!.version)
    }

    @Test
    fun `device revocation updates local state only after server confirmation`() = runTest {
        val userId = "usr_device_revoke"
        val currentDeviceId = prefs.ensureDeviceId()
        prefs.setAccountSession(
            userId = userId,
            email = "device@passander.test",
            emailVerified = true,
            totpEnabled = false,
            offlineOnly = false,
            accessToken = "device_access",
            refreshToken = "device_refresh"
        )
        val target = DeviceCacheEntity(
            id = "target_device",
            userId = userId,
            deviceName = "protected-name",
            deviceModel = "protected-model",
            osVersion = "protected-os",
            isCurrentDevice = false,
            isAuthorized = true,
            isRevoked = false,
            remoteLockRequired = false,
            lastSyncAt = null,
            createdAt = 1L
        )
        db.vaultDao().upsertDevices(listOf(target))

        fakeApi.revokeDeviceResponseCode = 503
        assertTrue(repository.revokeDevice(target.id).isFailure)
        assertFalse(db.vaultDao().observeDevices(userId).first().single().isRevoked)

        fakeApi.revokeDeviceResponseCode = 200
        assertTrue(repository.revokeDevice(target.id).isSuccess)
        val updated = db.vaultDao().observeDevices(userId).first().single()
        assertTrue(updated.isRevoked)
        assertFalse(updated.isAuthorized)
        assertEquals(currentDeviceId, prefs.preferences.first().deviceId)
        assertEquals(1, db.vaultDao().observeSecurityEvents(userId).first().count {
            it.eventType == "DEVICE_REVOKED"
        })
    }

    @Test
    fun `removing a revoked device requires server confirmation and preserves audit history`() = runTest {
        val userId = "usr_device_remove"
        prefs.ensureDeviceId()
        prefs.setAccountSession(
            userId = userId,
            email = "device@passander.test",
            emailVerified = true,
            totpEnabled = false,
            offlineOnly = false,
            accessToken = "device_access",
            refreshToken = "device_refresh"
        )
        val target = DeviceCacheEntity(
            id = "revoked_device",
            userId = userId,
            deviceName = "protected-name",
            deviceModel = "protected-model",
            osVersion = "protected-os",
            isCurrentDevice = false,
            isAuthorized = false,
            isRevoked = true,
            remoteLockRequired = true,
            lastSyncAt = null,
            createdAt = 1L
        )
        db.vaultDao().upsertDevices(listOf(target))
        db.vaultDao().insertSecurityEvent(
            SecurityEventEntity(
                id = "device-audit",
                userId = userId,
                eventType = "DEVICE_REVOKED",
                deviceId = target.id,
                description = "Device access revoked",
                createdAt = 2L,
                isRemote = true,
                isRead = true
            )
        )

        fakeApi.removeDeviceResponseCode = 503
        assertTrue(repository.removeRevokedDevice(target.id).isFailure)
        assertEquals(target.id, db.vaultDao().observeDevices(userId).first().single().id)

        fakeApi.removeDeviceResponseCode = 200
        assertTrue(repository.removeRevokedDevice(target.id).isSuccess)
        assertTrue(db.vaultDao().observeDevices(userId).first().isEmpty())
        assertEquals("device-audit", db.vaultDao().observeSecurityEvents(userId).first().single().id)
    }

    @Test
    fun `current device cannot be revoked or removed from the device list`() = runTest {
        val userId = "usr_device_current"
        val currentDeviceId = prefs.ensureDeviceId()
        prefs.setAccountSession(
            userId = userId,
            email = "device@passander.test",
            emailVerified = true,
            totpEnabled = false,
            offlineOnly = false,
            accessToken = "device_access",
            refreshToken = "device_refresh"
        )

        assertTrue(repository.revokeDevice(currentDeviceId).isFailure)
        assertTrue(repository.removeRevokedDevice(currentDeviceId).isFailure)
        assertNull(fakeApi.lastRevokedDeviceId)
        assertNull(fakeApi.lastRemovedDeviceId)
    }

    @Test
    fun `device refresh failure does not erase the existing device list`() = runTest {
        val userId = "usr_device_refresh"
        prefs.ensureDeviceId()
        prefs.setAccountSession(
            userId = userId,
            email = "device@passander.test",
            emailVerified = true,
            totpEnabled = false,
            offlineOnly = false,
            accessToken = "device_access",
            refreshToken = "device_refresh"
        )
        val cached = DeviceCacheEntity(
            id = "cached_device",
            userId = userId,
            deviceName = "protected-name",
            deviceModel = "protected-model",
            osVersion = "protected-os",
            isCurrentDevice = false,
            isAuthorized = true,
            isRevoked = false,
            remoteLockRequired = false,
            lastSyncAt = null,
            createdAt = 1L
        )
        db.vaultDao().upsertDevices(listOf(cached))

        fakeApi.deviceValidationCode = 503
        assertTrue(repository.refreshDevicesAndEvents().isFailure)
        assertEquals("cached_device", db.vaultDao().observeDevices(userId).first().single().id)
    }

    private class RemediationFakeApi : PassAnderApiService {
        val serverRecords = LinkedHashMap<String, RemoteVaultRecordDto>()
        var storedBundle: VaultKeyBundleDto? = null
        var failEmergencyLock = false
        var deviceValidationCode = 200
        var failDeviceValidation = false
        var revokeDeviceResponseCode = 200
        var removeDeviceResponseCode = 200
        var lastRevokedDeviceId: String? = null
        var lastRemovedDeviceId: String? = null
        var refreshResponseCode = 200
        var refreshCalls = 0
        var lastRefreshRequest: RefreshRequestDto? = null
        var lastLogoutBearer: String? = null
        var logoutResponseCode = 200
        var registeredFcmToken: String? = null
        var lastFcmRegistrationBearer: String? = null
        var fcmRegistrationCalls = 0
        var notificationsToReturn: List<SecurityNotificationDto> = emptyList()
        val reportedSecurityEvents = mutableListOf<com.example.data.remote.SecurityEventRequestDto>()
        val readNotificationIds = mutableListOf<String>()
        var refreshedSession = AuthSessionResponseDto(
            "usr_1", "u@p.test", true, false, "acc2", "ref2", 3600L, false, null
        )

        override suspend fun register(request: RegisterRequestDto) =
            Response.success(RegisterResponseDto("usr_1", request.email, false, "DEV_MODE", "123456"))

        override suspend fun verifyEmail(request: VerifyEmailRequestDto) =
            Response.success(VerifyEmailResponseDto(true, request.email))

        override suspend fun resendVerification(request: ResendVerificationRequestDto) =
            Response.success(ResendVerificationResponseDto("DEV_MODE", "123456"))

        override suspend fun login(request: LoginRequestDto) =
            Response.success(AuthSessionResponseDto("usr_1", request.email, true, false, "acc", "ref", 3600L, false, null))

        override suspend fun refresh(request: RefreshRequestDto): Response<AuthSessionResponseDto> {
            refreshCalls++
            lastRefreshRequest = request
            return if (refreshResponseCode == 200) {
                Response.success(refreshedSession)
            } else {
                Response.error(refreshResponseCode, "".toResponseBody(null))
            }
        }

        override suspend fun logout(bearer: String): Response<LogoutResponseDto> {
            lastLogoutBearer = bearer
            return if (logoutResponseCode == 200) {
                Response.success(LogoutResponseDto(true))
            } else {
                Response.error(logoutResponseCode, "".toResponseBody(null))
            }
        }

        override suspend fun setupTotp(bearer: String) =
            Response.success(TotpSetupResponseDto("JBSWY3DPEHPK3PXP", "otpauth://totp/PassAnder"))

        override suspend fun enableTotp(bearer: String, request: TotpCodeRequestDto) =
            Response.success(TotpStatusResponseDto(true))

        override suspend fun disableTotp(bearer: String, request: TotpCodeRequestDto) =
            Response.success(TotpStatusResponseDto(false))

        override suspend fun getKeyBundle(bearer: String): Response<VaultKeyBundleDto> =
            storedBundle?.let { Response.success(it) } ?: Response.error(404, "".toResponseBody(null))

        override suspend fun putKeyBundle(bearer: String, bundle: VaultKeyBundleDto): Response<VaultKeyBundleDto> {
            val current = storedBundle
            if (current != null && bundle.keyVersion <= current.keyVersion) {
                return Response.error(409, """{"error":"KEY_VERSION_CONFLICT"}""".toResponseBody(null))
            }
            storedBundle = bundle
            return Response.success(bundle)
        }

        override suspend fun syncVault(bearer: String, request: SyncRequestDto): Response<SyncResponseDto> {
            delay(20) // Encourage concurrent overlap test
            val now = System.currentTimeMillis()
            val applied = mutableListOf<SyncAppliedRecordDto>()
            val conflicts = mutableListOf<SyncConflictDto>()
            for (change in request.changes) {
                val existing = serverRecords[change.id]
                val expectedBase = existing?.version ?: 0
                if (change.baseVersion != expectedBase) {
                    conflicts += SyncConflictDto(change.id, change.baseVersion, existing!!)
                } else {
                    val nextVer = expectedBase + 1
                    serverRecords[change.id] = RemoteVaultRecordDto(
                        id = change.id,
                        version = nextVer,
                        cryptoVersion = change.cryptoVersion,
                        encryptedPayloadJson = change.encryptedPayloadJson,
                        deleted = change.deleted,
                        updatedAt = now,
                        updatedByDeviceId = "dev_test"
                    )
                    applied += SyncAppliedRecordDto(change.id, nextVer, change.cryptoVersion ?: nextVer)
                }
            }
            return Response.success(
                SyncResponseDto(
                    serverTimestamp = now,
                    appliedIds = applied.map { it.id },
                    appliedRecords = applied,
                    conflicts = conflicts,
                    remoteChanges = serverRecords.values.toList(),
                    remoteLockRequired = false
                )
            )
        }

        override suspend fun listDevices(bearer: String): Response<DeviceListResponseDto> {
            if (failDeviceValidation) throw IOException("offline test")
            return if (deviceValidationCode == 200) {
                Response.success(DeviceListResponseDto(emptyList<DeviceDto>()))
            } else {
                Response.error(deviceValidationCode, "".toResponseBody(null))
            }
        }

        override suspend fun revokeDevice(bearer: String, deviceId: String): Response<RevokeDeviceResponseDto> {
            lastRevokedDeviceId = deviceId
            return if (revokeDeviceResponseCode == 200) {
                Response.success(RevokeDeviceResponseDto(revokedDeviceId = deviceId, revokedAt = System.currentTimeMillis()))
            } else {
                Response.error(revokeDeviceResponseCode, "".toResponseBody(null))
            }
        }

        override suspend fun removeDevice(
            bearer: String,
            deviceId: String
        ): Response<RemoveDeviceResponseDto> {
            lastRemovedDeviceId = deviceId
            return if (removeDeviceResponseCode == 200) {
                Response.success(RemoveDeviceResponseDto(removedDeviceId = deviceId))
            } else {
                Response.error(removeDeviceResponseCode, "".toResponseBody(null))
            }
        }

        override suspend fun registerFcmToken(
            bearer: String,
            request: com.example.data.remote.FcmTokenRequestDto
        ): Response<com.example.data.remote.FcmTokenResponseDto> {
            registeredFcmToken = request.token
            lastFcmRegistrationBearer = bearer
            fcmRegistrationCalls++
            return Response.success(com.example.data.remote.FcmTokenResponseDto(true))
        }

        override suspend fun revokeFcmToken(bearer: String) =
            Response.success(com.example.data.remote.FcmTokenResponseDto(false))

        override suspend fun triggerEmergencyLock(bearer: String, request: EmergencyLockRequestDto): Response<EmergencyLockResponseDto> {
            if (failEmergencyLock) return Response.error(503, "".toResponseBody(null))
            return Response.success(EmergencyLockResponseDto(true, System.currentTimeMillis(), "Locked"))
        }

        override suspend fun listSecurityEvents(bearer: String) =
            Response.success(SecurityEventListResponseDto(emptyList()))

        override suspend fun reportSecurityEvent(
            bearer: String,
            request: com.example.data.remote.SecurityEventRequestDto
        ): Response<com.example.data.remote.SecurityEventCreatedResponseDto> {
            reportedSecurityEvents += request
            return Response.success(
                com.example.data.remote.SecurityEventCreatedResponseDto(true, request.eventId, System.currentTimeMillis())
            )
        }

        override suspend fun listSecurityNotifications(
            bearer: String,
            afterCreatedAt: Long?,
            afterId: String?
        ): Response<SecurityNotificationListResponseDto> {
            val events = notificationsToReturn
                .filter { event ->
                    when {
                        afterCreatedAt == null -> true
                        afterId.isNullOrBlank() -> event.createdAt >= afterCreatedAt
                        event.createdAt > afterCreatedAt -> true
                        event.createdAt == afterCreatedAt -> event.id > afterId
                        else -> false
                    }
                }
                .sortedWith(compareBy<SecurityNotificationDto> { it.createdAt }.thenBy { it.id })
            val nextCursor = events.lastOrNull()?.let { SecurityNotificationCursorDto(it.createdAt, it.id) }
            return Response.success(SecurityNotificationListResponseDto(events, nextCursor))
        }

        override suspend fun markSecurityNotificationRead(
            bearer: String,
            eventId: String
        ): Response<com.example.data.remote.SecurityNotificationReadResponseDto> {
            readNotificationIds += eventId
            notificationsToReturn = notificationsToReturn.map {
                if (it.id == eventId) it.copy(isRead = true) else it
            }
            return Response.success(com.example.data.remote.SecurityNotificationReadResponseDto(eventId, true))
        }

        override suspend fun initiatePairing(bearer: String, request: PairingInitiateRequestDto) =
            Response.success(PairingInitiateResponseDto("pair_1", System.currentTimeMillis() + 60_000L))

        override suspend fun completePairing(bearer: String, request: PairingCompleteRequestDto) =
            Response.success(PairingStatusResponseDto("pair_1", "READY", request.encryptedKeyBundleJson))

        override suspend fun fetchPairingStatus(bearer: String, pairingId: String) =
            Response.success(PairingStatusResponseDto(pairingId, "PENDING", null))

        override suspend fun ackPairing(bearer: String, pairingId: String) =
            Response.success(PairingAckResponseDto(pairingId = pairingId, status = "CONSUMED", acknowledged = true))

        override suspend fun listSupportTickets(bearer: String) =
            Response.success(SupportTicketListResponseDto(emptyList()))

        override suspend fun createSupportTicket(bearer: String, request: SupportTicketRequestDto) =
            Response.success(SupportTicketDto("tkt_1", subject = request.subject, category = request.category, description = request.description, status = "OPEN", createdAt = System.currentTimeMillis()))
    }
}
