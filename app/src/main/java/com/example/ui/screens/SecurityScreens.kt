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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import com.example.ui.components.PassAnderIcons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.R
import com.example.domain.model.SecurityAuditReport
import com.example.domain.model.SecurityEventInfo
import com.example.ui.components.GlassMetallicCard
import com.example.ui.components.PassAnderAtmosphereBackground
import com.example.ui.components.PassAnderTopBar
import com.example.ui.theme.LocalPassAnderColors
import java.text.DateFormat
import java.util.Date

@Composable
fun SecurityOverviewScreen(
    report: SecurityAuditReport,
    events: List<SecurityEventInfo>,
    onBack: (() -> Unit)?,
    onOpenEntry: (String) -> Unit,
    onTriggerEmergencyLock: (revokeOtherDevices: Boolean) -> Unit,
    onMarkSecurityEventRead: (String) -> Unit,
    onRefreshSecurityEvents: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showEmergencyDialog by remember { mutableStateOf(false) }
    var revokeOthers by remember { mutableStateOf(true) }
    val ext = LocalPassAnderColors.current

    PassAnderAtmosphereBackground(modifier = modifier) {
        Column(modifier = Modifier.fillMaxSize()) {
            PassAnderTopBar(title = stringResource(R.string.security_overview_title), onBack = onBack)

            LazyColumn(
                modifier = Modifier.testTag("security_overview_list"),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 92.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    GlassMetallicCard(accentColor = MaterialTheme.colorScheme.primary) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    stringResource(R.string.security_score_label),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text("${report.score}%", style = MaterialTheme.typography.displaySmall)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    stringResource(R.string.security_audit_local_note),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Image(
                                painter = painterResource(R.drawable.img_security_shield_1797039732242),
                                contentDescription = null,
                                modifier = Modifier
                                    .size(76.dp)
                                    .clip(RoundedCornerShape(16.dp)),
                                contentScale = ContentScale.Crop
                            )
                        }
                    }
                }

                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        AuditStatTile(
                            title = stringResource(R.string.security_weak),
                            count = report.weakEntries.size,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f)
                        )
                        AuditStatTile(
                            title = stringResource(R.string.security_duplicates),
                            count = report.duplicateGroups.sumOf { it.size },
                            color = ext.warningAmber,
                            modifier = Modifier.weight(1f)
                        )
                        AuditStatTile(
                            title = stringResource(R.string.security_outdated),
                            count = report.outdatedEntries.size,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (report.weakEntries.isNotEmpty()) {
                    item {
                        Text(stringResource(R.string.security_weak), style = MaterialTheme.typography.titleMedium)
                    }
                    items(report.weakEntries) { finding ->
                        GlassMetallicCard(
                            accentColor = MaterialTheme.colorScheme.error,
                            onClick = { onOpenEntry(finding.entryId) }
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                                Spacer(Modifier.width(10.dp))
                                Text(finding.entryTitle, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }

                if (report.duplicateGroups.isNotEmpty()) {
                    item {
                        Text(stringResource(R.string.security_duplicates), style = MaterialTheme.typography.titleMedium)
                    }
                    items(report.duplicateGroups) { group ->
                        GlassMetallicCard(accentColor = ext.warningAmber) {
                            group.forEach { finding ->
                                TextButton(onClick = { onOpenEntry(finding.entryId) }) {
                                    Icon(PassAnderIcons.Key, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(finding.entryTitle)
                                }
                            }
                        }
                    }
                }

                if (report.outdatedEntries.isNotEmpty()) {
                    item {
                        Text(stringResource(R.string.security_outdated), style = MaterialTheme.typography.titleMedium)
                    }
                    items(report.outdatedEntries) { finding ->
                        GlassMetallicCard(onClick = { onOpenEntry(finding.entryId) }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(PassAnderIcons.History, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                Spacer(Modifier.width(10.dp))
                                Text(finding.entryTitle, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }

                // Emergency Lock Card
                item {
                    GlassMetallicCard(accentColor = MaterialTheme.colorScheme.error) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(PassAnderIcons.Emergency, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                stringResource(R.string.emergency_lock_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(stringResource(R.string.emergency_lock_desc), style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            stringResource(R.string.emergency_lock_offline_note),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = { showEmergencyDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("security_emergency_lock_button")
                        ) {
                            Text(stringResource(R.string.action_trigger_emergency_lock))
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.security_event_history), style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = onRefreshSecurityEvents) {
                            Text(stringResource(R.string.action_retry))
                        }
                    }
                }
                if (events.isEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.security_notifications_explanation),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    items(events.take(15), key = { it.id }) { event ->
                        GlassMetallicCard(
                            padding = PaddingValues(12.dp),
                            accentColor = if (event.highPriority) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        ) {
                            val fmt = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(event.eventType, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                Text(fmt.format(Date(event.createdAt)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(event.description, style = MaterialTheme.typography.bodySmall)
                            if (event.deviceName.isNotBlank()) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    stringResource(R.string.security_event_device, event.deviceName),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (!event.isRead) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        stringResource(R.string.security_event_unread),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    TextButton(
                                        onClick = { onMarkSecurityEventRead(event.id) },
                                        modifier = Modifier.testTag("security_event_read_${event.id}")
                                    ) {
                                        Text(stringResource(R.string.action_mark_read))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEmergencyDialog) {
        AlertDialog(
            onDismissRequest = { showEmergencyDialog = false },
            title = { Text(stringResource(R.string.emergency_lock_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.emergency_lock_desc), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = revokeOthers, onCheckedChange = { revokeOthers = it })
                        Text("Revoke all other devices on backend", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showEmergencyDialog = false
                    onTriggerEmergencyLock(revokeOthers)
                }) {
                    Text(
                        stringResource(R.string.action_trigger_emergency_lock),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showEmergencyDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun AuditStatTile(
    title: String,
    count: Int,
    color: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    GlassMetallicCard(modifier = modifier, accentColor = color, padding = PaddingValues(12.dp)) {
        Text("$count", style = MaterialTheme.typography.headlineMedium, color = color)
        Spacer(Modifier.height(2.dp))
        Text(title, style = MaterialTheme.typography.labelSmall, maxLines = 2)
    }
}
