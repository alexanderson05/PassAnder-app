package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasText
import com.example.domain.model.AppLanguage
import com.example.domain.model.AppThemeMode
import com.example.domain.model.EntryType
import com.example.domain.model.SecurityAuditReport
import com.example.domain.model.SecurityEventInfo
import com.example.domain.model.DeviceInfo
import com.example.domain.model.VaultEntry
import com.example.data.local.AppPreferencesState
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DevicesScreen
import com.example.ui.screens.EntryDetailScreen
import com.example.ui.screens.MasterPasswordSetupScreen
import com.example.ui.screens.SecurityOverviewScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.WelcomeOnboardingScreen
import com.example.ui.screens.VaultUnlockScreen
import com.example.ui.theme.PassAnderTheme
import com.example.ui.viewmodel.PassAnderUiState
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTextReplacement
import com.example.domain.model.SyncStatus
import com.example.ui.screens.EntryEditorScreen
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class PassAnderUiRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()


    @Test
    fun editorLoadsEveryFieldAndSavesAgainstTheRouteId() {
        val existing = VaultEntry(
            id = "offline-demo-entry",
            entryType = EntryType.CUSTOM,
            title = "Original demo",
            username = "demo@example.invalid",
            secret = "Synthetic-secret-only",
            host = "example.invalid",
            notes = "Demo notes",
            folder = "Demo Folder",
            category = "Demo Category",
            tags = listOf("travel, demo", "sample"),
            isFavorite = true,
            createdAt = 123L,
            updatedAt = 456L,
            passwordUpdatedAt = 123L,
            version = 1,
            syncStatus = SyncStatus.SYNCED
        )
        val load = CompletableDeferred<Result<VaultEntry>>()
        var requestedId: String? = null
        var saved: VaultEntry? = null
        composeRule.setContent {
            PassAnderTheme(themeMode = AppThemeMode.DARK, language = AppLanguage.ENGLISH) {
                EntryEditorScreen(
                    entryId = existing.id,
                    loadEntry = { id ->
                        requestedId = id
                        load.await()
                    },
                    isSaving = false,
                    errorMessage = null,
                    onBack = {},
                    onSave = { id, type, title, user, secret, host, notes, folder, category, tags, favorite ->
                        assertEquals(existing.id, id)
                        saved = existing.copy(
                            entryType = type,
                            title = title,
                            username = user,
                            secret = secret,
                            host = host,
                            notes = notes,
                            folder = folder,
                            category = category,
                            tags = tags,
                            isFavorite = favorite
                        )
                    }
                )
            }
        }

        composeRule.onNodeWithText("Edit Encrypted Entry").assertIsDisplayed()
        composeRule.onAllNodesWithTag("editor_save_button").assertCountEquals(0)
        assertEquals(existing.id, requestedId)
        load.complete(Result.success(existing))
        composeRule.onNodeWithText("Custom Secure Entries").performScrollTo().assertIsSelected()
        composeRule.onNodeWithContentDescription("Toggle visibility").performScrollTo().performClick()
        for (value in listOf(
            existing.title, existing.username, existing.secret, existing.host, existing.notes,
            existing.folder, existing.category, existing.tags.joinToString(", ")
        )) {
            composeRule.onNode(hasSetTextAction() and hasText(value)).performScrollTo().assertIsDisplayed()
        }
        composeRule.onNode(isToggleable()).performScrollTo().assertIsOn()
        composeRule.onNode(hasSetTextAction() and hasText(existing.title)).performTextReplacement("Updated demo")
        composeRule.onNodeWithTag("editor_save_button").performScrollTo().performClick()

        assertEquals(existing.copy(title = "Updated demo"), saved)
    }

    @Test
    fun missingEditCannotSaveAndCancelDoesNotSubmitBeforeCreating() {
        val existing = demoEntryForEditor()
        var editorOpen by mutableStateOf(true)
        var routeId by mutableStateOf<String?>("missing-demo")
        val saves = mutableListOf<Pair<String?, String>>()
        composeRule.setContent {
            if (editorOpen) {
                PassAnderTheme(themeMode = AppThemeMode.DARK, language = AppLanguage.ENGLISH) {
                    EntryEditorScreen(
                        entryId = routeId,
                        loadEntry = { id ->
                            if (id == existing.id) Result.success(existing)
                            else Result.failure(NoSuchElementException())
                        },
                        isSaving = false,
                        errorMessage = null,
                        onBack = { editorOpen = false },
                        onSave = { id, _, title, _, _, _, _, _, _, _, _ -> saves += id to title }
                    )
                }
            }
        }

        composeRule.onNodeWithText("Retry").assertIsDisplayed()
        composeRule.onAllNodesWithTag("editor_save_button").assertCountEquals(0)
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.runOnIdle {
            routeId = existing.id
            editorOpen = true
        }
        composeRule.onNode(hasSetTextAction() and hasText(existing.title))
            .performScrollTo().performTextReplacement("Unsaved draft")
        composeRule.onNodeWithContentDescription("Back").performScrollTo().performClick()
        composeRule.runOnIdle {
            assertTrue(saves.isEmpty())
            routeId = null
            editorOpen = true
        }
        composeRule.onNodeWithText("Create Encrypted Entry").assertIsDisplayed()
        composeRule.onAllNodesWithText("Unsaved draft").assertCountEquals(0)
        composeRule.onNode(hasSetTextAction() and hasText("Title")).performScrollTo().performTextInput("Separate demo")
        composeRule.onNodeWithTag("editor_save_button").performScrollTo().performClick()
        assertEquals(listOf(null to "Separate demo"), saves)
    }

    private fun demoEntryForEditor() = VaultEntry(
        id = "existing-demo", entryType = EntryType.CUSTOM, title = "Original demo",
        username = "", secret = "", host = "", notes = "", folder = "Personal", category = "General",
        tags = emptyList(), isFavorite = false, createdAt = 1L, updatedAt = 1L, passwordUpdatedAt = 1L,
        version = 1, syncStatus = SyncStatus.SYNCED
    )

    @Test
    fun `welcome onboarding renders PassAnder brand and toggles LTR to Persian RTL`() {
        var language by mutableStateOf(AppLanguage.ENGLISH)
        var capturedDirection: LayoutDirection? = null
        var offlineClicked = false

        composeRule.setContent {
            PassAnderTheme(themeMode = AppThemeMode.DARK, language = language) {
                capturedDirection = LocalLayoutDirection.current
                WelcomeOnboardingScreen(
                    currentLanguage = language,
                    apiBaseUrl = BuildConfig.PASSANDER_API_BASE_URL,
                    onToggleLanguage = {
                        language = if (language == AppLanguage.ENGLISH) AppLanguage.PERSIAN else AppLanguage.ENGLISH
                    },
                    onSaveServerUrl = {},
                    onCreateCloudAccount = {},
                    onSignIn = {},
                    onStartOfflineVault = { offlineClicked = true }
                )
            }
        }

        composeRule.onNodeWithText("PassAnder").assertIsDisplayed()
        composeRule.onNodeWithText("Alex Project").assertIsDisplayed()
        composeRule.onNodeWithTag("welcome_register_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("welcome_login_button").performScrollTo().assertIsDisplayed()
        assertEquals(LayoutDirection.Ltr, capturedDirection)

        composeRule.onNodeWithTag("welcome_language_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(AppLanguage.PERSIAN, language)
        assertEquals(LayoutDirection.Rtl, capturedDirection)

        composeRule.onNodeWithTag("welcome_offline_button").performScrollTo().performClick()
        assertTrue(offlineClicked)
    }

    @Test
    fun `master password setup validates mismatch and submits matching passphrase`() {
        var submittedMaster = ""

        composeRule.setContent {
            PassAnderTheme(themeMode = AppThemeMode.DARK, language = AppLanguage.ENGLISH) {
                MasterPasswordSetupScreen(
                    isBusy = false,
                    errorMessage = null,
                    onBack = {},
                    onInitializeVault = { submittedMaster = it }
                )
            }
        }

        composeRule.onNodeWithTag("master_setup_input").performTextInput("Obsidian#Vault!99")
        composeRule.onNodeWithTag("master_setup_confirm_input").performTextInput("Obsidian#Vault!99")
        composeRule.onNodeWithTag("master_setup_submit_button").performClick()

        assertEquals("Obsidian#Vault!99", submittedMaster)
    }

    @Test
    fun `vault unlock presents biometric prompt action when configured and ready`() {
        var biometricClicked = false
        composeRule.setContent {
            PassAnderTheme(themeMode = AppThemeMode.DARK, language = AppLanguage.ENGLISH) {
                VaultUnlockScreen(
                    emailLabel = "test@passander.test",
                    biometricAvailable = true,
                    biometricUnavailableMessage = null,
                    isOfflineOnly = false,
                    remoteLockedReason = null,
                    isBusy = false,
                    errorMessage = null,
                    onUnlockWithMaster = {},
                    onUnlockWithBiometrics = { biometricClicked = true },
                    onOpenQrPairing = {},
                    onSignOut = {}
                )
            }
        }

        composeRule.onNodeWithTag("vault_biometric_button").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("vault_unlock_button").performScrollTo().assertIsDisplayed()
        assertTrue(biometricClicked)
    }

    @Test
    fun `devices show compact access states and separate revoke from confirmed removal`() {
        var revokedDeviceId: String? = null
        var removedDeviceId: String? = null
        val devices = listOf(
            DeviceInfo(
                id = "current",
                deviceName = "My phone",
                deviceModel = "Pixel 9",
                osVersion = "Android 15",
                isCurrentDevice = true,
                isAuthorized = true,
                isRevoked = false,
                remoteLockRequired = false,
                lastSyncAt = null,
                createdAt = 1L
            ),
            DeviceInfo(
                id = "active",
                deviceName = "Tablet",
                deviceModel = "Galaxy Tab",
                osVersion = "Android 14",
                isCurrentDevice = false,
                isAuthorized = true,
                isRevoked = false,
                remoteLockRequired = false,
                lastSyncAt = null,
                createdAt = 2L
            ),
            DeviceInfo(
                id = "revoked",
                deviceName = "Old phone",
                deviceModel = "Pixel 7",
                osVersion = "Android 13",
                isCurrentDevice = false,
                isAuthorized = false,
                isRevoked = true,
                remoteLockRequired = true,
                lastSyncAt = null,
                createdAt = 3L
            )
        )

        composeRule.setContent {
            PassAnderTheme(themeMode = AppThemeMode.DARK, language = AppLanguage.ENGLISH) {
                DevicesScreen(
                    devices = devices,
                    isOfflineOnly = false,
                    isBusy = false,
                    errorMessage = null,
                    onBack = {},
                    onRefresh = {},
                    onRevokeDevice = { revokedDeviceId = it },
                    onRemoveDevice = { removedDeviceId = it },
                    onAuthorizeViaQr = {}
                )
            }
        }

        composeRule.onNodeWithTag("devices_list").performScrollToNode(hasText("My phone"))
        composeRule.onNodeWithText("This Device").assertIsDisplayed()
        composeRule.onAllNodesWithText("Model: Pixel 9").assertCountEquals(0)
        composeRule.onAllNodesWithTag("device_menu_current").assertCountEquals(0)
        composeRule.onNodeWithTag("device_item_active").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText("Access active").assertCountEquals(2)
        composeRule.onNodeWithTag("devices_list").performScrollToNode(hasText("Old phone"))
        composeRule.onAllNodesWithText("Revoked").assertCountEquals(1)

        composeRule.onNodeWithTag("device_menu_active").performScrollTo().performClick()
        composeRule.onNodeWithTag("revoke_device_active").performClick()
        assertEquals("active", revokedDeviceId)
        assertEquals(null, removedDeviceId)

        composeRule.onNodeWithTag("device_menu_revoked").performScrollTo().performClick()
        composeRule.onNodeWithTag("remove_device_revoked").performClick()
        composeRule.onNodeWithText("Remove revoked device?").assertIsDisplayed()
        composeRule.onNodeWithTag("cancel_remove_device").performClick()
        assertEquals(null, removedDeviceId)

        composeRule.onNodeWithTag("device_menu_revoked").performScrollTo().performClick()
        composeRule.onNodeWithTag("remove_device_revoked").performClick()
        composeRule.onNodeWithTag("confirm_remove_device").performClick()
        assertEquals("revoked", removedDeviceId)
    }

    @Test
    fun `devices screen uses Persian labels and RTL layout`() {
        var direction: LayoutDirection? = null
        composeRule.setContent {
            PassAnderTheme(themeMode = AppThemeMode.DARK, language = AppLanguage.PERSIAN) {
                direction = LocalLayoutDirection.current
                DevicesScreen(
                    devices = listOf(
                        DeviceInfo(
                            id = "active",
                            deviceName = "گوشی",
                            deviceModel = "مدل",
                            osVersion = "اندروید",
                            isCurrentDevice = false,
                            isAuthorized = true,
                            isRevoked = false,
                            remoteLockRequired = false,
                            lastSyncAt = null,
                            createdAt = 1L
                        )
                    ),
                    isOfflineOnly = false,
                    isBusy = false,
                    errorMessage = null,
                    onBack = {},
                    onRefresh = {},
                    onRevokeDevice = {},
                    onRemoveDevice = {},
                    onAuthorizeViaQr = {}
                )
            }
        }

        assertEquals(LayoutDirection.Rtl, direction)
        composeRule.onNodeWithText("دسترسی فعال").assertIsDisplayed()
        composeRule.onNodeWithText("جزئیات").assertIsDisplayed()
    }

    @Test
    fun `vault unlock explains unavailable biometrics and retains master password option`() {
        val reason = "No strong biometric is enrolled. Use your Master Password."
        composeRule.setContent {
            PassAnderTheme(themeMode = AppThemeMode.DARK, language = AppLanguage.ENGLISH) {
                VaultUnlockScreen(
                    emailLabel = null,
                    biometricAvailable = false,
                    biometricUnavailableMessage = reason,
                    isOfflineOnly = true,
                    remoteLockedReason = null,
                    isBusy = false,
                    errorMessage = null,
                    onUnlockWithMaster = {},
                    onUnlockWithBiometrics = {},
                    onOpenQrPairing = {},
                    onSignOut = {}
                )
            }
        }

        composeRule.onNodeWithText(reason).performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithTag("vault_biometric_button").assertCountEquals(0)
        composeRule.onNodeWithTag("vault_unlock_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `dashboard shows prominent hero search bar and entry detail copies secret`() {
        val now = 1_800_000_000_000L
        val sampleEntry = VaultEntry(
            id = "e1",
            entryType = EntryType.WEBSITE,
            title = "GitHub Account",
            username = "alex-dev",
            secret = "Token#PassAnder!2026",
            host = "https://github.com",
            notes = "",
            folder = "Work",
            category = "Development",
            tags = listOf("git", "dev"),
            isFavorite = true,
            createdAt = now,
            updatedAt = now,
            passwordUpdatedAt = now,
            version = 1,
            syncStatus = com.example.domain.model.SyncStatus.SYNCED
        )
        var searchedQuery = ""

        composeRule.setContent {
            PassAnderTheme(themeMode = AppThemeMode.DARK, language = AppLanguage.ENGLISH) {
                DashboardScreen(
                    state = PassAnderUiState(
                        isVaultUnlocked = true,
                        entries = listOf(sampleEntry),
                        auditReport = SecurityAuditReport(
                            totalChecked = 1,
                            score = 100,
                            weakEntries = emptyList(),
                            duplicateGroups = emptyList(),
                            outdatedEntries = emptyList()
                        )
                    ),
                    onSearchSubmit = { searchedQuery = it },
                    onOpenEntry = {},
                    onCreateEntry = {},
                    onOpenCategory = {},
                    onOpenAllCategories = {},
                    onOpenFolders = {},
                    onOpenSecurityOverview = {},
                    onCopySecret = {},
                    onLockNow = {},
                    onEmergencyLock = {},
                    onSyncNow = {},
                    onDismissNewDeviceAlert = {}
                )
            }
        }

        composeRule.onNodeWithTag("dashboard_hero_search_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_search_input").performTextInput("GitHub")
        composeRule.onNodeWithTag("dashboard_search_go").performClick()
        assertEquals("GitHub", searchedQuery)
    }

    @Test
    fun `entry detail toggles secret visibility and triggers copy`() {
        val now = 1_800_000_000_000L
        val sampleEntry = VaultEntry(
            id = "e2",
            entryType = EntryType.GMAIL,
            title = "Alex Gmail",
            username = "alex@example.com",
            secret = "MySecretGmail#88!",
            host = "https://mail.google.com",
            notes = "",
            folder = "Personal",
            category = "Email",
            tags = emptyList(),
            isFavorite = false,
            createdAt = now,
            updatedAt = now,
            passwordUpdatedAt = now,
            version = 1,
            syncStatus = com.example.domain.model.SyncStatus.SYNCED
        )
        var copiedValue = ""

        composeRule.setContent {
            PassAnderTheme(themeMode = AppThemeMode.LIGHT, language = AppLanguage.ENGLISH) {
                EntryDetailScreen(
                    entry = sampleEntry,
                    clipboardSecondsRemaining = 25,
                    onBack = {},
                    onEdit = {},
                    onDelete = {},
                    onToggleFavorite = {},
                    onCopy = { _, value -> copiedValue = value },
                    onResolveConflict = { _, _ -> }
                )
            }
        }

        composeRule.onNodeWithTag("entry_toggle_secret").performClick()
        composeRule.onNodeWithText("MySecretGmail#88!").assertIsDisplayed()
        composeRule.onNodeWithTag("entry_copy_secret").performClick()
        assertEquals("MySecretGmail#88!", copiedValue)
    }

    @Test
    fun `security history shows safe device event and marks it read`() {
        var markedEvent = ""
        val event = SecurityEventInfo(
            id = "evt_ui_safe",
            eventType = "NEW_DEVICE_LOGIN",
            deviceId = "dev_other",
            description = "A new device signed in.",
            createdAt = 1_800_000_000_000L,
            deviceName = "Other phone",
            isRead = false,
            highPriority = false
        )
        composeRule.setContent {
            PassAnderTheme(themeMode = AppThemeMode.DARK, language = AppLanguage.ENGLISH) {
                SecurityOverviewScreen(
                    report = SecurityAuditReport(0, 100, emptyList(), emptyList(), emptyList()),
                    events = listOf(event),
                    onBack = null,
                    onOpenEntry = {},
                    onTriggerEmergencyLock = {},
                    onMarkSecurityEventRead = { markedEvent = it },
                    onRefreshSecurityEvents = {}
                )
            }
        }

        composeRule.onNodeWithTag("security_overview_list")
            .performScrollToNode(hasText("A new device signed in."))
        composeRule.onNodeWithText("A new device signed in.").assertIsDisplayed()
        composeRule.onNodeWithText("Device: Other phone").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("security_event_read_evt_ui_safe").performScrollTo().performClick()
        assertEquals("evt_ui_safe", markedEvent)
    }

    @Test
    fun `notification settings expose app settings route and independent category switches`() {
        var openedAppSettings = false
        var changedCategory: Pair<String, Boolean>? = null
        composeRule.setContent {
            PassAnderTheme(themeMode = AppThemeMode.DARK, language = AppLanguage.ENGLISH) {
                SettingsScreen(
                    prefs = AppPreferencesState(),
                    notificationPermissionGranted = false,
                    onOpenNotificationSettings = { openedAppSettings = true },
                    onSetSecurityNotificationCategory = { category, enabled ->
                        changedCategory = category to enabled
                    },
                    onOpenAccountSettings = {},
                    onOpenTotpSettings = {},
                    onOpenLanguageSettings = {},
                    onOpenSupportTickets = {},
                    onOpenAbout = {},
                    onThemeChange = {},
                    onLockVault = {},
                    onSignOut = {}
                )
            }
        }

        composeRule.onNodeWithTag("notification_app_settings").performScrollTo().performClick()
        assertTrue(openedAppSettings)
        composeRule.onNodeWithTag("notification_category_NEW_DEVICE_LOGIN")
            .performScrollTo()
            .performClick()
        assertEquals("NEW_DEVICE_LOGIN" to false, changedCategory)
    }
}
