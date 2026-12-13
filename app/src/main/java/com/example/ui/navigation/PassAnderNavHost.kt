package com.example.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import com.example.ui.components.PassAnderIcons
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.R
import com.example.domain.model.AppLanguage
import com.example.domain.model.EntryType
import com.example.ui.screens.AboutPassAnderScreen
import com.example.ui.screens.AccountSettingsScreen
import com.example.ui.screens.CategoriesScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DevicesScreen
import com.example.ui.screens.EntryDetailScreen
import com.example.ui.screens.EntryEditorScreen
import com.example.ui.screens.EntryListScreen
import com.example.ui.screens.FoldersScreen
import com.example.ui.screens.LanguageSettingsScreen
import com.example.ui.screens.LoginScreen
import com.example.ui.screens.MasterPasswordSetupScreen
import com.example.ui.screens.QrPairScanScreen
import com.example.ui.screens.QrPairShowScreen
import com.example.ui.screens.RegisterScreen
import com.example.ui.screens.SearchResultsScreen
import com.example.ui.screens.SecurityOverviewScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SupportTicketsScreen
import com.example.ui.screens.TotpSettingsScreen
import com.example.ui.screens.VaultUnlockScreen
import com.example.ui.screens.VerifyEmailScreen
import com.example.ui.screens.WelcomeOnboardingScreen
import com.example.ui.viewmodel.PassAnderUiState
import com.example.ui.viewmodel.PassAnderViewModel
import com.example.util.BiometricAuthHelper

private data class TopNavItem(
    val route: PassAnderRoute,
    val labelRes: Int,
    val icon: ImageVector,
    val tag: String
)

internal fun initialAccountSessionRoute(state: PassAnderUiState): PassAnderRoute? {
    if (!state.accountSessionReady) return null
    if (state.requiresAccountLogin) return PassAnderRoute.Login
    return when {
        state.isVaultUnlocked -> PassAnderRoute.Dashboard
        state.preferences.activeUserId != null && state.hasVaultInitialized -> PassAnderRoute.VaultUnlock
        state.preferences.activeUserId != null -> PassAnderRoute.MasterPasswordSetup
        else -> PassAnderRoute.Welcome
    }
}

