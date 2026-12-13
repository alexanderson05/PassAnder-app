package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import com.example.ui.components.PassAnderIcons
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.EntryType
import com.example.domain.model.VaultEntry
import com.example.ui.components.GlassMetallicCard
import com.example.ui.components.PassAnderAtmosphereBackground
import com.example.ui.components.PassAnderTopBar
import com.example.ui.components.entryTypeIcon
import com.example.ui.components.entryTypeLabel

@Composable
fun EntryListScreen(
    entries: List<VaultEntry>,
    filterType: EntryType?,
    filterFolder: String?,
    favoritesOnly: Boolean,
    onBack: (() -> Unit)?,
    onOpenEntry: (String) -> Unit,
    onCopySecret: (VaultEntry) -> Unit,
    onCreateEntry: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedType by remember(filterType) { mutableStateOf(filterType) }
    var onlyFavorites by remember(favoritesOnly) { mutableStateOf(favoritesOnly) }

    val filtered = remember(entries, selectedType, filterFolder, onlyFavorites) {
        entries.filter { e ->
            (selectedType == null || e.entryType == selectedType) &&
                (filterFolder == null || e.folder.equals(filterFolder, ignoreCase = true)) &&
                (!onlyFavorites || e.isFavorite)
        }
    }

    PassAnderAtmosphereBackground(modifier = modifier) {
        androidx.compose.foundation.layout.Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                PassAnderTopBar(
                    title = filterFolder ?: selectedType?.let { entryTypeLabel(it) }
                        ?: stringResource(R.string.all_entries),
                    onBack = onBack,
                    actions = {
                        IconButton(onClick = onCreateEntry, modifier = Modifier.testTag("list_add_button")) {
                            Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.action_add_entry))
                        }
                    }
                )

                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        FilterChip(
                            selected = selectedType == null && !onlyFavorites,
                            onClick = { selectedType = null; onlyFavorites = false },
                            label = { Text(stringResource(R.string.all_entries)) }
                        )
                    }
                    item {
                        FilterChip(
                            selected = onlyFavorites,
                            onClick = { onlyFavorites = !onlyFavorites },
                            label = { Text(stringResource(R.string.dashboard_favorites)) }
                        )
                    }
                    items(EntryType.entries) { type ->
                        FilterChip(
                            selected = selectedType == type,
                            onClick = { selectedType = if (selectedType == type) null else type },
                            label = { Text(entryTypeLabel(type)) }
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (filtered.isEmpty()) {
                        item {
                            GlassMetallicCard {
                                Text(
                                    stringResource(R.string.empty_vault_subtitle),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        items(filtered, key = { it.id }) { entry ->
                            DashboardEntryRow(
                                entry = entry,
                                onClick = { onOpenEntry(entry.id) },
                                onCopy = { onCopySecret(entry) }
                            )
                        }
                    }
                }
            }

            FloatingActionButton(
                onClick = onCreateEntry,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(20.dp)
            ) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.action_add_entry))
            }
        }
    }
}

@Composable
fun CategoriesScreen(
    entries: List<VaultEntry>,
    onBack: () -> Unit,
    onSelectCategory: (EntryType) -> Unit
) {
    PassAnderAtmosphereBackground {
        Column(modifier = Modifier.fillMaxSize()) {
            PassAnderTopBar(title = stringResource(R.string.categories_title), onBack = onBack)
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(EntryType.entries) { type ->
                    val count = entries.count { it.entryType == type }
                    GlassMetallicCard(onClick = { onSelectCategory(type) }) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(entryTypeIcon(type), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(12.dp))
                                Text(entryTypeLabel(type), style = MaterialTheme.typography.titleMedium)
                            }
                            Text(
                                "$count",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FoldersScreen(
    entries: List<VaultEntry>,
    onBack: () -> Unit,
    onSelectFolder: (String) -> Unit
) {
    val folders = remember(entries) {
        val grouped = entries.groupBy { it.folder.ifBlank { "Personal" } }
        val defaults = listOf("Personal", "Work", "Infrastructure", "Finance")
        (defaults + grouped.keys).distinct().map { name -> name to (grouped[name]?.size ?: 0) }
    }

    PassAnderAtmosphereBackground {
        Column(modifier = Modifier.fillMaxSize()) {
            PassAnderTopBar(title = stringResource(R.string.folders_title), onBack = onBack)
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(folders) { (folderName, count) ->
                    GlassMetallicCard(onClick = { onSelectFolder(folderName) }) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(PassAnderIcons.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                Spacer(Modifier.width(12.dp))
                                Text(folderName, style = MaterialTheme.typography.titleMedium)
                            }
                            Text("$count", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.secondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SearchResultsScreen(
    entries: List<VaultEntry>,
    initialQuery: String,
    onBack: () -> Unit,
    onOpenEntry: (String) -> Unit,
    onCopySecret: (VaultEntry) -> Unit
) {
    var query by remember(initialQuery) { mutableStateOf(initialQuery) }
    val results = remember(entries, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) entries else entries.filter {
            it.title.lowercase().contains(q) ||
                it.username.lowercase().contains(q) ||
                it.host.lowercase().contains(q) ||
                it.folder.lowercase().contains(q) ||
                it.category.lowercase().contains(q) ||
                it.tags.any { tag -> tag.lowercase().contains(q) }
        }
    }

    PassAnderAtmosphereBackground {
        Column(modifier = Modifier.fillMaxSize()) {
            PassAnderTopBar(title = stringResource(R.string.search_results_title), onBack = onBack)

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                placeholder = { Text(stringResource(R.string.dashboard_search_placeholder)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .testTag("search_screen_input")
            )

            Spacer(Modifier.height(12.dp))

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(results, key = { it.id }) { entry ->
                    DashboardEntryRow(
                        entry = entry,
                        onClick = { onOpenEntry(entry.id) },
                        onCopy = { onCopySecret(entry) }
                    )
                }
            }
        }
    }
}
