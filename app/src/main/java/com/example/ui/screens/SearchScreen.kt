package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.data.media.MediaStorageHelper
import com.example.data.model.ContentType
import com.example.data.model.MemoryCollection
import com.example.data.model.MemoryReminder
import com.example.data.model.ReminderStatus
import com.example.data.model.SavedItem
import com.example.data.model.UiState
import com.example.ui.components.EmptyStateView
import com.example.ui.components.SavedItemListCard
import com.example.ui.viewmodel.AiSearchUiState

private val NATURAL_QUERY_EXAMPLES = listOf(
    "Find my birthday dress",
    "Show my Physics videos",
    "Find my saved laptop",
    "Show my business ideas",
    "Find the restaurant I saved",
    "Show everything I haven't opened"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    itemsState: UiState<List<SavedItem>>,
    collectionsState: UiState<List<MemoryCollection>>,
    remindersState: UiState<List<MemoryReminder>>,
    aiSearchState: AiSearchUiState,
    recentSearches: List<String>,
    mediaHelper: MediaStorageHelper,
    onRunAiSearch: (String) -> Unit,
    onClearAiSearch: () -> Unit,
    onRecordRecentSearch: (String) -> Unit,
    onOpenItem: (SavedItem) -> Unit,
    onToggleFavorite: (SavedItem) -> Unit
) {
    val allItems = (itemsState as? UiState.Success)?.data.orEmpty()
    val collections = (collectionsState as? UiState.Success)?.data.orEmpty()
    val reminders = (remindersState as? UiState.Success)?.data.orEmpty()
    val collectionMap = remember(collections) { collections.associate { it.id to it.name } }
    val activeReminderIds = remember(reminders) {
        reminders.filter { it.resolvedStatus != ReminderStatus.COMPLETED }.map { it.savedItemId }.toSet()
    }

    var query by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf<ContentType?>(null) }
    var favoritesOnly by remember { mutableStateOf(false) }
    var unopenedOnly by remember { mutableStateOf(false) }
    var withReminderOnly by remember { mutableStateOf(false) }

    val voiceSearchLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                query = spoken
                onRunAiSearch(spoken)
            }
        }
    }

    // Tokenized multi-field keyword matching across title, description, tags, collections, platform, URL, extractedText
    val keywordMatches by remember(
        allItems, collectionMap, activeReminderIds, query, selectedType, favoritesOnly, unopenedOnly, withReminderOnly
    ) {
        derivedStateOf {
            val stopWords = setOf("find", "show", "my", "the", "a", "an", "for", "from", "in", "on", "to", "i", "saved", "wanted", "that", "everything")
            val tokens = query.trim().lowercase()
                .split(Regex("\\s+"))
                .filter { it.isNotBlank() && it !in stopWords }

            allItems.filter { item ->
                val typeOk = selectedType == null || item.resolvedType == selectedType
                val favOk = !favoritesOnly || item.favorite
                val openOk = !unopenedOnly || item.openCount == 0L
                val remOk = !withReminderOnly || item.id in activeReminderIds

                if (!typeOk || !favOk || !openOk || !remOk) return@filter false
                if (query.isBlank()) return@filter true

                val itemCollectionNames = item.collectionIds.mapNotNull { collectionMap[it] }.joinToString(" ")
                val corpus = buildString {
                    append(item.title).append(' ')
                    append(item.description).append(' ')
                    append(item.sourcePlatform).append(' ')
                    append(item.resolvedType.label).append(' ')
                    append(item.originalUrl.orEmpty()).append(' ')
                    append(item.extractedText.orEmpty()).append(' ')
                    append(item.tags.joinToString(" ")).append(' ')
                    append(itemCollectionNames)
                }.lowercase()

                if (tokens.isEmpty()) {
                    if ("haven't opened" in query.lowercase() || "unopened" in query.lowercase()) {
                        item.openCount == 0L
                    } else true
                } else {
                    tokens.any { token -> token in corpus }
                }
            }.sortedByDescending { item ->
                val corpus = "${item.title} ${item.description} ${item.tags.joinToString(" ")}".lowercase()
                tokens.count { it in corpus }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = "Universal Search",
                style = MaterialTheme.typography.headlineLarge
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Search titles, why you saved it, platforms, tags, or ask naturally.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Large Search Field
        item {
            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it
                    if (it.isBlank()) onClearAiSearch()
                },
                placeholder = { Text("Try \"birthday dress\" or \"Physics videos\"…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    Row {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = {
                                query = ""
                                onClearAiSearch()
                            }) {
                                Icon(Icons.Rounded.Clear, contentDescription = "Clear search")
                            }
                        }
                        IconButton(onClick = {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                putExtra(RecognizerIntent.EXTRA_PROMPT, "What memory are you looking for?")
                            }
                            runCatching { voiceSearchLauncher.launch(intent) }
                        }) {
                            Icon(Icons.Rounded.Mic, contentDescription = "Voice search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    if (query.isNotBlank()) onRecordRecentSearch(query)
                }),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("universal_search_input")
            )
        }

        // Smart AI Search Action + Filters
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                FilledTonalButton(
                    onClick = { onRunAiSearch(query) },
                    enabled = query.isNotBlank() && aiSearchState !is AiSearchUiState.Loading,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("ask_memory_ai_button")
                ) {
                    if (aiSearchState is AiSearchUiState.Loading) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Searching with AI…")
                    } else {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Ask Memory AI")
                    }
                }
            }
        }

        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                FilterChip(
                    selected = favoritesOnly,
                    onClick = { favoritesOnly = !favoritesOnly },
                    label = { Text("Favorites") }
                )
                FilterChip(
                    selected = unopenedOnly,
                    onClick = { unopenedOnly = !unopenedOnly },
                    label = { Text("Unopened") }
                )
                FilterChip(
                    selected = withReminderOnly,
                    onClick = { withReminderOnly = !withReminderOnly },
                    label = { Text("Has Reminder") }
                )
                ContentType.entries.forEach { type ->
                    FilterChip(
                        selected = selectedType == type,
                        onClick = { selectedType = if (selectedType == type) null else type },
                        label = { Text(type.label) }
                    )
                }
            }
        }

        // Recent Searches & Natural Language Suggestions when query is empty
        if (query.isBlank()) {
            if (recentSearches.isNotEmpty()) {
                item {
                    Text("Recent Searches", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        recentSearches.forEach { term ->
                            AssistChip(
                                onClick = { query = term },
                                label = { Text(term) }
                            )
                        }
                    }
                }
            }

            item {
                Text("Try Natural-Language Search", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    NATURAL_QUERY_EXAMPLES.forEach { example ->
                        AssistChip(
                            onClick = {
                                query = example
                                onRecordRecentSearch(example)
                            },
                            label = { Text(example) }
                        )
                    }
                }
            }
        }

        // AI Semantic Results Banner if available
        when (aiSearchState) {
            is AiSearchUiState.Error -> {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Text(
                                text = aiSearchState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onClearAiSearch) { Text("Dismiss") }
                        }
                    }
                }
            }
            is AiSearchUiState.Results -> {
                val aiItems = aiSearchState.matches.mapNotNull { match ->
                    allItems.firstOrNull { it.id == match.itemId }?.let { it to match.reason }
                }
                if (aiItems.isNotEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "AI Memory Matches (${aiItems.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = onClearAiSearch) { Text("Reset") }
                            }
                        }
                    }
                    items(aiItems, key = { "ai_${it.first.id}" }) { (item, reason) ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            SavedItemListCard(
                                item = item,
                                collections = collections,
                                hasActiveReminder = item.id in activeReminderIds,
                                mediaHelper = mediaHelper,
                                onClick = { onOpenItem(item) },
                                onFavoriteClick = { onToggleFavorite(item) }
                            )
                            if (reason.isNotBlank()) {
                                Text(
                                    text = "Match: $reason",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(start = 12.dp)
                                )
                            }
                        }
                    }
                }
            }
            else -> {}
        }

        // Standard Full-Text Keyword Matches
        item {
            Text(
                text = if (query.isBlank()) "All Searchable Memories (${keywordMatches.size})"
                else "Keyword Matches (${keywordMatches.size})",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (keywordMatches.isEmpty()) {
            item {
                EmptyStateView(
                    icon = Icons.Rounded.Search,
                    title = "No matching memories found",
                    subtitle = "Try tapping \"Ask Memory AI\" for natural-language matching or adjust your filters."
                )
            }
        } else {
            items(keywordMatches, key = { it.id }) { item ->
                SavedItemListCard(
                    item = item,
                    collections = collections,
                    hasActiveReminder = item.id in activeReminderIds,
                    mediaHelper = mediaHelper,
                    onClick = { onOpenItem(item) },
                    onFavoriteClick = { onToggleFavorite(item) }
                )
            }
        }
    }
}
