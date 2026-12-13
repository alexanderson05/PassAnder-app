package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.runtime.DisposableEffect
import com.example.ui.components.PassAnderIcons
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.AppPreferencesState
import com.example.domain.model.AppLanguage
import com.example.domain.model.AppThemeMode
import com.example.domain.model.AutoLockTimeout
import com.example.ui.components.EmeraldPrimaryButton
import com.example.ui.components.GlassMetallicCard
import com.example.ui.components.PassAnderAtmosphereBackground
import com.example.ui.components.PassAnderTopBar
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.util.BiometricAuthHelper
import com.example.util.QrCodeRenderer

@Composable
fun SettingsScreen(
    prefs: AppPreferencesState,
    notificationPermissionGranted: Boolean,
    onOpenNotificationSettings: () -> Unit,
    onSetSecurityNotificationCategory: (String, Boolean) -> Unit,
    onOpenAccountSettings: () -> Unit,
    onOpenTotpSettings: () -> Unit,
    onOpenLanguageSettings: () -> Unit,
    onOpenSupportTickets: () -> Unit,
    onOpenAbout: () -> Unit,
    onThemeChange: (AppThemeMode) -> Unit,
    onLockVault: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    PassAnderAtmosphereBackground(modifier = modifier) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                PassAnderTopBar(title = stringResource(R.string.settings_title))
            }

            item {
                GlassMetallicCard(accentColor = MaterialTheme.colorScheme.primary) {
                    Text(
                        text = prefs.activeEmail ?: "Offline Local Vault",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (prefs.offlineOnlyMode) {
                            stringResource(R.string.sync_status_offline)
                        } else {
                            "Worker: ${prefs.apiBaseUrl}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                SettingsRowCard(
                    icon = Icons.Filled.AccountCircle,
                    title = stringResource(R.string.account_settings_title),
                    subtitle = "${stringResource(R.string.biometric_toggle_title)} • ${stringResource(R.string.change_master_title)}",
                    onClick = onOpenAccountSettings,
                    testTag = "settings_account_row"
                )
            }

            item {
                GlassMetallicCard(accentColor = MaterialTheme.colorScheme.primary) {
                    Text(
                        stringResource(R.string.security_notifications_title),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.security_notifications_explanation),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!notificationPermissionGranted) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.notification_permission_required),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        OutlinedButton(
                            onClick = onOpenNotificationSettings,
                            modifier = Modifier.fillMaxWidth().testTag("notification_app_settings")
                        ) {
                            Text(stringResource(R.string.action_open_app_settings))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    NotificationCategoryRow(
                        title = stringResource(R.string.notification_category_new_device),
                        eventType = "NEW_DEVICE_LOGIN",
                        checked = prefs.notifyNewDeviceLogins,
                        onCheckedChange = onSetSecurityNotificationCategory
                    )
                    NotificationCategoryRow(
                        title = stringResource(R.string.notification_category_vault_unlock),
                        eventType = "VAULT_UNLOCKED",
                        checked = prefs.notifyVaultUnlocks,
                        onCheckedChange = onSetSecurityNotificationCategory
                    )
                    NotificationCategoryRow(
                        title = stringResource(R.string.notification_category_new_item),
                        eventType = "VAULT_ITEM_CREATED",
                        checked = prefs.notifyNewItems,
                        onCheckedChange = onSetSecurityNotificationCategory
                    )
                    NotificationCategoryRow(
                        title = stringResource(R.string.notification_category_deletion),
                        eventType = "VAULT_ITEM_DELETED",
                        checked = prefs.notifyDeletions,
                        onCheckedChange = onSetSecurityNotificationCategory
                    )
                    NotificationCategoryRow(
                        title = stringResource(R.string.notification_category_bulk_delete),
                        eventType = "BULK_DELETE_DETECTED",
                        checked = prefs.notifyBulkDeleteIncidents,
                        onCheckedChange = onSetSecurityNotificationCategory
                    )
                }
            }

            if (!prefs.offlineOnlyMode) {
                item {
                    SettingsRowCard(
                    icon = PassAnderIcons.Security,
                    title = stringResource(R.string.totp_title),
                    subtitle = stringResource(
                        if (prefs.totpEnabled) R.string.totp_enabled_badge else R.string.totp_disabled_badge
                    ),
                    onClick = onOpenTotpSettings,
                    testTag = "settings_totp_row"
                )
            }
        }

        item {
            SettingsRowCard(
                icon = PassAnderIcons.Language,
                title = stringResource(R.string.language_settings_title),
                subtitle = if (prefs.language == AppLanguage.PERSIAN) {
                    stringResource(R.string.lang_persian)
                } else {
                    stringResource(R.string.lang_english)
                },
                onClick = onOpenLanguageSettings,
                testTag = "settings_language_row"
            )
        }

        item {
            GlassMetallicCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(PassAnderIcons.Brightness6, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.theme_settings_title), style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(8.dp))
                    AppThemeMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            val label = when (mode) {
                                AppThemeMode.DARK -> stringResource(R.string.theme_dark)
                                AppThemeMode.LIGHT -> stringResource(R.string.theme_light)
                                AppThemeMode.SYSTEM -> stringResource(R.string.theme_system)
                            }
                            Text(label, style = MaterialTheme.typography.bodyMedium)
                            RadioButton(
                                selected = prefs.themeMode == mode,
                                onClick = { onThemeChange(mode) }
                            )
                        }
                    }
                }
            }

            item {
                SettingsRowCard(
                    icon = PassAnderIcons.SupportAgent,
                    title = stringResource(R.string.support_title),
                    subtitle = stringResource(R.string.brand_creator),
                    onClick = onOpenSupportTickets,
                    testTag = "settings_support_row"
                )
            }

            item {
                SettingsRowCard(
                    icon = Icons.Filled.Info,
                    title = stringResource(R.string.about_title),
                    subtitle = stringResource(R.string.about_license),
                    onClick = onOpenAbout,
                    testTag = "settings_about_row"
                )
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = onLockVault,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("settings_lock_button")
                    ) {
                        Icon(Icons.Filled.Lock, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_lock_now))
                    }
                    Button(
                        onClick = onSignOut,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("settings_signout_button")
                    ) {
                        Icon(PassAnderIcons.Logout, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_sign_out))
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationCategoryRow(
    title: String,
    eventType: String,
    checked: Boolean,
    onCheckedChange: (String, Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = { onCheckedChange(eventType, it) },
            modifier = Modifier.testTag("notification_category_$eventType")
        )
    }
}

