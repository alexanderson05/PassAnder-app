package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.example.ui.components.PassAnderIcons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.AppLanguage
import com.example.ui.components.EmeraldPrimaryButton
import com.example.ui.components.GlassMetallicCard
import com.example.ui.components.PassAnderAtmosphereBackground
import com.example.ui.components.StatusPill

@Composable
fun WelcomeOnboardingScreen(
    currentLanguage: AppLanguage,
    apiBaseUrl: String,
    onToggleLanguage: () -> Unit,
    onSaveServerUrl: (String) -> Unit,
    onCreateCloudAccount: () -> Unit,
    onSignIn: () -> Unit,
    onStartOfflineVault: () -> Unit
) {
    var showServerDialog by remember { mutableStateOf(false) }

    PassAnderAtmosphereBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(modifier = Modifier.widthIn(max = 600.dp)) {
                // Top Brand Row + Language Switch + Server Endpoint
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(R.drawable.img_launcher_emblem_1797039731690),
                            contentDescription = stringResource(R.string.app_name),
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp)),
                            contentScale = ContentScale.Crop
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = stringResource(R.string.brand_creator),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = onToggleLanguage,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("welcome_language_toggle")
                        ) {
                            Icon(PassAnderIcons.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (currentLanguage == AppLanguage.ENGLISH) "فارسی" else "EN")
                        }
                        TextButton(
                            onClick = { showServerDialog = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("welcome_server_button")
                        ) {
                            Icon(PassAnderIcons.SettingsEthernet, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                // Cinematic 3D Vault Hero Card
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(24.dp))
                ) {
                    Image(
                        painter = painterResource(R.drawable.img_onboarding_vault_1797039732547),
                        contentDescription = stringResource(R.string.welcome_title),
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color(0xE607090D))
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(18.dp)
                    ) {
                        StatusPill(
                            text = stringResource(R.string.brand_zero_knowledge_badge),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.welcome_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                Text(
                    text = stringResource(R.string.welcome_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(Modifier.height(18.dp))

                SecurityPillarCard(
                    icon = PassAnderIcons.LockPerson,
                    title = stringResource(R.string.welcome_pillar_1_title),
                    description = stringResource(R.string.welcome_pillar_1_desc),
                    accent = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(10.dp))
                SecurityPillarCard(
                    icon = PassAnderIcons.EnhancedEncryption,
                    title = stringResource(R.string.welcome_pillar_2_title),
                    description = stringResource(R.string.welcome_pillar_2_desc),
                    accent = MaterialTheme.colorScheme.secondary
                )
                Spacer(Modifier.height(10.dp))
                SecurityPillarCard(
                    icon = PassAnderIcons.KeyOff,
                    title = stringResource(R.string.welcome_pillar_3_title),
                    description = stringResource(R.string.welcome_pillar_3_desc),
                    accent = MaterialTheme.colorScheme.tertiary
                )

                Spacer(Modifier.height(22.dp))

                EmeraldPrimaryButton(
                    text = stringResource(R.string.action_create_account),
                    icon = PassAnderIcons.CloudQueue,
                    onClick = onCreateCloudAccount,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "welcome_register_button"
                )

                Spacer(Modifier.height(10.dp))

                OutlinedButton(
                    onClick = onSignIn,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("welcome_login_button")
                ) {
                    Text(stringResource(R.string.action_sign_in))
                }

                Spacer(Modifier.height(8.dp))

                TextButton(
                    onClick = onStartOfflineVault,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("welcome_offline_button")
                ) {
                    Icon(PassAnderIcons.PhonelinkLock, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.action_offline_vault))
                }
            }
        }
    }

    if (showServerDialog) {
        var urlDraft by remember(apiBaseUrl) { mutableStateOf(apiBaseUrl) }
        AlertDialog(
            onDismissRequest = { showServerDialog = false },
            title = { Text(stringResource(R.string.server_config_title)) },
            text = {
                Column {
                    Text(
                        stringResource(R.string.server_config_desc),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = urlDraft,
                        onValueChange = { urlDraft = it },
                        placeholder = { Text(stringResource(R.string.server_config_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onSaveServerUrl(urlDraft)
                    showServerDialog = false
                }) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showServerDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun SecurityPillarCard(
    icon: ImageVector,
    title: String,
    description: String,
    accent: Color
) {
    GlassMetallicCard(accentColor = accent) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(2.dp))
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
