package com.example

import android.content.ClipboardManager
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.crypto.AesGcmLocalDataProtector
import com.example.crypto.KdfParams
import com.example.crypto.KeystoreManager
import com.example.crypto.ZeroKnowledgeException
import com.example.data.local.PassAnderDatabase
import com.example.data.local.PreferencesStore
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
import com.example.data.remote.RevokeDeviceResponseDto
import com.example.data.remote.RemoveDeviceResponseDto
import com.example.data.remote.SyncAppliedRecordDto
import com.example.data.remote.RegisterRequestDto
import com.example.data.remote.RegisterResponseDto
import com.example.data.remote.RemoteVaultRecordDto
import com.example.data.remote.ResendVerificationRequestDto
import com.example.data.remote.ResendVerificationResponseDto
import com.example.data.remote.SecurityEventListResponseDto
import com.example.data.remote.SupportTicketDto
import com.example.data.remote.SupportTicketListResponseDto
import com.example.data.remote.SupportTicketRequestDto
import com.example.data.remote.SyncConflictDto
import com.example.data.remote.SyncRequestDto
import com.example.data.remote.SyncResponseDto
import com.example.data.remote.TotpCodeRequestDto
import com.example.data.remote.TotpSetupResponseDto
import com.example.data.remote.TotpStatusResponseDto
import com.example.data.remote.VaultKeyBundleDto
import com.example.data.remote.VerifyEmailRequestDto
import com.example.data.remote.VerifyEmailResponseDto
import com.example.data.repository.SyncState
import com.example.data.repository.VaultRepository
import com.example.domain.audit.LocalSecurityAuditor
import com.example.domain.model.EntryType
import com.example.domain.model.SyncStatus
import com.example.domain.model.VaultEntry
import com.example.util.SecureClipboardManager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class SyncAndAuditTest {

    private lateinit var context: Context
    private lateinit var db: PassAnderDatabase
    private lateinit var prefs: PreferencesStore
    private lateinit var fakeApi: FakePassAnderApiService
    private lateinit var repository: VaultRepository

    @Test
    fun `sync failure leaves pending state and decrypt edit succeeds`() = runTest {
        prefs.ensureDeviceId()
        prefs.setAccountSession(
            userId = "usr_sync_fail",
            email = "sync@passander.test",
            emailVerified = true,
            totpEnabled = false,
            offlineOnly = false,
            accessToken = "acc_sync_fail",
            refreshToken = "ref_sync_fail"
        )
        repository.initializeMasterPassword(
            masterPassword = "SyncFailureMaster#2026!".toCharArray(),
            kdfParams = KdfParams(memoryKiB = 4096, iterations = 1, parallelism = 1, outputLengthBytes = 32)
        ).getOrThrow()

        fakeApi.failSync = true
        val created = repository.saveEntry(
            existingId = null,
            entryType = EntryType.WEBSITE,
            title = "Editable Record",
            username = "edit-user",
            secret = "edit-secret",
            host = "example.test",
            notes = "editable notes",
            folder = "Personal",
            category = "General",
            tags = listOf("test"),
            isFavorite = false
        ).getOrThrow()
        assertEquals(SyncStatus.PENDING_UPLOAD, created.syncStatus)

        val preSyncPrefs = prefs.preferences.first()
        assertTrue(
            "Expected test account to be online with access token",
            !preSyncPrefs.offlineOnlyMode && preSyncPrefs.accessToken != null
        )
        fakeApi.syncAttempts = 0
        val syncResult = repository.syncWithBackend()
        assertTrue(
            "Expected syncVault to be called but attempts=${fakeApi.syncAttempts}",
            fakeApi.syncAttempts == 1
        )
        assertTrue(
            "Expected sync failure but got ${syncResult.exceptionOrNull()?.javaClass?.simpleName}",
            syncResult.isFailure
        )
        assertTrue(
            "Expected SyncState.Error but got ${repository.syncState.value}",
            repository.syncState.value is SyncState.Error
        )
        val pendingCount = db.vaultDao()
            .getEntriesBySyncStatus(
                "usr_sync_fail",
                listOf(SyncStatus.PENDING_UPLOAD, SyncStatus.PENDING_DELETE)
            ).size
        assertEquals(1, pendingCount)

        val decrypted = repository.decryptEntryById(created.id).getOrThrow()
        assertEquals("Editable Record", decrypted.title)
        assertEquals("edit-secret", decrypted.secret)
        assertEquals("editable notes", decrypted.notes)

        val edited = repository.saveEntry(
            existingId = created.id,
            entryType = EntryType.WEBSITE,
            title = "Edited Record",
            username = "edited-user",
            secret = "edited-secret",
            host = "edited.example.test",
            notes = "edited notes",
            folder = "Personal",
            category = "General",
            tags = listOf("edited"),
            isFavorite = true
        ).getOrThrow()
        assertEquals("Edited Record", edited.title)
        val reloaded = repository.decryptEntryById(created.id).getOrThrow()
        assertEquals("Edited Record", reloaded.title)
        assertEquals("edited-secret", reloaded.secret)
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, PassAnderDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = PreferencesStore(context, AesGcmLocalDataProtector())
        fakeApi = FakePassAnderApiService()
        repository = VaultRepository(
            context = context,
            db = db,
            preferencesStore = prefs,
            keystoreManager = KeystoreManager(),
            metadataProtector = AesGcmLocalDataProtector(),
            apiProvider = { fakeApi }
        )
    }

    @After
    fun tearDown() {
        db.close()
    }


    @Test
    fun offlineEditKeepsIdentityAndUntouchedFieldsAndSurvivesRepositoryRestart() = runTest {
        val userId = repository.setupOfflineOnlyVault("local@device")
        val passphrase = "DemoVault-Only-2026"
        repository.initializeMasterPassword(
            passphrase.toCharArray(),
            KdfParams(memoryKiB = 4096, iterations = 1, parallelism = 1, outputLengthBytes = 32)
        ).getOrThrow()
        suspend fun save(id: String?, title: String) = repository.saveEntry(
            existingId = id,
            entryType = EntryType.CUSTOM,
            title = title,
            username = "demo@example.invalid",
            secret = "Only-a-fictional-example",
            host = "",
            notes = "Retain these notes",
            folder = "Demo Folder",
            category = "Demo Category",
            tags = listOf("tag, with comma", "sample"),
            isFavorite = true
        )
        val created = save(null, "Original demo").getOrThrow()
        val original = repository.decryptEntryById(created.id).getOrThrow()
        assertEquals(1, db.vaultDao().getAllEntriesForUser(userId).size)
        val edited = save(original.id, "Updated demo").getOrThrow()
        val expected = original.copy(title = "Updated demo", updatedAt = edited.updatedAt, version = original.version + 1)

        assertEquals(expected, repository.decryptEntryById(original.id).getOrThrow())
        val raw = db.vaultDao().getAllEntriesForUser(userId).single()
        assertEquals(original.id, raw.id)
        assertFalse(raw.encryptedEnvelopeJson.contains("Updated demo"))
        assertFalse(raw.encryptedEnvelopeJson.contains(original.secret))

        repository.lockVault()
        val restarted = VaultRepository(
            context = context,
            db = db,
            preferencesStore = prefs,
            keystoreManager = KeystoreManager(),
            metadataProtector = AesGcmLocalDataProtector(),
            apiProvider = { fakeApi }
        )
        restarted.unlockWithMasterPassword(passphrase.toCharArray()).getOrThrow()
        assertEquals(expected, restarted.decryptEntryById(original.id).getOrThrow())

        val second = saveDemoEntry(restarted, null, "Separate demo").getOrThrow()
        assertTrue(second.id != original.id)
        assertEquals(setOf(original.id, second.id), db.vaultDao().getAllEntriesForUser(userId).map { it.id }.toSet())
    }

    @Test
    fun updatingMissingOrDeletedEntryNeverInsertsOrRevivesIt() = runTest {
        val userId = repository.setupOfflineOnlyVault("local@device")
        repository.initializeMasterPassword(
            "DemoVault-Only-2026".toCharArray(),
            KdfParams(memoryKiB = 4096, iterations = 1, parallelism = 1, outputLengthBytes = 32)
        ).getOrThrow()
        assertTrue(saveDemoEntry(repository, "missing-demo-id", "Rejected").isFailure)
        assertTrue(db.vaultDao().getAllEntriesForUser(userId).isEmpty())

        val created = saveDemoEntry(repository, null, "Temporary demo").getOrThrow()
        repository.deleteEntry(created.id).getOrThrow()
        val before = db.vaultDao().getAllEntriesForUser(userId)
        assertTrue(saveDemoEntry(repository, created.id, "Cannot revive").isFailure)
        assertEquals(before, db.vaultDao().getAllEntriesForUser(userId))
    }

    private suspend fun saveDemoEntry(repo: VaultRepository, id: String?, title: String) = repo.saveEntry(
        existingId = id,
        entryType = EntryType.CUSTOM,
        title = title,
        username = "",
        secret = "",
        host = "",
        notes = "",
        folder = "Personal",
        category = "General",
        tags = emptyList(),
        isFavorite = false
    )

    @Test
    fun `offline entry storage encrypts all sensitive fields in Room and clears memory on lock`() = runTest {
        val localUserId = repository.setupOfflineOnlyVault("local@device")
        repository.initializeMasterPassword(
            masterPassword = "StrongMaster#2026!".toCharArray(),
            kdfParams = KdfParams(memoryKiB = 4096, iterations = 1, parallelism = 1, outputLengthBytes = 32)
        ).getOrThrow()

        val created = repository.saveEntry(
            existingId = null,
            entryType = EntryType.SERVER_CREDENTIAL,
            title = "Production Bastion",
            username = "root-admin",
            secret = "UltraSecretRoot#99!",
            host = "10.20.30.40:22",
            notes = "SSH jump host key",
            folder = "Work",
            category = "Infrastructure",
            tags = listOf("prod", "ssh"),
            isFavorite = true
        ).getOrThrow()

        assertEquals(1, repository.decryptedEntries.value.size)
        assertEquals("Production Bastion", created.title)

        // Verify raw SQLite / Room entity contains ZERO plaintext secret/title/notes
        val rawEntities = db.vaultDao().getAllEntriesForUser(localUserId)
        assertEquals(1, rawEntities.size)
        val rawJson = rawEntities.first().encryptedEnvelopeJson
        assertFalse(rawJson.contains("Production Bastion"))
        assertFalse(rawJson.contains("UltraSecretRoot"))
        assertFalse(rawJson.contains("root-admin"))
        assertFalse(rawJson.contains("SSH jump host key"))

        // Lock vault: wipes decrypted entries & rejects mutations
        repository.lockVault()
        assertFalse(repository.isVaultUnlocked.value)
        assertTrue(repository.decryptedEntries.value.isEmpty())

        val lockedSave = repository.saveEntry(
            existingId = null,
            entryType = EntryType.WEBSITE,
            title = "Blocked",
            username = "u",
            secret = "p",
            host = "",
            notes = "",
            folder = "Personal",
            category = "Web",
            tags = emptyList(),
            isFavorite = false
        )
        assertTrue(lockedSave.isFailure)
        assertTrue(lockedSave.exceptionOrNull() is ZeroKnowledgeException)

        // Unlock with Master Password restores summary (redacted) and decrypts secret on demand
        repository.unlockWithMasterPassword("StrongMaster#2026!".toCharArray()).getOrThrow()
        assertTrue(repository.isVaultUnlocked.value)
        assertEquals("", repository.decryptedEntries.value.first().secret)
        assertTrue(repository.decryptedEntries.value.first().hasSecret)
        val fullEntry = repository.decryptEntryById(created.id).getOrThrow()
        assertEquals("UltraSecretRoot#99!", fullEntry.secret)
        assertEquals("SSH jump host key", fullEntry.notes)
    }

    @Test
    fun `cloud sync pushes offline changes handles conflicts and tombstones cleanly`() = runTest {
        prefs.setAccountSession(
            userId = "usr_cloud_1",
            email = "alex@passander.test",
            emailVerified = true,
            totpEnabled = false,
            offlineOnly = false,
            accessToken = "acc_1",
            refreshToken = "ref_1"
        )
        repository.initializeMasterPassword(
            masterPassword = "CloudMaster#2026!".toCharArray(),
            kdfParams = KdfParams(memoryKiB = 4096, iterations = 1, parallelism = 1, outputLengthBytes = 32)
        ).getOrThrow()

        // Disconnect temporarily (null token) to verify offline queued state
        prefs.updateTokens(null, null)
        val entry = repository.saveEntry(
            existingId = null,
            entryType = EntryType.API_KEY,
            title = "Cloudflare Token",
            username = "cf-deploy",
            secret = "cf_live_9988776655",
            host = "https://api.cloudflare.com",
            notes = "Workers token",
            folder = "Dev",
            category = "API",
            tags = listOf("cloud", "api"),
            isFavorite = false
        ).getOrThrow()

        assertEquals(SyncStatus.PENDING_UPLOAD, entry.syncStatus)

        // Reconnect with access token and sync
        prefs.updateTokens("acc_1", "ref_1")
        repository.syncWithBackend().getOrThrow()
        assertTrue(repository.syncState.value is SyncState.Synced)
        assertEquals(SyncStatus.SYNCED, repository.decryptedEntries.value.first().syncStatus)
        assertEquals(1, fakeApi.serverRecords.size)

        // Simulate remote edit on another device bumping server version to 5
        val remoteExisting = fakeApi.serverRecords[entry.id]!!
        fakeApi.simulateConflictOnNextPush = entry.id
        fakeApi.serverRecords[entry.id] = remoteExisting.copy(version = 5)

        repository.saveEntry(
            existingId = entry.id,
            entryType = EntryType.API_KEY,
            title = "Cloudflare Token Local Edit",
            username = "cf-deploy",
            secret = "cf_live_local_edit_123",
            host = "https://api.cloudflare.com",
            notes = "Updated locally",
            folder = "Dev",
            category = "API",
            tags = listOf("cloud"),
            isFavorite = true
        ).getOrThrow()

        assertTrue(repository.syncState.value is SyncState.Conflict)
        val conflicted = repository.decryptedEntries.value.first()
        assertEquals(SyncStatus.CONFLICT, conflicted.syncStatus)
        assertNotNull(conflicted.conflictRemoteEnvelope)

        // Keep local version -> increments version above remote & syncs cleanly
        fakeApi.simulateConflictOnNextPush = null
        repository.resolveConflict(entry.id, keepLocal = true).getOrThrow()
        assertTrue(repository.syncState.value is SyncState.Synced)
        assertEquals(SyncStatus.SYNCED, repository.decryptedEntries.value.first().syncStatus)

        // Delete entry -> creates tombstone and removes remotely on sync without resurrection
        repository.deleteEntry(entry.id).getOrThrow()
        assertTrue(repository.decryptedEntries.value.isEmpty())
        repository.syncWithBackend().getOrThrow()
        assertTrue(fakeApi.serverRecords[entry.id]?.deleted == true)
        assertTrue(repository.decryptedEntries.value.isEmpty())
    }

    @Test
    fun `local security auditor detects weak duplicate and outdated passwords`() {
        val now = 1_800_000_000_000L
        val oldTime = now - (200L * 24 * 60 * 60 * 1000)

        val entries = listOf(
            VaultEntry(
                id = "1",
                entryType = EntryType.WEBSITE,
                title = "Old Reused",
                username = "a",
                secret = "123456", // weak + duplicate + outdated
                host = "",
                notes = "",
                folder = "Personal",
                category = "WEBSITE",
                tags = emptyList(),
                isFavorite = false,
                createdAt = oldTime,
                updatedAt = oldTime,
                passwordUpdatedAt = oldTime,
                version = 1,
                syncStatus = SyncStatus.SYNCED
            ),
            VaultEntry(
                id = "2",
                entryType = EntryType.EMAIL,
                title = "Duplicate Email",
                username = "b",
                secret = "123456", // weak + duplicate
                host = "",
                notes = "",
                folder = "Personal",
                category = "EMAIL",
                tags = emptyList(),
                isFavorite = false,
                createdAt = now,
                updatedAt = now,
                passwordUpdatedAt = now,
                version = 1,
                syncStatus = SyncStatus.SYNCED
            ),
            VaultEntry(
                id = "3",
                entryType = EntryType.SENSITIVE_NOTE,
                title = "Note Ignored",
                username = "",
                secret = "short note",
                host = "",
                notes = "",
                folder = "Personal",
                category = "SENSITIVE_NOTE",
                tags = emptyList(),
                isFavorite = false,
                createdAt = oldTime,
                updatedAt = oldTime,
                passwordUpdatedAt = oldTime,
                version = 1,
                syncStatus = SyncStatus.SYNCED
            ),
            VaultEntry(
                id = "4",
                entryType = EntryType.GMAIL,
                title = "Strong Gmail",
                username = "demo@example.invalid",
                secret = "V#ryStr0ng!VaultKey#92",
                host = "",
                notes = "",
                folder = "Personal",
                category = "GMAIL",
                tags = emptyList(),
                isFavorite = true,
                createdAt = now,
                updatedAt = now,
                passwordUpdatedAt = now,
                version = 1,
                syncStatus = SyncStatus.SYNCED
            )
        )

        val report = LocalSecurityAuditor.analyze(entries, nowMillis = now)
        assertEquals(3, report.totalChecked)
        assertEquals(2, report.weakEntries.size)
        assertEquals(1, report.duplicateGroups.size)
        assertEquals(2, report.duplicateGroups.first().size)
        assertEquals(1, report.outdatedEntries.size)
        assertTrue(report.score < 90)

        assertEquals(
            LocalSecurityAuditor.PasswordStrength.STRONG,
            LocalSecurityAuditor.evaluateMasterPasswordStrength("MyObsidian#Vault!2026".toCharArray())
        )
        assertEquals(
            LocalSecurityAuditor.PasswordStrength.WEAK,
            LocalSecurityAuditor.evaluateMasterPasswordStrength("password".toCharArray())
        )
    }

    @Test
    fun `secure clipboard copies secret and clears after ttl`() = runTest {
        val manager = SecureClipboardManager(context, this)
        val systemClipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

        manager.copySensitive("Secret", "S3cr3tClip!", ttlSeconds = 3)
        runCurrent()
        assertEquals("S3cr3tClip!", systemClipboard.primaryClip?.getItemAt(0)?.text?.toString())
        assertEquals(3, manager.remainingSeconds.value)

        advanceTimeBy(3500L)
        runCurrent()
        assertEquals(0, manager.remainingSeconds.value)
        val clipText = systemClipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString().orEmpty()
        assertTrue(clipText.isEmpty())
    }

    private class FakePassAnderApiService : PassAnderApiService {
        val serverRecords = LinkedHashMap<String, RemoteVaultRecordDto>()
        var storedBundle: VaultKeyBundleDto? = null
        var simulateConflictOnNextPush: String? = null
        var failSync = false
        var syncAttempts = 0

        override suspend fun register(request: RegisterRequestDto): Response<RegisterResponseDto> =
            Response.success(RegisterResponseDto("usr_1", request.email, false, "DEV_MODE", "123456"))

        override suspend fun verifyEmail(request: VerifyEmailRequestDto): Response<VerifyEmailResponseDto> =
            Response.success(VerifyEmailResponseDto(true, request.email))

        override suspend fun resendVerification(request: ResendVerificationRequestDto): Response<ResendVerificationResponseDto> =
            Response.success(ResendVerificationResponseDto("DEV_MODE", "123456"))

        override suspend fun login(request: LoginRequestDto): Response<AuthSessionResponseDto> =
            Response.success(
                AuthSessionResponseDto("usr_1", request.email, true, false, "acc", "ref", 3600L, false, null)
            )

        override suspend fun refresh(request: RefreshRequestDto): Response<AuthSessionResponseDto> =
            Response.success(
                AuthSessionResponseDto("usr_1", "alex@passander.test", true, false, "acc2", "ref2", 3600L, false, null)
            )

        override suspend fun logout(bearer: String): Response<LogoutResponseDto> =
            Response.success(LogoutResponseDto(loggedOut = true))

        override suspend fun setupTotp(bearer: String): Response<TotpSetupResponseDto> =
            Response.success(TotpSetupResponseDto("JBSWY3DPEHPK3PXP", "otpauth://totp/PassAnder"))

        override suspend fun enableTotp(bearer: String, request: TotpCodeRequestDto): Response<TotpStatusResponseDto> =
            Response.success(TotpStatusResponseDto(true))

        override suspend fun disableTotp(bearer: String, request: TotpCodeRequestDto): Response<TotpStatusResponseDto> =
            Response.success(TotpStatusResponseDto(false))

        override suspend fun getKeyBundle(bearer: String): Response<VaultKeyBundleDto> =
            storedBundle?.let { Response.success(it) } ?: Response.error(404, "".toResponseBody(null))

        override suspend fun putKeyBundle(bearer: String, bundle: VaultKeyBundleDto): Response<VaultKeyBundleDto> {
            storedBundle = bundle
            return Response.success(bundle)
        }

        override suspend fun syncVault(bearer: String, request: SyncRequestDto): Response<SyncResponseDto> {
            syncAttempts++
            if (failSync) {
                return Response.error(503, "".toResponseBody(null))
            }
            val conflicts = mutableListOf<SyncConflictDto>()
            val appliedIds = mutableListOf<String>()
            val now = System.currentTimeMillis()

            for (change in request.changes) {
                if (simulateConflictOnNextPush == change.id) {
                    val existing = serverRecords[change.id]!!
                    conflicts += SyncConflictDto(
                        id = change.id,
                        clientBaseVersion = change.baseVersion,
                        serverRecord = existing.copy(updatedAt = now)
                    )
                } else {
                    serverRecords[change.id] = RemoteVaultRecordDto(
                        id = change.id,
                        version = change.baseVersion + 1,
                        cryptoVersion = change.cryptoVersion,
                        encryptedPayloadJson = change.encryptedPayloadJson,
                        deleted = change.deleted,
                        updatedAt = now,
                        updatedByDeviceId = "dev_test"
                    )
                    appliedIds += change.id
                }
            }
            return Response.success(
                SyncResponseDto(
                    serverTimestamp = now,
                    appliedIds = appliedIds,
                    appliedRecords = appliedIds.map { id ->
                        val rec = serverRecords[id]!!
                        SyncAppliedRecordDto(id = id, version = rec.version, cryptoVersion = rec.cryptoVersion ?: rec.version)
                    },
                    conflicts = conflicts,
                    remoteChanges = serverRecords.values.toList(),
                    remoteLockRequired = false
                )
            )
        }

        override suspend fun listDevices(bearer: String): Response<DeviceListResponseDto> =
            Response.success(DeviceListResponseDto(emptyList<DeviceDto>()))

        override suspend fun revokeDevice(bearer: String, deviceId: String): Response<RevokeDeviceResponseDto> =
            Response.success(RevokeDeviceResponseDto(revokedDeviceId = deviceId, revokedAt = System.currentTimeMillis()))

        override suspend fun removeDevice(
            bearer: String,
            deviceId: String
        ): Response<RemoveDeviceResponseDto> =
            Response.success(RemoveDeviceResponseDto(removedDeviceId = deviceId))

        override suspend fun registerFcmToken(
            bearer: String,
            request: com.example.data.remote.FcmTokenRequestDto
        ): Response<com.example.data.remote.FcmTokenResponseDto> =
            Response.success(com.example.data.remote.FcmTokenResponseDto(true))

        override suspend fun revokeFcmToken(bearer: String): Response<com.example.data.remote.FcmTokenResponseDto> =
            Response.success(com.example.data.remote.FcmTokenResponseDto(false))

        override suspend fun triggerEmergencyLock(bearer: String, request: EmergencyLockRequestDto): Response<EmergencyLockResponseDto> =
            Response.success(EmergencyLockResponseDto(true, System.currentTimeMillis(), "Locked"))

        override suspend fun listSecurityEvents(bearer: String): Response<SecurityEventListResponseDto> =
            Response.success(SecurityEventListResponseDto(emptyList()))

        override suspend fun reportSecurityEvent(
            bearer: String,
            request: com.example.data.remote.SecurityEventRequestDto
        ): Response<com.example.data.remote.SecurityEventCreatedResponseDto> =
            Response.success(
                com.example.data.remote.SecurityEventCreatedResponseDto(
                    accepted = true,
                    eventId = request.eventId,
                    createdAt = System.currentTimeMillis()
                )
            )

        override suspend fun listSecurityNotifications(
            bearer: String,
            afterCreatedAt: Long?,
            afterId: String?
        ): Response<com.example.data.remote.SecurityNotificationListResponseDto> =
            Response.success(com.example.data.remote.SecurityNotificationListResponseDto(emptyList()))

        override suspend fun markSecurityNotificationRead(
            bearer: String,
            eventId: String
        ): Response<com.example.data.remote.SecurityNotificationReadResponseDto> =
            Response.success(com.example.data.remote.SecurityNotificationReadResponseDto(eventId, true))

        override suspend fun initiatePairing(bearer: String, request: PairingInitiateRequestDto): Response<PairingInitiateResponseDto> =
            Response.success(PairingInitiateResponseDto("pair_1", System.currentTimeMillis() + 60_000L))

        override suspend fun completePairing(bearer: String, request: PairingCompleteRequestDto): Response<PairingStatusResponseDto> =
            Response.success(PairingStatusResponseDto("pair_1", "READY", request.encryptedKeyBundleJson))

        override suspend fun fetchPairingStatus(bearer: String, pairingId: String): Response<PairingStatusResponseDto> =
            Response.success(PairingStatusResponseDto(pairingId, "PENDING", null))

        override suspend fun ackPairing(bearer: String, pairingId: String): Response<PairingAckResponseDto> =
            Response.success(PairingAckResponseDto(pairingId = pairingId, status = "CONSUMED", acknowledged = true))

        override suspend fun listSupportTickets(bearer: String): Response<SupportTicketListResponseDto> =
            Response.success(SupportTicketListResponseDto(emptyList()))

        override suspend fun createSupportTicket(bearer: String, request: SupportTicketRequestDto): Response<SupportTicketDto> =
            Response.success(
                SupportTicketDto(
                    id = "tkt_1",
                    subject = request.subject,
                    category = request.category,
                    description = request.description,
                    status = "OPEN",
                    createdAt = System.currentTimeMillis()
                )
            )
    }
}
