package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import com.example.ui.components.PassAnderIcons
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.repository.SyncState
import com.example.domain.model.EntryType
import com.example.domain.model.VaultEntry
import com.example.ui.components.EntryIconBadge
import com.example.ui.components.GlassMetallicCard
import com.example.ui.components.PassAnderAtmosphereBackground
import com.example.ui.components.StatusPill
import com.example.ui.components.entryTypeIcon
import com.example.ui.components.entryTypeLabel
import com.example.ui.theme.LocalPassAnderColors
import com.example.ui.viewmodel.PassAnderUiState

@Composable
fun DashboardScreen(
    state: PassAnderUiState,
    onSearchSubmit: (String) -> Unit,
    onOpenEntry: (String) -> Unit,
    onCreateEntry: () -> Unit,
    onOpenCategory: (EntryType) -> Unit,
    onOpenAllCategories: () -> Unit,
    onOpenFolders: () -> Unit,
    onOpenSecurityOverview: () -> Unit,
    onCopySecret: (VaultEntry) -> Unit,
    onLockNow: () -> Unit,
    onEmergencyLock: () -> Unit,
    onSyncNow: () -> Unit,
    onDismissNewDeviceAlert: () -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    val ext = LocalPassAnderColors.current
    val recentEntries = remember(state.entries) { state.entries.take(6) }
    val favoriteEntries = remember(state.entries) { state.entries.filter { it.isFavorite }.take(4) }

    PassAnderAtmosphereBackground(modifier = modifier) {
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // 1. Brand Identity, Account Profile & Sync / Lock Actions
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Image(
                                painter = painterResource(R.drawable.img_launcher_emblem_1797039731690),
                                contentDescription = stringResource(R.string.app_name),
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp)),
                                contentScale = ContentScale.Crop
                            )
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                Text(
                                    text = state.preferences.activeEmail ?: stringResource(R.string.brand_creator),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (!state.preferences.offlineOnlyMode) {
                                IconButton(
                                    onClick = onSyncNow,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("dashboard_sync_button")
                                ) {
                                    Icon(
                                        PassAnderIcons.Sync,
                                        contentDescription = stringResource(R.string.action_sync_now),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            IconButton(
                                onClick = onLockNow,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("dashboard_lock_button")
                            ) {
                                Icon(
                                    Icons.Filled.Lock,
                                    contentDescription = stringResource(R.string.action_lock_now),
                                    tint = MaterialTheme.colorScheme.onBackground
                                )
                            }
                        }
                    }
                }

                // New-device login alert banner (if triggered)
                if (!state.preferences.newDeviceLoginAlert.isNullOrBlank()) {
                    item {
                        GlassMetallicCard(accentColor = ext.warningAmber) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(PassAnderIcons.NotificationsActive, contentDescription = null, tint = ext.warningAmber)
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = state.preferences.newDeviceLoginAlert,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                IconButton(onClick = onDismissNewDeviceAlert) {
                                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_cancel))
                                }
                            }
                        }
                    }
                }

                // Clipboard scrub countdown pill
                if (state.clipboardSecondsRemaining > 0) {
                    item {
                        StatusPill(
                            text = stringResource(
                                R.string.clipboard_cleared_countdown,
                                state.clipboardSecondsRemaining
                            ),
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }

                // 2. Security Status & Sync Pill
                item {
                    val hasIssues = state.auditReport.weakEntries.isNotEmpty() ||
                        state.auditReport.duplicateGroups.isNotEmpty() ||
                        state.auditReport.outdatedEntries.isNotEmpty()

                    GlassMetallicCard(
                        accentColor = if (hasIssues) ext.warningAmber else MaterialTheme.colorScheme.primary,
                        onClick = onOpenSecurityOverview,
                        modifier = Modifier.testTag("dashboard_security_card")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                val syncLabel = when (val s = state.syncState) {
                                    is SyncState.Synced -> stringResource(R.string.sync_status_synced)
                                    is SyncState.Syncing -> stringResource(R.string.sync_status_syncing)
                                    is SyncState.Conflict -> stringResource(R.string.sync_status_conflict)
                                    is SyncState.Offline -> if (s.pendingCount > 0) {
                                        stringResource(R.string.sync_status_pending, s.pendingCount)
                                    } else {
                                        stringResource(R.string.sync_status_offline)
                                    }
                                    else -> if (state.preferences.offlineOnlyMode) {
                                        stringResource(R.string.sync_status_offline)
                                    } else {
                                        stringResource(R.string.sync_status_synced)
                                    }
                                }
                                StatusPill(
                                    text = syncLabel,
                                    color = if (hasIssues) ext.warningAmber else MaterialTheme.colorScheme.primary
                                )
                                if (state.syncState is SyncState.Error) {
                                    Spacer(Modifier.height(8.dp))
                                    androidx.compose.material3.OutlinedButton(onClick = onSyncNow) {
                                        Text(stringResource(R.string.action_retry))
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = if (hasIssues) {
                                        stringResource(R.string.dashboard_status_attention)
                                    } else {
                                        stringResource(R.string.dashboard_status_protected)
                                    },
                                    style = MaterialTheme.typography.titleLarge
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "${stringResource(R.string.security_score_label)}: ${state.auditReport.score}% • ${state.entries.size} ${stringResource(R.string.nav_entries)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Image(
                                painter = painterResource(R.drawable.img_security_shield_1797039732242),
                                contentDescription = stringResource(R.string.dashboard_security_status),
                                modifier = Modifier
                                    .size(80.dp)
                                    .clip(RoundedCornerShape(18.dp)),
                                contentScale = ContentScale.Crop
                            )
                        }
                    }
                }

                // 3. VERY LARGE, WIDE, PROMINENT CENTERED SEARCH BAR (Main Visual Composition Anchor)
                item {
                    val searchShape = RoundedCornerShape(24.dp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(searchShape)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f)
                                    )
                                )
                            )
                            .border(
                                width = 1.5.dp,
                                brush = Brush.horizontalGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
                                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.75f)
                                    )
                                ),
                                shape = searchShape
                            )
                            .padding(horizontal = 18.dp, vertical = 18.dp)
                            .testTag("dashboard_hero_search_bar")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = stringResource(R.string.search_results_title),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(Modifier.width(14.dp))
                            Box(modifier = Modifier.weight(1f)) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.dashboard_search_placeholder),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.titleMedium.copy(
                                        color = MaterialTheme.colorScheme.onBackground
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("dashboard_search_input")
                                )
                            }
                            if (searchQuery.isNotBlank()) {
                                TextButton(
                                    onClick = { onSearchSubmit(searchQuery) },
                                    modifier = Modifier.testTag("dashboard_search_go")
                                ) {
                                    Text(stringResource(R.string.action_continue))
                                }
                            }
                        }
                    }
                }

                // Quick actions strip (Add Entry, Folders, Emergency Lock)
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        GlassMetallicCard(
                            modifier = Modifier
                                .weight(1f)
                                .testTag("dashboard_quick_add"),
                            accentColor = MaterialTheme.colorScheme.primary,
                            onClick = onCreateEntry,
                            padding = PaddingValues(14.dp)
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                stringResource(R.string.action_add_entry),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        GlassMetallicCard(
                            modifier = Modifier
                                .weight(1f)
                                .testTag("dashboard_quick_folders"),
                            accentColor = MaterialTheme.colorScheme.secondary,
                            onClick = onOpenFolders,
                            padding = PaddingValues(14.dp)
                        ) {
                            Icon(PassAnderIcons.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                stringResource(R.string.folders_title),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        GlassMetallicCard(
                            modifier = Modifier
                                .weight(1f)
                                .testTag("dashboard_quick_emergency"),
                            accentColor = MaterialTheme.colorScheme.error,
                            onClick = onEmergencyLock,
                            padding = PaddingValues(14.dp)
                        ) {
                            Icon(PassAnderIcons.Emergency, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                stringResource(R.string.action_emergency_lock),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // 4. Password Categories
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.dashboard_categories),
                            style = MaterialTheme.typography.titleLarge
                        )
                        TextButton(onClick = onOpenAllCategories) {
                            Text(stringResource(R.string.all_entries))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(EntryType.entries) { type ->
                            val count = state.entries.count { it.entryType == type }
                            GlassMetallicCard(
                                onClick = { onOpenCategory(type) },
                                padding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                                modifier = Modifier.width(136.dp)
                            ) {
                                Icon(
                                    imageVector = entryTypeIcon(type),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = entryTypeLabel(type),
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "$count",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Live filtered search preview if user types directly on dashboard
                val displayedRecent = if (searchQuery.isNotBlank()) {
                    val q = searchQuery.trim().lowercase()
                    state.entries.filter {
                        it.title.lowercase().contains(q) ||
                            it.username.lowercase().contains(q) ||
                            it.host.lowercase().contains(q) ||
                            it.folder.lowercase().contains(q) ||
                            it.tags.any { tag -> tag.lowercase().contains(q) }
                    }
                } else {
                    recentEntries
                }

                if (favoriteEntries.isNotEmpty() && searchQuery.isBlank()) {
                    item {
                        Text(
                            text = stringResource(R.string.dashboard_favorites),
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                    items(favoriteEntries, key = { "fav_${it.id}" }) { entry ->
                        DashboardEntryRow(
                            entry = entry,
                            onClick = { onOpenEntry(entry.id) },
                            onCopy = { onCopySecret(entry) }
                        )
                    }
                }

                // 5. Recently Saved Passwords (or live search matches)
                item {
                    Text(
                        text = if (searchQuery.isNotBlank()) {
                            stringResource(R.string.search_results_title)
                        } else {
                            stringResource(R.string.dashboard_recent)
                        },
                        style = MaterialTheme.typography.titleLarge
                    )
                }

                if (displayedRecent.isEmpty()) {
                    item {
                        GlassMetallicCard {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    PassAnderIcons.Shield,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(36.dp)
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = stringResource(R.string.empty_vault_title),
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = stringResource(R.string.empty_vault_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(displayedRecent, key = { it.id }) { entry ->
                        DashboardEntryRow(
                            entry = entry,
                            onClick = { onOpenEntry(entry.id) },
                            onCopy = { onCopySecret(entry) }
                        )
                    }
                }
            }

            // 6. Quick Access FAB to Add a New Entry
            FloatingActionButton(
                onClick = onCreateEntry,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = CircleShape,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(20.dp)
                    .testTag("dashboard_add_fab")
            ) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.action_add_entry))
            }
        }
    }
}

@Composable
fun DashboardEntryRow(
    entry: VaultEntry,
    onClick: () -> Unit,
    onCopy: () -> Unit
) {
    GlassMetallicCard(
        onClick = onClick,
        padding = PaddingValues(14.dp),
        modifier = Modifier.testTag("entry_card_${entry.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EntryIconBadge(type = entry.entryType)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (entry.isFavorite) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            Icons.Filled.Star,
                            contentDescription = null,
                            tint = LocalPassAnderColors.current.warningAmber,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Text(
                    text = entry.username.ifBlank { entry.host.ifBlank { entry.folder } },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (entry.hasSecret) {
                IconButton(
                    onClick = onCopy,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("copy_secret_${entry.id}")
                ) {
                    Icon(
                        PassAnderIcons.ContentCopy,
                        contentDescription = stringResource(R.string.action_copy_secret),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}
