package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.DisposableEffect
import com.example.ui.components.PassAnderIcons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.EntryType
import com.example.domain.model.SyncStatus
import com.example.domain.model.VaultEntry
import com.example.ui.components.EmeraldPrimaryButton
import com.example.ui.components.EntryIconBadge
import com.example.ui.components.GlassMetallicCard
import com.example.ui.components.PassAnderAtmosphereBackground
import com.example.ui.components.PassAnderTopBar
import com.example.ui.components.StatusPill
import com.example.ui.components.entryTypeLabel
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalPassAnderColors
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EntryDetailScreen(
    entry: VaultEntry?,
    clipboardSecondsRemaining: Int,
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    onDelete: (String) -> Unit,
    onToggleFavorite: (VaultEntry) -> Unit,
    onCopy: (label: String, value: String) -> Unit,
    onResolveConflict: (entryId: String, keepLocal: Boolean) -> Unit
) {
    var revealSecret by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        onDispose { revealSecret = false }
    }

    PassAnderAtmosphereBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            PassAnderTopBar(
                title = stringResource(R.string.entry_details_title),
                onBack = onBack,
                actions = {
                    if (entry != null) {
                        IconButton(onClick = { onToggleFavorite(entry) }) {
                            Icon(
                                if (entry.isFavorite) Icons.Filled.Star else PassAnderIcons.StarBorder,
                                contentDescription = stringResource(R.string.label_favorite),
                                tint = LocalPassAnderColors.current.warningAmber
                            )
                        }
                        IconButton(onClick = { onEdit(entry.id) }, modifier = Modifier.testTag("entry_detail_edit")) {
                            Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.action_edit))
                        }
                        IconButton(
                            onClick = { showDeleteConfirm = true },
                            modifier = Modifier.testTag("entry_detail_delete")
                        ) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = stringResource(R.string.action_delete),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            )

            if (entry == null) {
                Text(
                    stringResource(R.string.error_generic),
                    modifier = Modifier.padding(20.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                return@Column
            }

            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (entry.syncStatus == SyncStatus.CONFLICT) {
                    GlassMetallicCard(accentColor = LocalPassAnderColors.current.warningAmber) {
                        Text(
                            stringResource(R.string.conflict_banner_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = LocalPassAnderColors.current.warningAmber
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(stringResource(R.string.conflict_banner_desc), style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onResolveConflict(entry.id, true) }) {
                                Text(stringResource(R.string.action_keep_local))
                            }
                            OutlinedButton(onClick = { onResolveConflict(entry.id, false) }) {
                                Text(stringResource(R.string.action_keep_remote))
                            }
                        }
                    }
                }

                if (clipboardSecondsRemaining > 0) {
                    StatusPill(
                        text = stringResource(R.string.clipboard_cleared_countdown, clipboardSecondsRemaining),
                        color = MaterialTheme.colorScheme.secondary
                    )
                }

                GlassMetallicCard(accentColor = MaterialTheme.colorScheme.primary) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        EntryIconBadge(type = entry.entryType)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(entry.title, style = MaterialTheme.typography.headlineSmall)
                            Text(
                                "${entryTypeLabel(entry.entryType)} • ${entry.folder}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                if (entry.username.isNotBlank()) {
                    DetailCopyCard(
                        label = stringResource(R.string.label_username),
                        value = entry.username,
                        onCopy = { onCopy(entry.title, entry.username) }
                    )
                }

                if (entry.secret.isNotBlank()) {
                    GlassMetallicCard {
                        Text(
                            stringResource(R.string.label_secret),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (revealSecret) entry.secret else "•".repeat(entry.secret.length.coerceIn(8, 16)),
                                style = TextStyle(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = MaterialTheme.typography.titleMedium.fontSize,
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            Row {
                                IconButton(
                                    onClick = { revealSecret = !revealSecret },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("entry_toggle_secret")
                                ) {
                                    Icon(
                                        if (revealSecret) PassAnderIcons.VisibilityOff else PassAnderIcons.Visibility,
                                        contentDescription = stringResource(R.string.action_toggle_visibility)
                                    )
                                }
                                IconButton(
                                    onClick = { onCopy(entry.title, entry.secret) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("entry_copy_secret")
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

                if (entry.host.isNotBlank()) {
                    DetailCopyCard(
                        label = stringResource(R.string.label_host),
                        value = entry.host,
                        onCopy = { onCopy(entry.title, entry.host) }
                    )
                }

                if (entry.notes.isNotBlank()) {
                    GlassMetallicCard {
                        Text(
                            stringResource(R.string.label_notes),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(entry.notes, style = MaterialTheme.typography.bodyMedium)
                    }
                }

                if (entry.tags.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        entry.tags.forEach { tag ->
                            AssistChip(onClick = {}, label = { Text("#$tag") })
                        }
                    }
                }

                GlassMetallicCard {
                    val fmt = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                    Text(
                        "${stringResource(R.string.label_created_at)}: ${fmt.format(Date(entry.createdAt))}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${stringResource(R.string.label_updated_at)}: ${fmt.format(Date(entry.updatedAt))}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    if (showDeleteConfirm && entry != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.action_delete)) },
            text = { Text(entry.title) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    onDelete(entry.id)
                }) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun DetailCopyCard(label: String, value: String, onCopy: () -> Unit) {
    GlassMetallicCard {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(value, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            IconButton(onClick = onCopy, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(PassAnderIcons.ContentCopy, contentDescription = label, tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EntryEditorScreen(
    entryId: String?,
    loadEntry: suspend (String) -> Result<VaultEntry>,
    isSaving: Boolean,
    errorMessage: String?,
    onBack: () -> Unit,
    onSave: (
        existingId: String?,
        entryType: EntryType,
        title: String,
        username: String,
        secret: String,
        host: String,
        notes: String,
        folder: String,
        category: String,
        tags: List<String>,
        isFavorite: Boolean
    ) -> Unit
) {
    var loadedEntry by remember(entryId) { mutableStateOf<Result<VaultEntry>?>(null) }
    var retry by remember(entryId) { mutableStateOf(0) }
    LaunchedEffect(entryId, retry) {
        if (entryId != null) loadedEntry = loadEntry(entryId)
    }
    val existingEntry = loadedEntry?.getOrNull()?.takeIf { it.id == entryId }
    if (entryId != null && existingEntry == null) {
        PassAnderAtmosphereBackground {
            Column(Modifier.fillMaxSize()) {
                PassAnderTopBar(title = stringResource(R.string.entry_edit_title), onBack = onBack)
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (loadedEntry == null) {
                        CircularProgressIndicator()
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(stringResource(R.string.error_generic), color = MaterialTheme.colorScheme.error)
                            OutlinedButton(onClick = { loadedEntry = null; retry++ }) {
                                Text(stringResource(R.string.action_retry))
                            }
                        }
                    }
                }
            }
        }
        return
    }

    var entryType by remember(existingEntry) { mutableStateOf(existingEntry?.entryType ?: EntryType.WEBSITE) }
    var title by remember(existingEntry) { mutableStateOf(existingEntry?.title.orEmpty()) }
    var username by remember(existingEntry) { mutableStateOf(existingEntry?.username.orEmpty()) }
    var secret by remember(existingEntry) { mutableStateOf(existingEntry?.secret.orEmpty()) }
    var host by remember(existingEntry) { mutableStateOf(existingEntry?.host.orEmpty()) }
    var notes by remember(existingEntry) { mutableStateOf(existingEntry?.notes.orEmpty()) }
    var folder by remember(existingEntry) { mutableStateOf(existingEntry?.folder ?: "Personal") }
    var category by remember(existingEntry) { mutableStateOf(existingEntry?.category ?: "General") }
    var tagsRaw by remember(existingEntry) { mutableStateOf(existingEntry?.tags?.joinToString(", ").orEmpty()) }
    var isFavorite by remember(existingEntry) { mutableStateOf(existingEntry?.isFavorite ?: false) }
    var showSecret by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        onDispose {
            secret = ""
            notes = ""
            showSecret = false
        }
    }

    PassAnderAtmosphereBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            PassAnderTopBar(
                title = stringResource(
                    if (existingEntry == null) R.string.entry_create_title else R.string.entry_edit_title
                ),
                onBack = onBack
            )

            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(stringResource(R.string.label_entry_type), style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    EntryType.entries.forEach { type ->
                        FilterChip(
                            selected = entryType == type,
                            onClick = { entryType = type },
                            label = { Text(entryTypeLabel(type)) }
                        )
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.label_title)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_title_input")
                )

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(stringResource(R.string.label_username)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_username_input")
                )

                OutlinedTextField(
                    value = secret,
                    onValueChange = { secret = it },
                    label = { Text(stringResource(R.string.label_secret)) },
                    trailingIcon = {
                        IconButton(onClick = { showSecret = !showSecret }) {
                            Icon(
                                if (showSecret) PassAnderIcons.VisibilityOff else PassAnderIcons.Visibility,
                                contentDescription = stringResource(R.string.action_toggle_visibility)
                            )
                        }
                    },
                    visualTransformation = if (showSecret) VisualTransformation.None else PasswordVisualTransformation(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_secret_input")
                )

                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text(stringResource(R.string.label_host)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = folder,
                        onValueChange = { folder = it },
                        label = { Text(stringResource(R.string.label_folder)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = category,
                        onValueChange = { category = it },
                        label = { Text(stringResource(R.string.label_category)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = tagsRaw,
                    onValueChange = { tagsRaw = it },
                    label = { Text(stringResource(R.string.label_tags)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(stringResource(R.string.label_notes)) },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.label_favorite), style = MaterialTheme.typography.bodyLarge)
                    Switch(checked = isFavorite, onCheckedChange = { isFavorite = it })
                }

                Spacer(Modifier.height(6.dp))

                if (errorMessage != null) {
                    Text(errorMessage, color = MaterialTheme.colorScheme.error)
                }
                EmeraldPrimaryButton(
                    text = stringResource(R.string.action_save),
                    onClick = {
                        val originalTags = existingEntry?.tags.orEmpty()
                        val tags = if (tagsRaw == originalTags.joinToString(", ")) originalTags else tagsRaw.split(",")
                        onSave(entryId, entryType, title, username, secret, host, notes, folder, category, tags, isFavorite)
                    },
                    enabled = title.isNotBlank() && !isSaving,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "editor_save_button"
                )
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
