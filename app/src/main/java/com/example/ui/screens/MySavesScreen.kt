package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.media.MediaStorageHelper
import com.example.data.model.ContentType
import com.example.data.model.MemoryCollection
import com.example.data.model.MemoryReminder
import com.example.data.model.ReminderStatus
import com.example.data.model.SavedItem
import com.example.data.model.SortOrder
import com.example.data.model.UiState
import com.example.ui.components.EmptyStateView
import com.example.ui.components.SavedItemGridCard
import com.example.ui.components.SavedItemListCard

@Composable
fun MySavesScreen(
    itemsState: UiState<List<SavedItem>>,
    collectionsState: UiState<List<MemoryCollection>>,
    remindersState: UiState<List<MemoryReminder>>,
    mediaHelper: MediaStorageHelper,
    initialCollectionFilter: String? = null,
    onClearCollectionFilter: () -> Unit = {},
    onOpenItem: (SavedItem) -> Unit,
    onToggleFavorite: (SavedItem) -> Unit,
    onBulkFavorite: (List<String>, Boolean) -> Unit,
    onBulkMoveToCollection: (List<String>, String) -> Unit,
    onDeleteItems: (List<SavedItem>) -> Unit,
    onOpenSaveAnything: () -> Unit
) {
    val allItems = (itemsState as? UiState.Success)?.data.orEmpty()
    val collections = (collectionsState as? UiState.Success)?.data.orEmpty()
    val reminders = (remindersState as? UiState.Success)?.data.orEmpty()

    var selectedType by remember { mutableStateOf<ContentType?>(null) }
    var selectedCollectionId by remember(initialCollectionFilter) { mutableStateOf(initialCollectionFilter) }
    var favoritesOnly by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var isGridView by remember { mutableStateOf(false) }
    var sortOrder by remember { mutableStateOf(SortOrder.NEWEST) }
    var showSortMenu by remember { mutableStateOf(false) }

    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val selectionMode = selectedIds.isNotEmpty()
    var showMoveDialog by remember { mutableStateOf(false) }

    val activeReminderItemIds = remember(reminders) {
        reminders.filter { it.resolvedStatus != ReminderStatus.COMPLETED }.map { it.savedItemId }.toSet()
    }

    val filteredItems by remember(allItems, selectedType, selectedCollectionId, favoritesOnly, searchQuery, sortOrder) {
        derivedStateOf {
            val query = searchQuery.trim().lowercase()
            val base = allItems.filter { item ->
                (selectedType == null || item.resolvedType == selectedType) &&
                    (selectedCollectionId == null || selectedCollectionId in item.collectionIds) &&
                    (!favoritesOnly || item.favorite) &&
                    (query.isEmpty() ||
                        item.title.lowercase().contains(query) ||
                        item.description.lowercase().contains(query) ||
                        item.sourcePlatform.lowercase().contains(query) ||
                        item.tags.any { it.lowercase().contains(query) } ||
                        item.originalUrl.orEmpty().lowercase().contains(query))
            }
            when (sortOrder) {
                SortOrder.NEWEST -> base.sortedByDescending { it.createdAt?.seconds ?: Long.MAX_VALUE }
                SortOrder.OLDEST -> base.sortedBy { it.createdAt?.seconds ?: 0L }
                SortOrder.TITLE_AZ -> base.sortedBy { it.title.lowercase() }
                SortOrder.FAVORITES_FIRST -> base.sortedWith(
                    compareByDescending<SavedItem> { it.favorite }.thenByDescending { it.createdAt?.seconds ?: 0L }
                )
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header + View Controls
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
            if (selectionMode) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        IconButton(onClick = { selectedIds = emptySet() }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Cancel selection")
                        }
                        Text(
                            text = "${selectedIds.size} selected",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = {
                            onBulkFavorite(selectedIds.toList(), true)
                            selectedIds = emptySet()
                        }) {
                            Icon(Icons.Rounded.Favorite, contentDescription = "Favorite selected")
                        }
                        IconButton(onClick = { showMoveDialog = true }) {
                            Icon(Icons.Rounded.DriveFileMove, contentDescription = "Move to collection")
                        }
                        IconButton(onClick = {
                            val toDelete = allItems.filter { it.id in selectedIds }
                            onDeleteItems(toDelete)
                            selectedIds = emptySet()
                        }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete selected")
                        }
                    }
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "My Saves",
                        style = MaterialTheme.typography.headlineLarge
                    )
                    Row {
                        Box {
                            IconButton(onClick = { showSortMenu = true }) {
                                Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sort")
                            }
                            DropdownMenu(
                                expanded = showSortMenu,
                                onDismissRequest = { showSortMenu = false }
                            ) {
                                SortOrder.entries.forEach { order ->
                                    DropdownMenuItem(
                                        text = { Text(order.label) },
                                        onClick = {
                                            sortOrder = order
                                            showSortMenu = false
                                        }
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = { isGridView = !isGridView },
                            modifier = Modifier.testTag("toggle_grid_list")
                        ) {
                            Icon(
                                imageVector = if (isGridView) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
                                contentDescription = "Toggle grid or list view"
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Filter saved library…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Type Filter Chips
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                FilterChip(
                    selected = selectedType == null && !favoritesOnly && selectedCollectionId == null,
                    onClick = {
                        selectedType = null
                        favoritesOnly = false
                        selectedCollectionId = null
                        onClearCollectionFilter()
                    },
                    label = { Text("All (${allItems.size})") }
                )
                FilterChip(
                    selected = favoritesOnly,
                    onClick = { favoritesOnly = !favoritesOnly },
                    label = { Text("Favorites") },
                    leadingIcon = { Icon(Icons.Rounded.Favorite, null, Modifier.size(16.dp)) }
                )
                ContentType.entries.forEach { type ->
                    FilterChip(
                        selected = selectedType == type,
                        onClick = { selectedType = if (selectedType == type) null else type },
                        label = { Text(type.label) }
                    )
                }
            }

            if (collections.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    collections.forEach { col ->
                        val active = selectedCollectionId == col.id
                        FilterChip(
                            selected = active,
                            onClick = {
                                if (active) {
                                    selectedCollectionId = null
                                    onClearCollectionFilter()
                                } else {
                                    selectedCollectionId = col.id
                                }
                            },
                            label = { Text(col.name) }
                        )
                    }
                }
            }
        }

        when {
            itemsState is UiState.Loading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            filteredItems.isEmpty() -> {
                EmptyStateView(
                    icon = Icons.Rounded.BookmarkBorder,
                    title = if (allItems.isEmpty()) "No saves yet" else "No matching memories",
                    subtitle = if (allItems.isEmpty()) {
                        "Tap Save Anything or share from another app to build your personal library."
                    } else {
                        "Try clearing a filter or searching with another keyword."
                    },
                    actionLabel = if (allItems.isEmpty()) "Save Anything" else null,
                    onAction = if (allItems.isEmpty()) onOpenSaveAnything else null
                )
            }
            isGridView -> {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 160.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filteredItems, key = { it.id }) { item ->
                        val selected = item.id in selectedIds
                        SavedItemGridCard(
                            item = item,
                            hasActiveReminder = item.id in activeReminderItemIds,
                            mediaHelper = mediaHelper,
                            selectionMode = selectionMode,
                            isSelected = selected,
                            onClick = {
                                if (selectionMode) {
                                    selectedIds = if (selected) selectedIds - item.id else selectedIds + item.id
                                } else {
                                    onOpenItem(item)
                                }
                            },
                            onLongClick = {
                                selectedIds = if (selected) selectedIds - item.id else selectedIds + item.id
                            },
                            onFavoriteClick = { onToggleFavorite(item) }
                        )
                    }
                }
            }
            else -> {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filteredItems, key = { it.id }) { item ->
                        val selected = item.id in selectedIds
                        SavedItemListCard(
                            item = item,
                            collections = collections,
                            hasActiveReminder = item.id in activeReminderItemIds,
                            mediaHelper = mediaHelper,
                            selectionMode = selectionMode,
                            isSelected = selected,
                            onClick = {
                                if (selectionMode) {
                                    selectedIds = if (selected) selectedIds - item.id else selectedIds + item.id
                                } else {
                                    onOpenItem(item)
                                }
                            },
                            onLongClick = {
                                selectedIds = if (selected) selectedIds - item.id else selectedIds + item.id
                            },
                            onFavoriteClick = { onToggleFavorite(item) }
                        )
                    }
                }
            }
        }
    }

    if (showMoveDialog) {
        AlertDialog(
            onDismissRequest = { showMoveDialog = false },
            title = { Text("Add to Collection") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    collections.forEach { col ->
                        TextButton(
                            onClick = {
                                onBulkMoveToCollection(selectedIds.toList(), col.id)
                                selectedIds = emptySet()
                                showMoveDialog = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(col.name, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMoveDialog = false }) { Text("Close") }
            }
        )
    }
}
