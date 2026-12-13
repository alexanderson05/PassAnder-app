package com.example.ui.viewmodel

import android.app.Application
import android.os.SystemClock
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.PassAnderApp
import com.example.R
import com.example.crypto.QrPairingRequest
import com.example.crypto.SecureLogger
import com.example.data.local.AppPreferencesState
import com.example.data.repository.ActiveQrPairingSession
import com.example.data.repository.AccountSessionRestoreOutcome
import com.example.data.repository.SyncState
import com.example.data.sync.VaultSyncWorker
import com.example.data.sync.SecurityNotificationWorker
import com.example.domain.audit.LocalSecurityAuditor
import com.example.domain.model.AppLanguage
import com.example.domain.model.AppThemeMode
import com.example.domain.model.AutoLockTimeout
import com.example.domain.model.DeviceInfo
import com.example.domain.model.EntryType
import com.example.domain.model.SecurityAuditReport
import com.example.domain.model.SecurityEventInfo
import com.example.domain.model.SupportTicketInfo
import com.example.domain.model.VaultEntry
import com.example.util.BiometricAuthHelper
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PassAnderUiState(
    val preferences: AppPreferencesState = AppPreferencesState(),
    val hasVaultInitialized: Boolean = false,
    val isVaultUnlocked: Boolean = false,
    val entries: List<VaultEntry> = emptyList(),
    val selectedEntry: VaultEntry? = null,
    val selectedEntryLoading: Boolean = false,
    val selectedEntryError: String? = null,
    val auditReport: SecurityAuditReport = LocalSecurityAuditor.analyze(emptyList()),
    val devices: List<DeviceInfo> = emptyList(),
    val securityEvents: List<SecurityEventInfo> = emptyList(),
    val supportTickets: List<SupportTicketInfo> = emptyList(),
    val syncState: SyncState = SyncState.Idle,
    val accountSessionReady: Boolean = false,
    val requiresAccountLogin: Boolean = false,
    val clipboardSecondsRemaining: Int = 0,
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val activeQrSession: ActiveQrPairingSession? = null,
    val totpSetupData: Pair<String, String>? = null
)

class PassAnderViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as PassAnderApp
    private val repo = app.vaultRepository
    private val clipboard = app.clipboardManager

    private val _isBusy = MutableStateFlow(false)
    private val _statusMessage = MutableStateFlow<String?>(null)
    private val _errorMessage = MutableStateFlow<String?>(null)
    private val _activeQrSession = MutableStateFlow<ActiveQrPairingSession?>(null)
    private val _totpSetupData = MutableStateFlow<Pair<String, String>?>(null)
    private val _selectedEntry = MutableStateFlow<VaultEntry?>(null)
    private val _selectedEntryLoading = MutableStateFlow(false)
    private val _selectedEntryError = MutableStateFlow<String?>(null)
    private val _accountSessionStartup = MutableStateFlow(AccountSessionStartup())

    private var lastBackgroundedAtElapsedMs: Long? = null
    @Volatile
    private var lastInteractionAtElapsedMs: Long = SystemClock.elapsedRealtime()
    private var inactivityTickerJob: Job? = null
    private var selectedEntryRequestId = 0L

    private val coreFlow = combine(
        repo.preferencesFlow,
        repo.hasVaultInitializedFlow,
        repo.isVaultUnlocked,
        repo.decryptedEntries,
        repo.syncState
    ) { prefs, hasVault, unlocked, entries, sync ->
        CoreSnapshot(prefs, hasVault, unlocked, entries, sync)
    }

    private val secondaryFlow = combine(
        repo.devicesFlow,
        repo.securityEventsFlow,
        repo.supportTicketsFlow,
        clipboard.remainingSeconds,
        repo.auditReport
    ) { devices, events, tickets, clipSec, audit ->
        SecondarySnapshot(devices, events, tickets, clipSec, audit)
    }

    private val metaFlow = combine(
        _isBusy,
        _statusMessage,
        _errorMessage,
        _activeQrSession,
        _totpSetupData
    ) { busy, status, error, qr, totp ->
        MetaSnapshot(busy, status, error, qr, totp)
    }

    private val fullMetaFlow = combine(
        metaFlow,
        _selectedEntry,
        _selectedEntryLoading,
        _selectedEntryError
    ) { meta, selected, selectedLoading, selectedError ->
        FullMetaSnapshot(meta, selected, selectedLoading, selectedError)
    }

    val uiState: StateFlow<PassAnderUiState> =
        combine(coreFlow, secondaryFlow, fullMetaFlow, _accountSessionStartup) { core, sec, fullMeta, startup ->
        PassAnderUiState(
            preferences = core.prefs,
            hasVaultInitialized = core.hasVault,
            isVaultUnlocked = core.unlocked,
            entries = core.entries,
            selectedEntry = if (core.unlocked) fullMeta.selectedEntry else null,
            selectedEntryLoading = fullMeta.selectedEntryLoading,
            selectedEntryError = if (core.unlocked) fullMeta.selectedEntryError else null,
            auditReport = sec.audit,
            devices = sec.devices,
            securityEvents = sec.events,
            supportTickets = sec.tickets,
            syncState = core.sync,
            accountSessionReady = startup.isReady,
            requiresAccountLogin = startup.requiresLogin || core.prefs.accountReauthenticationRequired,
            clipboardSecondsRemaining = sec.clipSec,
            isBusy = fullMeta.meta.busy,
            statusMessage = fullMeta.meta.status,
            errorMessage = fullMeta.meta.error,
            activeQrSession = fullMeta.meta.qr,
            totpSetupData = fullMeta.meta.totp
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = PassAnderUiState()
    )

    init {
        viewModelScope.launch {
            try {
                repo.preferencesStore.scrubLegacyPlaintextTokens()
                when (val result = repo.restoreAccountSession()) {
                    AccountSessionRestoreOutcome.NoAccount,
                    AccountSessionRestoreOutcome.Ready,
                    AccountSessionRestoreOutcome.RemoteLockRequired -> Unit
                    AccountSessionRestoreOutcome.LoginRequired -> {
                        _accountSessionStartup.value = _accountSessionStartup.value.copy(requiresLogin = true)
                    }
                    is AccountSessionRestoreOutcome.TemporarilyUnavailable -> {
                        _errorMessage.value = result.message
                    }
                }

                val restoredPreferences = repo.getCurrentPreferences()
                val initializedVault = repo.hasVaultInitializedFlow.first()
                uiState.first {
                    it.preferences.activeUserId == restoredPreferences.activeUserId &&
                        it.hasVaultInitialized == initializedVault
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errorMessage.value = "Could not restore the account session"
            } finally {
                _accountSessionStartup.value = _accountSessionStartup.value.copy(isReady = true)
            }
        }

        viewModelScope.launch {
            repo.isVaultUnlocked.collect { unlocked ->
                if (unlocked) {
                    lastInteractionAtElapsedMs = SystemClock.elapsedRealtime()
                    startInactivityMonitor()
                } else {
                    stopInactivityMonitor()
                    clearEphemeralSensitiveUiState()
                }
            }
        }
    }

    fun recordUserInteraction() {
        lastInteractionAtElapsedMs = SystemClock.elapsedRealtime()
    }

    fun clearFeedback() {
        _statusMessage.value = null
        _errorMessage.value = null
    }

    fun onAppBackgrounded() {
        lastBackgroundedAtElapsedMs = SystemClock.elapsedRealtime()
        if (uiState.value.preferences.autoLockTimeout == AutoLockTimeout.IMMEDIATE &&
            uiState.value.isVaultUnlocked
        ) {
            lockVault()
        }
    }

    fun onAppForegrounded() {
        val bgTime = lastBackgroundedAtElapsedMs ?: return
        lastBackgroundedAtElapsedMs = null
        val timeout = uiState.value.preferences.autoLockTimeout
        val timeoutMs = timeout.seconds * 1000L
        if (uiState.value.isVaultUnlocked &&
            (timeout == AutoLockTimeout.IMMEDIATE || SystemClock.elapsedRealtime() - bgTime >= timeoutMs)
        ) {
            lockVault()
        } else {
            lastInteractionAtElapsedMs = SystemClock.elapsedRealtime()
        }
    }

    fun lockVault() {
        stopInactivityMonitor()
        clearEphemeralSensitiveUiState()
        _errorMessage.value = null
        repo.lockVault()
    }

    private fun clearEphemeralSensitiveUiState() {
        selectedEntryRequestId++
        _selectedEntry.value = null
        _selectedEntryLoading.value = false
        _selectedEntryError.value = null
        _totpSetupData.value = null
        _activeQrSession.value?.keyPair?.wipe()
        _activeQrSession.value = null
    }

    private fun startInactivityMonitor() {
        inactivityTickerJob?.cancel()
        inactivityTickerJob = viewModelScope.launch {
            while (isActive && repo.isVaultUnlocked.value) {
                delay(1000L)
                val timeout = uiState.value.preferences.autoLockTimeout
                if (timeout != AutoLockTimeout.IMMEDIATE) {
                    val elapsedIdle = SystemClock.elapsedRealtime() - lastInteractionAtElapsedMs
                    if (elapsedIdle >= timeout.seconds * 1000L) {
                        lockVault()
                        break
                    }
                }
            }
        }
    }

    private fun stopInactivityMonitor() {
        inactivityTickerJob?.cancel()
        inactivityTickerJob = null
    }

    fun loadSelectedEntry(entryId: String?) {
        val requestId = ++selectedEntryRequestId
        if (entryId == null) {
            _selectedEntry.value = null
            _selectedEntryLoading.value = false
            _selectedEntryError.value = null
            return
        }
        _selectedEntry.value = null
        _selectedEntryLoading.value = true
        _selectedEntryError.value = null
        viewModelScope.launch {
            try {
                repo.decryptEntryById(entryId)
                    .onSuccess {
                        if (requestId == selectedEntryRequestId) {
                            _selectedEntry.value = it
                            _selectedEntryError.value = null
                        }
                    }
                    .onFailure {
                        if (requestId == selectedEntryRequestId) {
                            _selectedEntry.value = null
                            _selectedEntryError.value = app.getString(R.string.error_generic)
                        }
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (requestId == selectedEntryRequestId) {
                    _selectedEntry.value = null
                    _selectedEntryError.value = app.getString(R.string.error_generic)
                }
            } finally {
                if (requestId == selectedEntryRequestId) {
                    _selectedEntryLoading.value = false
                }
            }
        }
    }

    fun clearSelectedEntry() {
        selectedEntryRequestId++
        _selectedEntry.value = null
        _selectedEntryLoading.value = false
        _selectedEntryError.value = null
    }

    fun updateApiBaseUrl(url: String) {
        viewModelScope.launch {
            repo.preferencesStore.setApiBaseUrl(url)
            _statusMessage.value = app.getString(R.string.sync_status_synced)
        }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch { repo.preferencesStore.setLanguage(language) }
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { repo.preferencesStore.setThemeMode(mode) }
    }

    fun setAutoLockTimeout(timeout: AutoLockTimeout) {
        lastInteractionAtElapsedMs = SystemClock.elapsedRealtime()
        viewModelScope.launch { repo.preferencesStore.setAutoLockTimeout(timeout) }
    }

    fun dismissNewDeviceAlert() {
        viewModelScope.launch { repo.preferencesStore.dismissNewDeviceAlert() }
    }

    fun copySensitive(label: String, value: String) {
        recordUserInteraction()
        clipboard.copySensitive(label, value, ttlSeconds = 30)
        _statusMessage.value = app.getString(R.string.copied_to_clipboard)
    }

    fun copyEntrySecret(entryId: String, label: String) {
        recordUserInteraction()
        viewModelScope.launch {
            repo.extractEntrySecretChars(entryId)
                .onSuccess { chars ->
                    if (chars.isNotEmpty()) {
                        clipboard.copySensitive(label, chars, ttlSeconds = 30)
                        _statusMessage.value = app.getString(R.string.copied_to_clipboard)
                    } else {
                        chars.fill('\u0000')
                    }
                }
                .onFailure {
                    _errorMessage.value = app.getString(R.string.error_generic)
                }
        }
    }

    fun registerAccount(
        email: String,
        password: String,
        deviceName: String,
        onSuccess: (devCode: String?) -> Unit
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            clearFeedback()
            val res = repo.registerCloudAccount(email, password.toCharArray(), deviceName)
            _isBusy.value = false
            res.onSuccess { onSuccess(it) }
                .onFailure { _errorMessage.value = it.message }
        }
    }

    fun verifyEmail(email: String, token: String, onVerified: () -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            clearFeedback()
            val res = repo.verifyEmail(email, token)
            _isBusy.value = false
            res.onSuccess { onVerified() }
                .onFailure { _errorMessage.value = it.message }
        }
    }

    fun resendVerification(email: String, onCode: (String?) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repo.resendVerification(email)
            _isBusy.value = false
            res.onSuccess { onCode(it) }
                .onFailure { _errorMessage.value = it.message }
        }
    }

    fun loginAccount(
        email: String,
        password: String,
        totpCode: String?,
        onSuccess: (hasVaultAlready: Boolean) -> Unit
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            clearFeedback()
            val res = repo.loginCloudAccount(email, password.toCharArray(), totpCode)
            _isBusy.value = false
            res.onSuccess { onSuccess(it) }
                .onFailure { _errorMessage.value = it.message }
        }
    }

    fun startOfflineVault(onReady: () -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            clearFeedback()
            repo.setupOfflineOnlyVault("local-vault@device")
            _isBusy.value = false
            onReady()
        }
    }

    fun initializeMasterPassword(masterPassword: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            clearFeedback()
            val res = repo.initializeMasterPassword(masterPassword.toCharArray())
            _isBusy.value = false
            res.onSuccess { onSuccess() }
                .onFailure { _errorMessage.value = it.message }
        }
    }

    fun unlockWithMasterPassword(masterPassword: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            clearFeedback()
            val res = repo.unlockWithMasterPassword(masterPassword.toCharArray())
            _isBusy.value = false
            res.onSuccess { onSuccess() }
                .onFailure { _errorMessage.value = app.getString(R.string.error_invalid_master_password) }
            if (res.isSuccess) {
                SecurityNotificationWorker.enqueueNow(app)
            }
        }
    }

    fun triggerBiometricUnlock(activity: FragmentActivity, onSuccess: () -> Unit) {
        viewModelScope.launch {
            clearFeedback()
            if (_isBusy.value) return@launch
            val availability = BiometricAuthHelper.getStrongBiometricAvailabilityStatus(activity)
            if (availability != BiometricAuthHelper.AvailabilityStatus.AVAILABLE) {
                SecureLogger.w(
                    "Biometric",
                    "Quick unlock unavailable: ${availability.name}"
                )
                _errorMessage.value = BiometricAuthHelper.availabilityMessage(activity, availability)
                return@launch
            }
            if (!repo.canUseBiometricUnlock()) {
                SecureLogger.w("Biometric", "Quick unlock requested without completed enrollment")
                _errorMessage.value = "Unlock with Master Password first and enable biometrics in Settings"
                return@launch
            }
            _isBusy.value = true
            runCatching {
                val cipher = repo.createBiometricDecryptCipher()
                SecureLogger.d("Biometric", "Starting Android BiometricPrompt decryption challenge")
                BiometricAuthHelper.authenticateWithCrypto(
                    activity = activity,
                    title = app.getString(R.string.biometric_prompt_title),
                    subtitle = app.getString(R.string.biometric_prompt_subtitle),
                    negativeButtonText = app.getString(R.string.biometric_prompt_negative),
                    cipher = cipher,
                    onSuccess = { authCipher ->
                        viewModelScope.launch {
                            repo.unlockWithBiometricCipher(authCipher)
                                .onSuccess {
                                    _isBusy.value = false
                                    SecureLogger.d("Biometric", "Biometric decryption succeeded")
                                    SecurityNotificationWorker.enqueueNow(app)
                                    onSuccess()
                                }
                                .onFailure {
                                    _isBusy.value = false
                                    SecureLogger.w("Biometric", "Authenticated cipher could not unwrap the vault")
                                    _errorMessage.value = it.message
                                }
                        }
                    },
                    onError = { msg ->
                        _isBusy.value = false
                        SecureLogger.w("Biometric", "BiometricPrompt failed")
                        _errorMessage.value = msg
                    }
                )
            }.onFailure { error ->
                _isBusy.value = false
                SecureLogger.w(
                    "Biometric",
                    "Biometric cipher initialization failed: ${error.javaClass.simpleName}: ${error.message.orEmpty()}"
                )
                _errorMessage.value = error.message ?: "Biometric cipher initialization failed"
            }
        }
    }

    fun toggleBiometricEnrollment(activity: FragmentActivity, enable: Boolean) {
        viewModelScope.launch {
            if (!enable) {
                clearFeedback()
                _isBusy.value = true
                repo.disableBiometricUnlock()
                _isBusy.value = false
                _statusMessage.value = "Biometric Quick Unlock disabled"
                return@launch
            }
            clearFeedback()
            if (_isBusy.value) return@launch
            val availability = BiometricAuthHelper.getStrongBiometricAvailabilityStatus(activity)
            if (availability != BiometricAuthHelper.AvailabilityStatus.AVAILABLE) {
                SecureLogger.w(
                    "Biometric",
                    "Enrollment unavailable: ${availability.name}"
                )
                _errorMessage.value = BiometricAuthHelper.availabilityMessage(activity, availability)
                return@launch
            }
            _isBusy.value = true
            runCatching {
                val cipher = repo.createBiometricEncryptCipher()
                SecureLogger.d("Biometric", "Starting Android BiometricPrompt enrollment challenge")
                BiometricAuthHelper.authenticateWithCrypto(
                    activity = activity,
                    title = app.getString(R.string.biometric_prompt_title),
                    subtitle = app.getString(R.string.biometric_disclaimer),
                    negativeButtonText = app.getString(R.string.action_cancel),
                    cipher = cipher,
                    onSuccess = { authCipher ->
                        viewModelScope.launch {
                            repo.completeBiometricEnrollment(authCipher)
                                .onSuccess {
                                    _isBusy.value = false
                                    SecureLogger.d("Biometric", "Biometric enrollment and VEK wrapping succeeded")
                                    _statusMessage.value = "Biometric Quick Unlock enabled"
                                }
                                .onFailure {
                                    _isBusy.value = false
                                    SecureLogger.w("Biometric", "Biometric VEK wrapping failed")
                                    _errorMessage.value = it.message
                                }
                        }
                    },
                    onError = { msg ->
                        _isBusy.value = false
                        _errorMessage.value = msg
                    }
                )
            }.onFailure {
                _isBusy.value = false
                _errorMessage.value = it.message
            }
        }
    }

    fun changeMasterPassword(oldPassword: String, newPassword: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            clearFeedback()
            val res = repo.changeMasterPassword(oldPassword.toCharArray(), newPassword.toCharArray())
            _isBusy.value = false
            res.onSuccess {
                _statusMessage.value = "Master Password updated"
                onSuccess()
            }.onFailure {
                _errorMessage.value = app.getString(R.string.error_invalid_master_password)
            }
        }
    }

    fun saveEntry(
        existingId: String?,
        entryType: EntryType,
        title: String,
        username: String,
        secret: String,
        host: String,
        notes: String,
        folder: String,
        category: String,
        tagsRaw: String,
        isFavorite: Boolean,
        onSaved: (String) -> Unit
    ) {
        recordUserInteraction()
        viewModelScope.launch {
            _isBusy.value = true
            clearFeedback()
            val tags = tagsRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            val res = repo.saveEntry(
                existingId = existingId,
                entryType = entryType,
                title = title,
                username = username,
                secret = secret,
                host = host,
                notes = notes,
                folder = folder,
                category = category,
                tags = tags,
                isFavorite = isFavorite
            )
            _isBusy.value = false
            res.onSuccess {
                loadSelectedEntry(it.id)
                VaultSyncWorker.enqueue(app)
                onSaved(it.id)
            }.onFailure {
                _errorMessage.value = it.message
            }
        }
    }

    fun toggleFavorite(entry: VaultEntry) {
        recordUserInteraction()
        viewModelScope.launch {
            val fullEntry = repo.decryptEntryById(entry.id).getOrNull() ?: return@launch
            repo.saveEntry(
                existingId = fullEntry.id,
                entryType = fullEntry.entryType,
                title = fullEntry.title,
                username = fullEntry.username,
                secret = fullEntry.secret,
                host = fullEntry.host,
                notes = fullEntry.notes,
                folder = fullEntry.folder,
                category = fullEntry.category,
                tags = fullEntry.tags,
                isFavorite = !fullEntry.isFavorite
            ).onSuccess {
                loadSelectedEntry(it.id)
                VaultSyncWorker.enqueue(app)
            }.onFailure {
                _errorMessage.value = it.message
            }
        }
    }

    fun deleteEntry(entryId: String, onDeleted: () -> Unit) {
        recordUserInteraction()
        viewModelScope.launch {
            _isBusy.value = true
            val res = repo.deleteEntry(entryId)
            _isBusy.value = false
            res.onSuccess {
                _selectedEntry.value = null
                VaultSyncWorker.enqueue(app)
                onDeleted()
            }.onFailure { _errorMessage.value = it.message }
        }
    }

    fun completeNotificationOnboarding(onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            try {
                repo.preferencesStore.setNotificationOnboardingComplete()
                onComplete()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errorMessage.value = app.getString(R.string.error_generic)
            }
        }
    }

    fun setSecurityNotificationCategory(eventType: String, enabled: Boolean) {
        viewModelScope.launch {
            repo.preferencesStore.setNotificationCategory(eventType, enabled)
        }
    }

    fun markSecurityNotificationRead(eventId: String) {
        viewModelScope.launch {
            repo.markSecurityNotificationRead(eventId)
                .onFailure { _errorMessage.value = it.message ?: app.getString(R.string.error_generic) }
        }
    }

    fun refreshSecurityNotifications() {
        viewModelScope.launch {
            runCatching { repo.syncSecurityNotifications() }
                .onFailure { _errorMessage.value = it.message ?: app.getString(R.string.error_network_offline) }
        }
    }

    fun resolveConflict(entryId: String, keepLocal: Boolean) {
        recordUserInteraction()
        viewModelScope.launch {
            repo.resolveConflict(entryId, keepLocal)
                .onSuccess { loadSelectedEntry(entryId) }
                .onFailure { _errorMessage.value = it.message }
        }
    }

    fun syncNow() {
        recordUserInteraction()
        viewModelScope.launch {
            _isBusy.value = true
            clearFeedback()
            try {
                repo.syncWithBackend()
                    .onSuccess {
                        when (val sync = repo.syncState.value) {
                            is SyncState.Synced -> {
                                _statusMessage.value = app.getString(R.string.sync_status_synced)
                            }
                            is SyncState.Conflict -> {
                                _statusMessage.value = app.getString(R.string.sync_status_conflict)
                            }
                            is SyncState.Offline -> {
                                _statusMessage.value = if (sync.pendingCount > 0) {
                                    app.getString(R.string.sync_status_pending, sync.pendingCount)
                                } else {
                                    app.getString(R.string.sync_status_offline)
                                }
                            }
                            is SyncState.Error -> _errorMessage.value = sync.message
                            SyncState.Idle,
                            SyncState.Syncing -> {
                                _errorMessage.value = app.getString(R.string.error_network_offline)
                            }
                        }
                    }
                    .onFailure {
                        _errorMessage.value = it.message ?: app.getString(R.string.error_network_offline)
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errorMessage.value = e.message ?: app.getString(R.string.error_network_offline)
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun refreshDevices() {
        if (_isBusy.value) return
        clearFeedback()
        viewModelScope.launch {
            _isBusy.value = true
            repo.refreshDevicesAndEvents()
                .onFailure { _errorMessage.value = app.getString(R.string.device_refresh_failed) }
            _isBusy.value = false
        }
    }

    fun revokeDevice(deviceId: String) {
        if (_isBusy.value) return
        clearFeedback()
        viewModelScope.launch {
            _isBusy.value = true
            repo.revokeDevice(deviceId)
                .onSuccess { _statusMessage.value = app.getString(R.string.device_revoke_success) }
                .onFailure { _errorMessage.value = app.getString(R.string.device_revoke_failed) }
            _isBusy.value = false
        }
    }

    fun removeRevokedDevice(deviceId: String) {
        if (_isBusy.value) return
        clearFeedback()
        viewModelScope.launch {
            _isBusy.value = true
            repo.removeRevokedDevice(deviceId)
                .onSuccess { _statusMessage.value = app.getString(R.string.device_remove_success) }
                .onFailure { _errorMessage.value = app.getString(R.string.device_remove_failed) }
            _isBusy.value = false
        }
    }

    fun triggerEmergencyLock(revokeOtherDevices: Boolean, onLocked: () -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            clipboard.clearNow()
            clearEphemeralSensitiveUiState()
            val res = repo.triggerEmergencyLock(revokeOtherDevices)
            _isBusy.value = false
            res.onSuccess { notice ->
                _statusMessage.value = notice
                onLocked()
            }.onFailure { _errorMessage.value = it.message }
        }
    }

    fun parseQrPairing(qrUri: String): Result<QrPairingRequest> =
        repo.parseQrPairingRequest(qrUri)

    fun startQrPairingSession() {
        viewModelScope.launch {
            _isBusy.value = true
            clearFeedback()
            _activeQrSession.value?.keyPair?.wipe()
            repo.initiateQrPairing()
                .onSuccess { _activeQrSession.value = it }
                .onFailure { _errorMessage.value = it.message }
            _isBusy.value = false
        }
    }

    fun pollQrPairing(onUnlocked: () -> Unit) {
        val session = _activeQrSession.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            repo.pollAndCompleteQrPairing(session)
                .onSuccess { completed ->
                    if (completed) {
                        _activeQrSession.value = null
                        onUnlocked()
                    } else {
                        _statusMessage.value = "Waiting for trusted device approval…"
                    }
                }
                .onFailure { _errorMessage.value = it.message }
            _isBusy.value = false
        }
    }

    fun approveQrPairing(qrUri: String, onApproved: () -> Unit) {
        recordUserInteraction()
        viewModelScope.launch {
            _isBusy.value = true
            clearFeedback()
            repo.approveQrPairing(qrUri)
                .onSuccess {
                    _statusMessage.value = "Device authorized via encrypted X25519 channel"
                    onApproved()
                }
                .onFailure { _errorMessage.value = it.message }
            _isBusy.value = false
        }
    }

    fun startTotpSetup() {
        viewModelScope.launch {
            _isBusy.value = true
            repo.setupTotp()
                .onSuccess { _totpSetupData.value = it }
                .onFailure { _errorMessage.value = it.message }
            _isBusy.value = false
        }
    }

    fun confirmEnableTotp(code: String) {
        viewModelScope.launch {
            _isBusy.value = true
            repo.confirmEnableTotp(code)
                .onSuccess {
                    _totpSetupData.value = null
                    _statusMessage.value = "Two-factor authentication enabled"
                }
                .onFailure { _errorMessage.value = it.message }
            _isBusy.value = false
        }
    }

    fun disableTotp(code: String) {
        viewModelScope.launch {
            _isBusy.value = true
            repo.disableTotp(code)
                .onSuccess { _statusMessage.value = "Two-factor authentication disabled" }
                .onFailure { _errorMessage.value = it.message }
            _isBusy.value = false
        }
    }

    fun submitSupportTicket(subject: String, category: String, description: String) {
        viewModelScope.launch {
            _isBusy.value = true
            repo.submitSupportTicket(subject, category, description)
                .onSuccess { _statusMessage.value = "Support ticket created (${it.id})" }
                .onFailure { _errorMessage.value = it.message }
            _isBusy.value = false
        }
    }

    fun signOut(onSignedOut: () -> Unit) {
        viewModelScope.launch {
            clipboard.clearNow()
            clearEphemeralSensitiveUiState()
            repo.signOutAccount()
                .onFailure { _statusMessage.value = it.message ?: app.getString(R.string.error_generic) }
            onSignedOut()
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopInactivityMonitor()
        clearEphemeralSensitiveUiState()
    }

    private data class CoreSnapshot(
        val prefs: AppPreferencesState,
        val hasVault: Boolean,
        val unlocked: Boolean,
        val entries: List<VaultEntry>,
        val sync: SyncState
    )

    private data class SecondarySnapshot(
        val devices: List<DeviceInfo>,
        val events: List<SecurityEventInfo>,
        val tickets: List<SupportTicketInfo>,
        val clipSec: Int,
        val audit: SecurityAuditReport
    )

    private data class MetaSnapshot(
        val busy: Boolean,
        val status: String?,
        val error: String?,
        val qr: ActiveQrPairingSession?,
        val totp: Pair<String, String>?
    )

    private data class FullMetaSnapshot(
        val meta: MetaSnapshot,
        val selectedEntry: VaultEntry?,
        val selectedEntryLoading: Boolean,
        val selectedEntryError: String?
    )

    private data class AccountSessionStartup(
        val isReady: Boolean = false,
        val requiresLogin: Boolean = false
    )
}
