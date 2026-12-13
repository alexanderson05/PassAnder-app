package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.DisposableEffect
import com.example.ui.components.PassAnderIcons
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.audit.LocalSecurityAuditor
import com.example.ui.components.EmeraldPrimaryButton
import com.example.ui.components.GlassMetallicCard
import com.example.ui.components.PassAnderAtmosphereBackground
import com.example.ui.components.PassAnderTopBar
import com.example.ui.theme.LocalPassAnderColors

@Composable
fun MasterPasswordSetupScreen(
    isBusy: Boolean,
    errorMessage: String?,
    onBack: (() -> Unit)?,
    onInitializeVault: (masterPassword: String) -> Unit
) {
    var masterPassword by remember { mutableStateOf("") }
    var confirmMaster by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }

    val strength = remember(masterPassword) {
        LocalSecurityAuditor.evaluateMasterPasswordStrength(masterPassword.toCharArray())
    }
    val mismatchText = stringResource(R.string.error_passwords_mismatch)
    DisposableEffect(Unit) {
        onDispose {
            masterPassword = ""
            confirmMaster = ""
        }
    }

    PassAnderAtmosphereBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            PassAnderTopBar(title = stringResource(R.string.master_setup_title), onBack = onBack)

            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                GlassMetallicCard(accentColor = LocalPassAnderColors.current.warningAmber) {
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            PassAnderIcons.WarningAmber,
                            contentDescription = null,
                            tint = LocalPassAnderColors.current.warningAmber
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.master_setup_subtitle),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))

                OutlinedTextField(
                    value = masterPassword,
                    onValueChange = { masterPassword = it; localError = null },
                    label = { Text(stringResource(R.string.label_master_password)) },
                    leadingIcon = { Icon(PassAnderIcons.Key, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                if (showPassword) PassAnderIcons.VisibilityOff else PassAnderIcons.Visibility,
                                contentDescription = stringResource(R.string.action_toggle_visibility)
                            )
                        }
                    },
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("master_setup_input")
                )

                Spacer(Modifier.height(8.dp))

                val (progress, strengthColor, strengthText) = when (strength) {
                    LocalSecurityAuditor.PasswordStrength.WEAK -> Triple(
                        0.33f,
                        MaterialTheme.colorScheme.error,
                        stringResource(R.string.master_strength_weak)
                    )
                    LocalSecurityAuditor.PasswordStrength.FAIR -> Triple(
                        0.66f,
                        LocalPassAnderColors.current.warningAmber,
                        stringResource(R.string.master_strength_fair)
                    )
                    LocalSecurityAuditor.PasswordStrength.STRONG -> Triple(
                        1f,
                        MaterialTheme.colorScheme.primary,
                        stringResource(R.string.master_strength_strong)
                    )
                }

                LinearProgressIndicator(
                    progress = { progress },
                    color = strengthColor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                )
                Spacer(Modifier.height(4.dp))
                Text(strengthText, style = MaterialTheme.typography.labelSmall, color = strengthColor)

                Spacer(Modifier.height(14.dp))

                OutlinedTextField(
                    value = confirmMaster,
                    onValueChange = { confirmMaster = it; localError = null },
                    label = { Text(stringResource(R.string.label_confirm_master_password)) },
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("master_setup_confirm_input")
                )

                val displayError = localError ?: errorMessage
                if (!displayError.isNullOrBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(displayError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                Spacer(Modifier.height(22.dp))

                if (isBusy) {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                } else {
                    EmeraldPrimaryButton(
                        text = stringResource(R.string.action_initialize_vault),
                        onClick = {
                            if (masterPassword.length < 8 || masterPassword != confirmMaster) {
                                localError = mismatchText
                            } else {
                                onInitializeVault(masterPassword)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "master_setup_submit_button"
                    )
                }
            }
        }
    }
}

@Composable
fun VaultUnlockScreen(
    emailLabel: String?,
    biometricAvailable: Boolean,
    biometricUnavailableMessage: String?,
    isOfflineOnly: Boolean,
    remoteLockedReason: String?,
    isBusy: Boolean,
    errorMessage: String?,
    onUnlockWithMaster: (String) -> Unit,
    onUnlockWithBiometrics: () -> Unit,
    onOpenQrPairing: () -> Unit,
    onSignOut: () -> Unit
) {
    var masterPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        onDispose { masterPassword = "" }
    }

    PassAnderAtmosphereBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Column(
                modifier = Modifier.widthIn(max = 520.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Image(
                    painter = painterResource(R.drawable.img_launcher_emblem_1797039731690),
                    contentDescription = stringResource(R.string.app_name),
                    modifier = Modifier
                        .size(76.dp)
                        .clip(RoundedCornerShape(22.dp)),
                    contentScale = ContentScale.Crop
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.unlock_title),
                    style = MaterialTheme.typography.headlineMedium
                )
                if (!emailLabel.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = emailLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.unlock_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (!remoteLockedReason.isNullOrBlank()) {
                    Spacer(Modifier.height(12.dp))
                    GlassMetallicCard(accentColor = MaterialTheme.colorScheme.error) {
                        Text(
                            text = remoteLockedReason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                Spacer(Modifier.height(20.dp))

                OutlinedTextField(
                    value = masterPassword,
                    onValueChange = { masterPassword = it },
                    label = { Text(stringResource(R.string.label_master_password)) },
                    leadingIcon = { Icon(PassAnderIcons.Key, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                if (showPassword) PassAnderIcons.VisibilityOff else PassAnderIcons.Visibility,
                                contentDescription = stringResource(R.string.action_toggle_visibility)
                            )
                        }
                    },
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vault_unlock_input")
                )

                if (!errorMessage.isNullOrBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(errorMessage, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                Spacer(Modifier.height(18.dp))

                if (isBusy) {
                    CircularProgressIndicator()
                } else {
                    EmeraldPrimaryButton(
                        text = stringResource(R.string.action_unlock_vault),
                        icon = PassAnderIcons.LockOpen,
                        onClick = {
                            val submitted = masterPassword
                            masterPassword = ""
                            onUnlockWithMaster(submitted)
                        },
                        enabled = masterPassword.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "vault_unlock_button"
                    )

                    if (biometricAvailable) {
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = onUnlockWithBiometrics,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("vault_biometric_button")
                        ) {
                            Icon(PassAnderIcons.Fingerprint, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.action_unlock_biometric))
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.biometric_disclaimer),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (!biometricUnavailableMessage.isNullOrBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = biometricUnavailableMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (!isOfflineOnly) {
                        Spacer(Modifier.height(10.dp))
                        TextButton(
                            onClick = onOpenQrPairing,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("vault_qr_pair_button")
                        ) {
                            Icon(PassAnderIcons.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.action_qr_pair_receive))
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    TextButton(onClick = onSignOut) {
                        Text(stringResource(R.string.action_back))
                    }
                }
            }
        }
    }
}
