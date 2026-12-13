package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.sync.SecurityNotificationWorker
import com.example.ui.navigation.PassAnderAppScaffold
import com.example.ui.theme.PassAnderTheme
import com.example.ui.viewmodel.PassAnderViewModel
import com.example.util.BiometricAuthHelper
import com.example.util.NotificationPermissionPolicy
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : FragmentActivity() {

    private val viewModel: PassAnderViewModel by viewModels()
    private val biometricReadinessVersion = MutableStateFlow(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Screenshot & recent-apps thumbnail protection across sensitive vault screens
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        enableEdgeToEdge()

        val app = application as PassAnderApp
        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val readinessVersion by biometricReadinessVersion.collectAsStateWithLifecycle()
            var notificationsGranted by remember { mutableStateOf(hasNotificationPermission()) }
            var showNotificationRationale by remember { mutableStateOf(false) }
            var biometricReady by remember { mutableStateOf(false) }
            var biometricAvailability by remember {
                mutableStateOf(BiometricAuthHelper.AvailabilityStatus.TEMPORARY_UNAVAILABLE)
            }

            LaunchedEffect(
                readinessVersion,
                state.preferences.biometricEnabled,
                state.preferences.activeUserId,
                state.preferences.emergencyLockActive,
                state.isVaultUnlocked,
                state.hasVaultInitialized
            ) {
                biometricAvailability = BiometricAuthHelper.getStrongBiometricAvailabilityStatus(this@MainActivity)
                biometricReady = biometricAvailability == BiometricAuthHelper.AvailabilityStatus.AVAILABLE &&
                    app.vaultRepository.canUseBiometricUnlock()
            }

            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { granted ->
                notificationsGranted = granted
                viewModel.completeNotificationOnboarding()
            }

            LaunchedEffect(
                state.accountSessionReady,
                state.preferences.activeUserId,
                state.preferences.accessToken,
                state.preferences.offlineOnlyMode
            ) {
                if (
                    state.accountSessionReady &&
                    state.preferences.activeUserId != null &&
                    state.preferences.accessToken != null &&
                    !state.preferences.offlineOnlyMode
                ) {
                    app.refreshFcmRegistration()
                }
            }

            LaunchedEffect(
                readinessVersion,
                state.accountSessionReady,
                state.preferences.notificationOnboardingComplete
            ) {
                notificationsGranted = hasNotificationPermission()
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    if (!state.preferences.notificationOnboardingComplete) {
                        viewModel.completeNotificationOnboarding()
                    }
                } else if (notificationsGranted) {
                    if (!state.preferences.notificationOnboardingComplete) {
                        viewModel.completeNotificationOnboarding()
                    }
                } else if (
                    state.accountSessionReady &&
                    NotificationPermissionPolicy.shouldShowFirstUseExplanation(
                        Build.VERSION.SDK_INT,
                        notificationsGranted,
                        state.preferences.notificationOnboardingComplete,
                        state.preferences.activeUserId != null
                    )
                ) {
                    showNotificationRationale = true
                }
            }

            PassAnderTheme(
                themeMode = state.preferences.themeMode,
                language = state.preferences.language
            ) {
                PassAnderAppScaffold(
                    activity = this@MainActivity,
                    state = state,
                    viewModel = viewModel,
                    biometricCanUnlock = biometricReady,
                    biometricAvailability = biometricAvailability,
                    notificationPermissionGranted = notificationsGranted,
                    onOpenNotificationSettings = {
                        startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", packageName, null)
                            }
                        )
                    }
                )
            }

            if (showNotificationRationale) {
                AlertDialog(
                    onDismissRequest = {
                        showNotificationRationale = false
                        viewModel.completeNotificationOnboarding()
                    },
                    title = { Text(getString(R.string.notification_permission_title)) },
                    text = { Text(getString(R.string.notification_permission_rationale)) },
                    confirmButton = {
                        TextButton(onClick = {
                            showNotificationRationale = false
                            viewModel.completeNotificationOnboarding {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }) {
                            Text(getString(R.string.action_allow_notifications))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = {
                            showNotificationRationale = false
                            viewModel.completeNotificationOnboarding()
                        }) {
                            Text(getString(R.string.action_not_now))
                        }
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        biometricReadinessVersion.value++
        SecurityNotificationWorker.enqueueNow(this)
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        viewModel.recordUserInteraction()
    }

    override fun onStart() {
        super.onStart()
        viewModel.onAppForegrounded()
    }

    override fun onStop() {
        super.onStop()
        viewModel.onAppBackgrounded()
    }

    private fun hasNotificationPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
}