@Composable
fun PassAnderAppScaffold(
    activity: FragmentActivity,
    state: PassAnderUiState,
    viewModel: PassAnderViewModel,
    biometricCanUnlock: Boolean,
    biometricAvailability: BiometricAuthHelper.AvailabilityStatus,
    notificationPermissionGranted: Boolean,
    onOpenNotificationSettings: () -> Unit
) {
    if (!state.accountSessionReady) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator()
        }
        return
    }

    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination

    LaunchedEffect(state.accountSessionReady, state.requiresAccountLogin, currentDest) {
        if (
            state.accountSessionReady &&
            state.requiresAccountLogin &&
            currentDest?.hasRoute<PassAnderRoute.Login>() != true
        ) {
            navController.navigate(PassAnderRoute.Login) {
                popUpTo(0) { inclusive = true }
            }
        }
    }

    LaunchedEffect(state.requiresAccountLogin, state.preferences.remoteLockedReason) {
        if (state.requiresAccountLogin) {
            state.preferences.remoteLockedReason?.let { snackbarHostState.showSnackbar(it) }
        }
    }

    // Automatic lock redirect if vault becomes locked while on an authenticated route
    LaunchedEffect(state.isVaultUnlocked, state.preferences.activeUserId, state.hasVaultInitialized) {
        val isOnVaultRoute = currentDest?.let { dest ->
            dest.hasRoute<PassAnderRoute.Dashboard>() ||
                dest.hasRoute<PassAnderRoute.EntryList>() ||
                dest.hasRoute<PassAnderRoute.EntryDetail>() ||
                dest.hasRoute<PassAnderRoute.EntryEditor>() ||
                dest.hasRoute<PassAnderRoute.Categories>() ||
                dest.hasRoute<PassAnderRoute.Folders>() ||
                dest.hasRoute<PassAnderRoute.SearchResults>() ||
                dest.hasRoute<PassAnderRoute.SecurityOverview>() ||
                dest.hasRoute<PassAnderRoute.Devices>() ||
                dest.hasRoute<PassAnderRoute.QrPairScan>() ||
                dest.hasRoute<PassAnderRoute.Settings>() ||
                dest.hasRoute<PassAnderRoute.AccountSettings>() ||
                dest.hasRoute<PassAnderRoute.TotpSettings>()
        } ?: false

        if (!state.requiresAccountLogin && !state.isVaultUnlocked && isOnVaultRoute) {
            val target = if (state.requiresAccountLogin) {
                PassAnderRoute.Login
            } else if (state.preferences.activeUserId != null && state.hasVaultInitialized) {
                PassAnderRoute.VaultUnlock
            } else {
                PassAnderRoute.Welcome
            }
            navController.navigate(target) {
                popUpTo(0) { inclusive = true }
            }
        }
    }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearFeedback()
        }
    }

    val topLevelNavItems = remember {
        listOf(
            TopNavItem(PassAnderRoute.Dashboard, R.string.nav_dashboard, Icons.Filled.Lock, "nav_dashboard"),
            TopNavItem(PassAnderRoute.EntryList(), R.string.nav_entries, Icons.AutoMirrored.Filled.List, "nav_entries"),
            TopNavItem(PassAnderRoute.SecurityOverview, R.string.nav_security, PassAnderIcons.Shield, "nav_security"),
            TopNavItem(PassAnderRoute.Devices, R.string.nav_devices, PassAnderIcons.Devices, "nav_devices"),
            TopNavItem(PassAnderRoute.Settings, R.string.nav_settings, Icons.Filled.Settings, "nav_settings")
        )
    }

    val showChromeNav = state.isVaultUnlocked && currentDest?.let { dest ->
        dest.hasRoute<PassAnderRoute.Dashboard>() ||
            dest.hasRoute<PassAnderRoute.EntryList>() ||
            dest.hasRoute<PassAnderRoute.SecurityOverview>() ||
            dest.hasRoute<PassAnderRoute.Devices>() ||
            dest.hasRoute<PassAnderRoute.Settings>()
    } == true

    val startRoute = remember { requireNotNull(initialAccountSessionRoute(state)) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = showChromeNav && maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (showChromeNav && !useNavRail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        topLevelNavItems.forEach { item ->
                            val selected = when (item.route) {
                                is PassAnderRoute.Dashboard -> currentDest.hasRoute<PassAnderRoute.Dashboard>()
                                is PassAnderRoute.EntryList -> currentDest.hasRoute<PassAnderRoute.EntryList>()
                                is PassAnderRoute.SecurityOverview -> currentDest.hasRoute<PassAnderRoute.SecurityOverview>()
                                is PassAnderRoute.Devices -> currentDest.hasRoute<PassAnderRoute.Devices>()
                                is PassAnderRoute.Settings -> currentDest.hasRoute<PassAnderRoute.Settings>()
                                else -> false
                            }
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(item.route) {
                                        launchSingleTop = true
                                        popUpTo<PassAnderRoute.Dashboard>()
                                    }
                                },
                                icon = { Icon(item.icon, contentDescription = stringResource(item.labelRes)) },
                                label = { Text(stringResource(item.labelRes), maxLines = 1) },
                                modifier = Modifier.testTag(item.tag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        topLevelNavItems.forEach { item ->
                            val selected = when (item.route) {
                                is PassAnderRoute.Dashboard -> currentDest.hasRoute<PassAnderRoute.Dashboard>()
                                is PassAnderRoute.EntryList -> currentDest.hasRoute<PassAnderRoute.EntryList>()
                                is PassAnderRoute.SecurityOverview -> currentDest.hasRoute<PassAnderRoute.SecurityOverview>()
                                is PassAnderRoute.Devices -> currentDest.hasRoute<PassAnderRoute.Devices>()
                                is PassAnderRoute.Settings -> currentDest.hasRoute<PassAnderRoute.Settings>()
                                else -> false
                            }
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(item.route) {
                                        launchSingleTop = true
                                        popUpTo<PassAnderRoute.Dashboard>()
                                    }
                                },
                                icon = { Icon(item.icon, contentDescription = stringResource(item.labelRes)) },
                                label = { Text(stringResource(item.labelRes)) }
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = startRoute,
                    modifier = Modifier.weight(1f)
                ) {
                    composable<PassAnderRoute.Welcome> {
                        WelcomeOnboardingScreen(
                            currentLanguage = state.preferences.language,
                            apiBaseUrl = state.preferences.apiBaseUrl,
                            onToggleLanguage = {
                                val next = if (state.preferences.language == AppLanguage.ENGLISH) {
                                    AppLanguage.PERSIAN
                                } else {
                                    AppLanguage.ENGLISH
                                }
                                viewModel.setLanguage(next)
                            },
                            onSaveServerUrl = { viewModel.updateApiBaseUrl(it) },
                            onCreateCloudAccount = { navController.navigate(PassAnderRoute.Register) },
                            onSignIn = { navController.navigate(PassAnderRoute.Login) },
                            onStartOfflineVault = {
                                viewModel.startOfflineVault {
                                    navController.navigate(PassAnderRoute.MasterPasswordSetup)
                                }
                            }
                        )
                    }

                    composable<PassAnderRoute.Register> {
                        RegisterScreen(
                            isBusy = state.isBusy,
                            errorMessage = state.errorMessage,
                            onBack = { navController.popBackStack() },
                            onRegister = { email, password, deviceName ->
                                viewModel.registerAccount(email, password, deviceName) { devCode ->
                                    if (devCode == null) {
                                        navController.navigate(PassAnderRoute.Login) {
                                            popUpTo<PassAnderRoute.Welcome>()
                                        }
                                    } else {
                                        navController.navigate(PassAnderRoute.VerifyEmail(email.trim().lowercase(), devCode))
                                    }
                                }
                            }
                        )
                    }

                    composable<PassAnderRoute.VerifyEmail> { entry ->
                        val args = entry.toRoute<PassAnderRoute.VerifyEmail>()
                        var latestDevCode by remember { mutableStateOf(args.devCode) }
                        VerifyEmailScreen(
                            email = args.email,
                            devCodeHint = latestDevCode,
                            isBusy = state.isBusy,
                            errorMessage = state.errorMessage,
                            onBack = { navController.popBackStack() },
                            onVerify = { token ->
                                viewModel.verifyEmail(args.email, token) {
                                    navController.navigate(PassAnderRoute.Login) {
                                        popUpTo<PassAnderRoute.Welcome>()
                                    }
                                }
                            },
                            onResend = {
                                viewModel.resendVerification(args.email) { code ->
                                    latestDevCode = code
                                }
                            }
                        )
                    }

                    composable<PassAnderRoute.Login> {
                        LoginScreen(
                            isBusy = state.isBusy,
                            errorMessage = state.errorMessage,
                            onBack = { navController.popBackStack() },
                            onLogin = { email, password, totp ->
                                viewModel.loginAccount(email, password, totp) { hasVault ->
                                    val dest = if (hasVault) {
                                        PassAnderRoute.VaultUnlock
                                    } else {
                                        PassAnderRoute.MasterPasswordSetup
                                    }
                                    navController.navigate(dest) {
                                        popUpTo(0) { inclusive = true }
                                    }
                                }
                            }
                        )
                    }

                    composable<PassAnderRoute.MasterPasswordSetup> {
                        MasterPasswordSetupScreen(
                            isBusy = state.isBusy,
                            errorMessage = state.errorMessage,
                            onBack = { navController.popBackStack() },
                            onInitializeVault = { masterPassword ->
                                viewModel.initializeMasterPassword(masterPassword) {
                                    navController.navigate(PassAnderRoute.Dashboard) {
                                        popUpTo(0) { inclusive = true }
                                    }
                                }
                            }
                        )
                    }

                    composable<PassAnderRoute.VaultUnlock> {
                        val biometricUnavailableMessage = when {
                            biometricAvailability == BiometricAuthHelper.AvailabilityStatus.NO_HARDWARE ->
                                stringResource(R.string.biometric_unavailable_no_hardware)
                            biometricAvailability == BiometricAuthHelper.AvailabilityStatus.NONE_ENROLLED ->
                                stringResource(R.string.biometric_unavailable_none_enrolled)
                            biometricAvailability == BiometricAuthHelper.AvailabilityStatus.SECURITY_UPDATE_REQUIRED ->
                                stringResource(R.string.biometric_unavailable_security_update)
                            biometricAvailability == BiometricAuthHelper.AvailabilityStatus.TEMPORARY_UNAVAILABLE ->
                                stringResource(R.string.biometric_unavailable_temporary)
                            state.preferences.biometricEnabled ->
                                stringResource(R.string.biometric_needs_reenrollment)
                            else -> stringResource(R.string.biometric_not_configured)
                        }
                        VaultUnlockScreen(
                            emailLabel = state.preferences.activeEmail,
                            biometricAvailable = biometricCanUnlock,
                            biometricUnavailableMessage = biometricUnavailableMessage.takeUnless { biometricCanUnlock },
                            isOfflineOnly = state.preferences.offlineOnlyMode,
                            remoteLockedReason = state.preferences.remoteLockedReason,
                            isBusy = state.isBusy,
                            errorMessage = state.errorMessage,
                            onUnlockWithMaster = { master ->
                                viewModel.unlockWithMasterPassword(master) {
                                    navController.navigate(PassAnderRoute.Dashboard) {
                                        popUpTo(0) { inclusive = true }
                                    }
                                }
                            },
                            onUnlockWithBiometrics = {
                                viewModel.triggerBiometricUnlock(activity) {
                                    navController.navigate(PassAnderRoute.Dashboard) {
                                        popUpTo(0) { inclusive = true }
                                    }
                                }
                            },
                            onOpenQrPairing = { navController.navigate(PassAnderRoute.QrPairShow) },
                            onSignOut = {
                                viewModel.signOut {
                                    navController.navigate(PassAnderRoute.Welcome) {
                                        popUpTo(0) { inclusive = true }
                                    }
                                }
                            }
                        )
                    }

                    composable<PassAnderRoute.Dashboard> {
                        DashboardScreen(
                            state = state,
                            onSearchSubmit = { query ->
                                navController.navigate(PassAnderRoute.SearchResults(query))
                            },
                            onOpenEntry = { id -> navController.navigate(PassAnderRoute.EntryDetail(id)) },
                            onCreateEntry = { navController.navigate(PassAnderRoute.EntryEditor(null)) },
                            onOpenCategory = { type ->
                                navController.navigate(PassAnderRoute.EntryList(filterType = type.name))
                            },
                            onOpenAllCategories = { navController.navigate(PassAnderRoute.Categories) },
                            onOpenFolders = { navController.navigate(PassAnderRoute.Folders) },
                            onOpenSecurityOverview = { navController.navigate(PassAnderRoute.SecurityOverview) },
                            onCopySecret = { entry -> viewModel.copyEntrySecret(entry.id, entry.title) },
                            onLockNow = {
                                viewModel.lockVault()
                                navController.navigate(PassAnderRoute.VaultUnlock) {
                                    popUpTo(0) { inclusive = true }
                                }
                            },
                            onEmergencyLock = { navController.navigate(PassAnderRoute.SecurityOverview) },
                            onSyncNow = { viewModel.syncNow() },
                            onDismissNewDeviceAlert = { viewModel.dismissNewDeviceAlert() }
                        )
                    }

                    composable<PassAnderRoute.EntryList> { entry ->
                        val args = entry.toRoute<PassAnderRoute.EntryList>()
                        val filterType = args.filterType?.let { runCatching { EntryType.valueOf(it) }.getOrNull() }
                        EntryListScreen(
                            entries = state.entries,
                            filterType = filterType,
                            filterFolder = args.folder,
                            favoritesOnly = args.favoritesOnly,
                            onBack = if (filterType != null || args.folder != null) {
                                { navController.popBackStack() }
                            } else {
                                null
                            },
                            onOpenEntry = { id -> navController.navigate(PassAnderRoute.EntryDetail(id)) },
                            onCopySecret = { e -> viewModel.copyEntrySecret(e.id, e.title) },
                            onCreateEntry = { navController.navigate(PassAnderRoute.EntryEditor(null)) }
                        )
                    }

                    composable<PassAnderRoute.Categories> {
                        CategoriesScreen(
                            entries = state.entries,
                            onBack = { navController.popBackStack() },
                            onSelectCategory = { type ->
                                navController.navigate(PassAnderRoute.EntryList(filterType = type.name))
                            }
                        )
                    }

                    composable<PassAnderRoute.Folders> {
                        FoldersScreen(
                            entries = state.entries,
                            onBack = { navController.popBackStack() },
                            onSelectFolder = { folder ->
                                navController.navigate(PassAnderRoute.EntryList(folder = folder))
                            }
                        )
                    }

                    composable<PassAnderRoute.SearchResults> { entry ->
                        val args = entry.toRoute<PassAnderRoute.SearchResults>()
                        SearchResultsScreen(
                            entries = state.entries,
                            initialQuery = args.initialQuery,
                            onBack = { navController.popBackStack() },
                            onOpenEntry = { id -> navController.navigate(PassAnderRoute.EntryDetail(id)) },
                            onCopySecret = { e -> viewModel.copyEntrySecret(e.id, e.title) }
                        )
                    }

                    composable<PassAnderRoute.EntryDetail> { entry ->
                        val args = entry.toRoute<PassAnderRoute.EntryDetail>()
                        LaunchedEffect(args.entryId, state.entries) {
                            viewModel.loadSelectedEntry(args.entryId)
                        }
                        DisposableEffect(args.entryId) {
                            onDispose { viewModel.clearSelectedEntry() }
                        }
                        val item = state.selectedEntry?.takeIf { it.id == args.entryId }
                        EntryDetailScreen(
                            entry = item,
                            clipboardSecondsRemaining = state.clipboardSecondsRemaining,
                            onBack = { navController.popBackStack() },
                            onEdit = { id -> navController.navigate(PassAnderRoute.EntryEditor(id)) },
                            onDelete = { id ->
                                viewModel.deleteEntry(id) { navController.popBackStack() }
                            },
                            onToggleFavorite = { e -> viewModel.toggleFavorite(e) },
                            onCopy = { label, value -> viewModel.copySensitive(label, value) },
                            onResolveConflict = { id, keepLocal -> viewModel.resolveConflict(id, keepLocal) }
                        )
                    }

                    composable<PassAnderRoute.EntryEditor> { entry ->
                        val args = entry.toRoute<PassAnderRoute.EntryEditor>()
                        val editId = args.entryId
                        if (editId != null) {
                            LaunchedEffect(editId) {
                                viewModel.loadSelectedEntry(editId)
                            }
                            DisposableEffect(editId) {
                                onDispose { viewModel.clearSelectedEntry() }
                            }
                        }
                        val existing = editId?.let { id -> state.selectedEntry?.takeIf { it.id == id } }
                        if (editId != null && existing == null && state.selectedEntryLoading) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        } else if (editId != null && existing == null && state.selectedEntryError != null) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Column(
                                    horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = state.selectedEntryError,
                                        color = androidx.compose.material3.MaterialTheme.colorScheme.error
                                    )
                                    OutlinedButton(onClick = { viewModel.loadSelectedEntry(editId) }) {
                                        Text(stringResource(R.string.action_retry))
                                    }
                                }
                            }
                        } else {
                            EntryEditorScreen(
                                existingEntry = existing,
                                onBack = { navController.popBackStack() },
                                onSave = { type, title, user, secret, host, notes, folder, cat, tags, fav ->
                                    viewModel.saveEntry(
                                        existingId = existing?.id,
                                        entryType = type,
                                        title = title,
                                        username = user,
                                        secret = secret,
                                        host = host,
                                        notes = notes,
                                        folder = folder,
                                        category = cat,
                                        tagsRaw = tags,
                                        isFavorite = fav
                                    ) {
                                        navController.popBackStack()
                                    }
                                }
                            )
                        }
                    }

                    composable<PassAnderRoute.SecurityOverview> {
                        SecurityOverviewScreen(
                            report = state.auditReport,
                            events = state.securityEvents,
                            onBack = null,
                            onOpenEntry = { id -> navController.navigate(PassAnderRoute.EntryDetail(id)) },
                            onMarkSecurityEventRead = viewModel::markSecurityNotificationRead,
                            onRefreshSecurityEvents = viewModel::refreshSecurityNotifications,
                            onTriggerEmergencyLock = { revokeOthers ->
                                viewModel.triggerEmergencyLock(revokeOthers) {
                                    navController.navigate(PassAnderRoute.VaultUnlock) {
                                        popUpTo(0) { inclusive = true }
                                    }
                                }
                            }
                        )
                    }

                    composable<PassAnderRoute.Devices> {
                        DevicesScreen(
                            devices = state.devices,
                            isOfflineOnly = state.preferences.offlineOnlyMode,
                            isBusy = state.isBusy,
                            errorMessage = state.errorMessage,
                            onBack = null,
                            onRefresh = { viewModel.refreshDevices() },
                            onRevokeDevice = { id -> viewModel.revokeDevice(id) },
                            onRemoveDevice = { id -> viewModel.removeRevokedDevice(id) },
                            onAuthorizeViaQr = { navController.navigate(PassAnderRoute.QrPairScan) }
                        )
                    }

                    composable<PassAnderRoute.QrPairShow> {
                        QrPairShowScreen(
                            activeSession = state.activeQrSession,
                            isBusy = state.isBusy,
                            statusMessage = state.statusMessage,
                            errorMessage = state.errorMessage,
                            onBack = { navController.popBackStack() },
                            onStartSession = { viewModel.startQrPairingSession() },
                            onCheckStatus = {
                                viewModel.pollQrPairing {
                                    navController.navigate(PassAnderRoute.Dashboard) {
                                        popUpTo(0) { inclusive = true }
                                    }
                                }
                            }
                        )
                    }

                    composable<PassAnderRoute.QrPairScan> {
                        QrPairScanScreen(
                            isBusy = state.isBusy,
                            errorMessage = state.errorMessage,
                            onBack = { navController.popBackStack() },
                            onParseQrUri = { uri -> viewModel.parseQrPairing(uri) },
                            onApproveQrUri = { uri ->
                                viewModel.approveQrPairing(uri) { navController.popBackStack() }
                            }
                        )
                    }

                    composable<PassAnderRoute.Settings> {
                        SettingsScreen(
                            prefs = state.preferences,
                            notificationPermissionGranted = notificationPermissionGranted,
                            onOpenNotificationSettings = onOpenNotificationSettings,
                            onSetSecurityNotificationCategory = viewModel::setSecurityNotificationCategory,
                            onOpenAccountSettings = { navController.navigate(PassAnderRoute.AccountSettings) },
                            onOpenTotpSettings = { navController.navigate(PassAnderRoute.TotpSettings) },
                            onOpenLanguageSettings = { navController.navigate(PassAnderRoute.LanguageSettings) },
                            onOpenSupportTickets = { navController.navigate(PassAnderRoute.SupportTickets) },
                            onOpenAbout = { navController.navigate(PassAnderRoute.About) },
                            onThemeChange = { viewModel.setThemeMode(it) },
                            onLockVault = {
                                viewModel.lockVault()
                                navController.navigate(PassAnderRoute.VaultUnlock) {
                                    popUpTo(0) { inclusive = true }
                                }
                            },
                            onSignOut = {
                                viewModel.signOut {
                                    navController.navigate(PassAnderRoute.Welcome) {
                                        popUpTo(0) { inclusive = true }
                                    }
                                }
                            }
                        )
                    }

                    composable<PassAnderRoute.AccountSettings> {
                        val biometricAvailabilityMessage =
                            BiometricAuthHelper.availabilityMessage(
                                LocalContext.current,
                                biometricAvailability
                            )
                        AccountSettingsScreen(
                            prefs = state.preferences,
                            biometricAvailability = biometricAvailability,
                            biometricAvailabilityMessage = biometricAvailabilityMessage,
                            isBusy = state.isBusy,
                            statusMessage = state.statusMessage,
                            errorMessage = state.errorMessage,
                            onBack = { navController.popBackStack() },
                            onToggleBiometrics = { enable ->
                                viewModel.toggleBiometricEnrollment(activity, enable)
                            },
                            onAutoLockChange = { viewModel.setAutoLockTimeout(it) },
                            onChangeMasterPassword = { oldPwd, newPwd ->
                                viewModel.changeMasterPassword(oldPwd, newPwd) {}
                            },
                            onUpdateServerUrl = { viewModel.updateApiBaseUrl(it) }
                        )
                    }

                    composable<PassAnderRoute.TotpSettings> {
                        TotpSettingsScreen(
                            totpEnabled = state.preferences.totpEnabled,
                            setupData = state.totpSetupData,
                            isBusy = state.isBusy,
                            statusMessage = state.statusMessage,
                            errorMessage = state.errorMessage,
                            onBack = { navController.popBackStack() },
                            onGenerateSecret = { viewModel.startTotpSetup() },
                            onConfirmEnable = { code -> viewModel.confirmEnableTotp(code) },
                            onDisable = { code -> viewModel.disableTotp(code) }
                        )
                    }

                    composable<PassAnderRoute.LanguageSettings> {
                        LanguageSettingsScreen(
                            currentLanguage = state.preferences.language,
                            onBack = { navController.popBackStack() },
                            onSelectLanguage = { viewModel.setLanguage(it) }
                        )
                    }

                    composable<PassAnderRoute.SupportTickets> {
                        SupportTicketsScreen(
                            accountEmail = state.preferences.activeEmail,
                            deviceId = state.preferences.deviceId,
                            tickets = state.supportTickets,
                            isBusy = state.isBusy,
                            statusMessage = state.statusMessage,
                            errorMessage = state.errorMessage,
                            onBack = { navController.popBackStack() },
                            onSubmitTicket = { sub, cat, desc ->
                                viewModel.submitSupportTicket(sub, cat, desc)
                            }
                        )
                    }

                    composable<PassAnderRoute.About> {
                        AboutPassAnderScreen(onBack = { navController.popBackStack() })
                    }
                }
            }
        }
    }
}
