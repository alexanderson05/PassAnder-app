package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.example.ui.components.PassAnderIcons
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.domain.model.SupportTicketInfo
import com.example.ui.components.EmeraldPrimaryButton
import com.example.ui.components.GlassMetallicCard
import com.example.ui.components.PassAnderAtmosphereBackground
import com.example.ui.components.PassAnderTopBar
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalPassAnderColors

@Composable
fun SupportTicketsScreen(
    accountEmail: String?,
    deviceId: String,
    tickets: List<SupportTicketInfo>,
    isBusy: Boolean,
    statusMessage: String?,
    errorMessage: String?,
    onBack: () -> Unit,
    onSubmitTicket: (subject: String, category: String, description: String) -> Unit
) {
    var subject by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("ACCOUNT_ACCESS") }
    var description by remember { mutableStateOf("") }

    PassAnderAtmosphereBackground {
        Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            PassAnderTopBar(title = stringResource(R.string.support_title), onBack = onBack)

            LazyColumn(
                modifier = Modifier.widthIn(max = 600.dp),
                contentPadding = PaddingValues(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    GlassMetallicCard(accentColor = LocalPassAnderColors.current.warningAmber) {
                        Row(verticalAlignment = Alignment.Top) {
                            Icon(
                                PassAnderIcons.SupportAgent,
                                contentDescription = null,
                                tint = LocalPassAnderColors.current.warningAmber
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(stringResource(R.string.support_notice), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                item {
                    GlassMetallicCard {
                        Text(
                            "Auto-populated Account Info",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(6.dp))
                        Text("Email: ${accountEmail ?: "N/A"}", style = MaterialTheme.typography.bodySmall)
                        Text("Device ID: ${deviceId.ifBlank { "Pending" }}", style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(12.dp))

                        OutlinedTextField(
                            value = subject,
                            onValueChange = { subject = it },
                            label = { Text(stringResource(R.string.label_support_subject)) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("support_subject_input")
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = category,
                            onValueChange = { category = it },
                            label = { Text(stringResource(R.string.label_support_category)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = description,
                            onValueChange = { description = it },
                            label = { Text(stringResource(R.string.label_support_description)) },
                            minLines = 3,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("support_description_input")
                        )

                        if (!statusMessage.isNullOrBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(statusMessage, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                        }
                        if (!errorMessage.isNullOrBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(errorMessage, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                        Spacer(Modifier.height(12.dp))

                        if (isBusy) {
                            CircularProgressIndicator()
                        } else {
                            EmeraldPrimaryButton(
                                text = stringResource(R.string.action_submit_ticket),
                                onClick = {
                                    onSubmitTicket(subject, category, description)
                                    subject = ""
                                    description = ""
                                },
                                enabled = subject.length >= 3 && description.length >= 10,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "support_submit_button"
                            )
                        }
                    }
                }

                items(tickets, key = { it.id }) { ticket ->
                    GlassMetallicCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(ticket.subject, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            StatusPill(text = ticket.status, color = MaterialTheme.colorScheme.primary)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(ticket.description, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
fun AboutPassAnderScreen(onBack: () -> Unit) {
    PassAnderAtmosphereBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            PassAnderTopBar(title = stringResource(R.string.about_title), onBack = onBack)

            Column(
                modifier = Modifier
                    .widthIn(max = 580.dp)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Image(
                    painter = painterResource(R.drawable.img_launcher_emblem_1797039731690),
                    contentDescription = stringResource(R.string.app_name),
                    modifier = Modifier
                        .size(88.dp)
                        .clip(RoundedCornerShape(24.dp)),
                    contentScale = ContentScale.Crop
                )

                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.displaySmall)
                Text(
                    stringResource(R.string.brand_tagline),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    "v${BuildConfig.VERSION_NAME} • ${stringResource(R.string.about_creator)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                GlassMetallicCard(accentColor = MaterialTheme.colorScheme.primary, modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(PassAnderIcons.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.about_license), style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.about_crypto_stack),
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                GlassMetallicCard(accentColor = MaterialTheme.colorScheme.secondary, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.about_audit_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