@Composable
private fun SettingsRowCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String
) {
    GlassMetallicCard(onClick = onClick, modifier = Modifier.testTag(testTag)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Icon(PassAnderIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun AccountSettingsScreen(
    prefs: AppPreferencesState,
    biometricAvailability: BiometricAuthHelper.AvailabilityStatus,
    biometricAvailabilityMessage: String,
    isBusy: Boolean,
    statusMessage: String?,
    errorMessage: String?,
    onBack: () -> Unit,
    onToggleBiometrics: (Boolean) -> Unit,
    onAutoLockChange: (AutoLockTimeout) -> Unit,
    onChangeMasterPassword: (oldPwd: String, newPwd: String) -> Unit,
    onUpdateServerUrl: (String) -> Unit
) {
    var oldMaster by remember { mutableStateOf("") }
    var newMaster by remember { mutableStateOf("") }
    var confirmNew by remember { mutableStateOf("") }
    var serverUrl by remember(prefs.apiBaseUrl) { mutableStateOf(prefs.apiBaseUrl) }
    var localError by remember { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) {
        onDispose {
            oldMaster = ""
            newMaster = ""
            confirmNew = ""
        }
    }

    PassAnderAtmosphereBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            PassAnderTopBar(title = stringResource(R.string.account_settings_title), onBack = onBack)

            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                GlassMetallicCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(PassAnderIcons.Fingerprint, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(stringResource(R.string.biometric_toggle_title), style = MaterialTheme.typography.titleMedium)
                                Text(
                                    stringResource(R.string.biometric_disclaimer),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = prefs.biometricEnabled,
                            onCheckedChange = onToggleBiometrics,
                            enabled = !isBusy &&
                                biometricAvailability == BiometricAuthHelper.AvailabilityStatus.AVAILABLE,
                            modifier = Modifier.testTag("account_biometric_switch")
                        )
                    }
                    if (biometricAvailability != BiometricAuthHelper.AvailabilityStatus.AVAILABLE &&
                        biometricAvailabilityMessage.isNotBlank()
                    ) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = biometricAvailabilityMessage,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (!errorMessage.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = errorMessage,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (!statusMessage.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = statusMessage,
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (isBusy) {
                        Spacer(Modifier.height(8.dp))
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    }
                }

                GlassMetallicCard {
                    Text(stringResource(R.string.auto_lock_title), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    AutoLockTimeout.entries.forEach { timeout ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            val label = when (timeout) {
                                AutoLockTimeout.IMMEDIATE -> "Immediately on background"
                                AutoLockTimeout.SECONDS_30 -> "30 seconds"
                                AutoLockTimeout.MINUTES_1 -> "1 minute"
                                AutoLockTimeout.MINUTES_5 -> "5 minutes"
                                AutoLockTimeout.MINUTES_15 -> "15 minutes"
                            }
                            Text(label, style = MaterialTheme.typography.bodyMedium)
                            RadioButton(
                                selected = prefs.autoLockTimeout == timeout,
                                onClick = { onAutoLockChange(timeout) }
                            )
                        }
                    }
                }

                GlassMetallicCard {
                    Text(stringResource(R.string.change_master_title), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.change_master_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = oldMaster,
                        onValueChange = { oldMaster = it; localError = null },
                        label = { Text("Current Master Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = newMaster,
                        onValueChange = { newMaster = it; localError = null },
                        label = { Text("New Master Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = confirmNew,
                        onValueChange = { confirmNew = it; localError = null },
                        label = { Text(stringResource(R.string.label_confirm_master_password)) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    val err = localError ?: errorMessage
                    if (!err.isNullOrBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    if (!statusMessage.isNullOrBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(statusMessage, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.height(10.dp))
                    if (isBusy) {
                        CircularProgressIndicator()
                    } else {
                        EmeraldPrimaryButton(
                            text = stringResource(R.string.change_master_title),
                            icon = PassAnderIcons.Key,
                            onClick = {
                                if (newMaster.length < 8 || newMaster != confirmNew) {
                                    localError = "New passwords must match and be at least 8 characters"
                                } else {
                                    val oldBuf = oldMaster
                                    val newBuf = newMaster
                                    oldMaster = ""
                                    newMaster = ""
                                    confirmNew = ""
                                    onChangeMasterPassword(oldBuf, newBuf)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                GlassMetallicCard {
                    Text(stringResource(R.string.server_config_title), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = serverUrl,
                        onValueChange = { serverUrl = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { onUpdateServerUrl(serverUrl) }) {
                        Text(stringResource(R.string.action_save))
                    }
                }
            }
        }
    }
}

@Composable
fun TotpSettingsScreen(
    totpEnabled: Boolean,
    setupData: Pair<String, String>?,
    isBusy: Boolean,
    statusMessage: String?,
    errorMessage: String?,
    onBack: () -> Unit,
    onGenerateSecret: () -> Unit,
    onConfirmEnable: (String) -> Unit,
    onDisable: (String) -> Unit
) {
    var code by remember { mutableStateOf("") }

    PassAnderAtmosphereBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            PassAnderTopBar(title = stringResource(R.string.totp_title), onBack = onBack)

            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                StatusPill(
                    text = stringResource(if (totpEnabled) R.string.totp_enabled_badge else R.string.totp_disabled_badge),
                    color = if (totpEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
                )

                Text(stringResource(R.string.totp_desc), style = MaterialTheme.typography.bodyMedium)

                if (!totpEnabled) {
                    if (setupData == null) {
                        EmeraldPrimaryButton(
                            text = stringResource(R.string.action_enable_totp),
                            onClick = onGenerateSecret,
                            enabled = !isBusy,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        val (secret, otpauthUri) = setupData
                        val qrBitmap = remember(otpauthUri) { QrCodeRenderer.renderQrBitmap(otpauthUri, 440) }
                        GlassMetallicCard(accentColor = MaterialTheme.colorScheme.primary) {
                            Box(
                                modifier = Modifier
                                    .size(200.dp)
                                    .align(Alignment.CenterHorizontally)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color.White)
                                    .padding(10.dp)
                            ) {
                                Image(
                                    bitmap = qrBitmap.asImageBitmap(),
                                    contentDescription = "TOTP QR",
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = secret,
                                style = TextStyle(fontFamily = JetBrainsMonoFontFamily, color = MaterialTheme.colorScheme.primary)
                            )
                        }

                        OutlinedTextField(
                            value = code,
                            onValueChange = { code = it },
                            label = { Text(stringResource(R.string.label_totp_code)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        EmeraldPrimaryButton(
                            text = stringResource(R.string.action_confirm_totp),
                            onClick = { onConfirmEnable(code) },
                            enabled = code.length == 6 && !isBusy,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it },
                        label = { Text(stringResource(R.string.label_totp_code)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { onDisable(code) },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        enabled = code.length == 6 && !isBusy,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.action_disable_totp))
                    }
                }

                if (!statusMessage.isNullOrBlank()) {
                    Text(statusMessage, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                }
                if (!errorMessage.isNullOrBlank()) {
                    Text(errorMessage, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
fun LanguageSettingsScreen(
    currentLanguage: AppLanguage,
    onBack: () -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit
) {
    PassAnderAtmosphereBackground {
        Column(modifier = Modifier.fillMaxSize()) {
            PassAnderTopBar(title = stringResource(R.string.language_settings_title), onBack = onBack)
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlassMetallicCard(
                    accentColor = if (currentLanguage == AppLanguage.ENGLISH) MaterialTheme.colorScheme.primary else null,
                    onClick = { onSelectLanguage(AppLanguage.ENGLISH) },
                    modifier = Modifier.testTag("lang_english_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(stringResource(R.string.lang_english), style = MaterialTheme.typography.titleMedium)
                        RadioButton(
                            selected = currentLanguage == AppLanguage.ENGLISH,
                            onClick = { onSelectLanguage(AppLanguage.ENGLISH) }
                        )
                    }
                }

                GlassMetallicCard(
                    accentColor = if (currentLanguage == AppLanguage.PERSIAN) MaterialTheme.colorScheme.primary else null,
                    onClick = { onSelectLanguage(AppLanguage.PERSIAN) },
                    modifier = Modifier.testTag("lang_persian_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(stringResource(R.string.lang_persian), style = MaterialTheme.typography.titleMedium)
                        RadioButton(
                            selected = currentLanguage == AppLanguage.PERSIAN,
                            onClick = { onSelectLanguage(AppLanguage.PERSIAN) }
                        )
                    }
                }
            }
        }
    }
}
