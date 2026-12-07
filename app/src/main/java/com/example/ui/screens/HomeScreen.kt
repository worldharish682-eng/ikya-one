package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.media.MediaStorageHelper
import com.example.data.model.MemoryCollection
import com.example.data.model.MemoryReminder
import com.example.data.model.ReminderStatus
import com.example.data.model.SavedItem
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.ui.components.EmptyStateView
import com.example.ui.components.SavedItemListCard
import com.example.ui.components.collectionIconByName
import com.example.ui.components.formatDateTimeMillis
import com.example.ui.components.parseHexColor
import java.util.Calendar

@Composable
fun HomeScreen(
    profileState: UiState<UserProfile?>,
    itemsState: UiState<List<SavedItem>>,
    collectionsState: UiState<List<MemoryCollection>>,
    remindersState: UiState<List<MemoryReminder>>,
    mediaHelper: MediaStorageHelper,
    onOpenSearch: () -> Unit,
    onOpenSaveAnything: () -> Unit,
    onVoiceCommandSubmit: (String) -> Unit,
    onOpenItem: (SavedItem) -> Unit,
    onToggleFavorite: (SavedItem) -> Unit,
    onOpenCollection: (String) -> Unit,
    onOpenRemindersTab: () -> Unit,
    onOpenMySavesTab: () -> Unit,
    onDeleteForgottenItem: (SavedItem) -> Unit,
    onRemindForgottenItem: (SavedItem) -> Unit
) {
    val profile = (profileState as? UiState.Success)?.data
    val items = (itemsState as? UiState.Success)?.data.orEmpty()
    val collections = (collectionsState as? UiState.Success)?.data.orEmpty()
    val reminders = (remindersState as? UiState.Success)?.data.orEmpty()

    var showVoiceDialog by remember { mutableStateOf(false) }
    var voiceInputText by remember { mutableStateOf("") }

    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                onVoiceCommandSubmit(spoken)
            }
        }
    }

    val firstName = profile?.displayName?.substringBefore(' ')?.takeIf { it.isNotBlank() } ?: "there"
    val greeting = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Hello"
        }
    }

    val activeReminders = remember(reminders) {
        reminders.filter { it.resolvedStatus != ReminderStatus.COMPLETED }
            .sortedBy { it.triggerAtMillis }
    }
    val activeReminderItemIds = remember(activeReminders) {
        activeReminders.map { it.savedItemId }.toSet()
    }
    val forgottenTreasures = remember(items) {
        items.filter { it.openCount == 0L }.reversed().take(5)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Greeting Header
        item {
            Column {
                Text(
                    text = "$greeting, $firstName",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Save anything. Remember why. Find it anytime.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Prominent Universal Search Bar
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(onClick = onOpenSearch)
                    .testTag("home_search_bar")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 15.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Search",
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Search anything you remember…",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Prominent Save Anything + Voice Save Row
        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = onOpenSaveAnything,
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(58.dp)
                        .testTag("home_save_anything_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Save Anything", style = MaterialTheme.typography.titleMedium)
                }

                FilledTonalButton(
                    onClick = {
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak what to save")
                        }
                        try {
                            voiceLauncher.launch(intent)
                        } catch (_: Exception) {
                            showVoiceDialog = true
                        }
                    },
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .height(58.dp)
                        .testTag("home_voice_save_button")
                ) {
                    Icon(Icons.Rounded.Mic, contentDescription = "Voice Save")
                    Spacer(Modifier.width(6.dp))
                    Text("Voice")
                }
            }
        }

        // Loading / Error state for items
        if (itemsState is UiState.Loading) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
        } else if (itemsState is UiState.Error) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text(
                        text = itemsState.message,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }

        // Upcoming Reminders
        if (activeReminders.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Upcoming Reminders",
                    actionLabel = "See all",
                    onAction = onOpenRemindersTab
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(activeReminders.take(6), key = { it.id }) { rem ->
                        val isOverdue = rem.triggerAtMillis < System.currentTimeMillis()
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isOverdue) {
                                    MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
                                } else {
                                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                                }
                            ),
                            modifier = Modifier
                                .width(240.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .clickable {
                                    items.firstOrNull { it.id == rem.savedItemId }?.let(onOpenItem)
                                        ?: onOpenRemindersTab()
                                }
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.NotificationsActive,
                                        contentDescription = null,
                                        tint = if (isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (isOverdue) "Overdue" else "Scheduled",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = rem.savedItemTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (rem.whyText.isNotBlank()) {
                                    Text(
                                        text = rem.whyText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = formatDateTimeMillis(rem.triggerAtMillis),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // Your Collections
        if (collections.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Your Collections",
                    actionLabel = "Browse",
                    onAction = onOpenMySavesTab
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(collections, key = { it.id }) { col ->
                        val count = items.count { col.id in it.collectionIds }
                        val accent = parseHexColor(col.colorHex, MaterialTheme.colorScheme.primary)
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onOpenCollection(col.id) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(accent.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = collectionIconByName(col.iconName),
                                        contentDescription = col.name,
                                        tint = accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(col.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "$count saved",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Recently Saved
        item {
            SectionHeader(
                title = "Recently Saved",
                actionLabel = if (items.isNotEmpty()) "All (${items.size})" else null,
                onAction = onOpenMySavesTab
            )
            Spacer(modifier = Modifier.height(10.dp))
            if (items.isEmpty() && itemsState is UiState.Success) {
                EmptyStateView(
                    icon = Icons.Rounded.BookmarkAdd,
                    title = "Your memory shelf is ready",
                    subtitle = "Save an Instagram reel, YouTube lesson, shopping link, photo, PDF, or quick thought.",
                    actionLabel = "Save Your First Memory",
                    onAction = onOpenSaveAnything
                )
            }
        }

        items(items.take(4), key = { it.id }) { item ->
            SavedItemListCard(
                item = item,
                collections = collections,
                hasActiveReminder = item.id in activeReminderItemIds,
                mediaHelper = mediaHelper,
                onClick = { onOpenItem(item) },
                onFavoriteClick = { onToggleFavorite(item) }
            )
        }

        // Forgotten Treasures
        if (forgottenTreasures.isNotEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(110.dp)
                                .clip(RoundedCornerShape(18.dp))
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_forgotten_treasures),
                                contentDescription = "Forgotten Treasures illustration",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(
                                                MaterialTheme.colorScheme.surface.copy(alpha = 0.05f),
                                                MaterialTheme.colorScheme.surface.copy(alpha = 0.78f)
                                            )
                                        )
                                    )
                            )
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(12.dp)
                            ) {
                                Text(
                                    text = "Forgotten Treasures",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "You saved ${forgottenTreasures.size} item${if (forgottenTreasures.size == 1) "" else "s"} you haven't revisited yet.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        forgottenTreasures.take(3).forEach { treasure ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onOpenItem(treasure) }
                                    .padding(vertical = 8.dp, horizontal = 6.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = treasure.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = treasure.description.ifBlank { treasure.sourcePlatform },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                TextButton(onClick = { onRemindForgottenItem(treasure) }) {
                                    Text("Remind")
                                }
                                TextButton(onClick = { onDeleteForgottenItem(treasure) }) {
                                    Text("Dismiss")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showVoiceDialog) {
        AlertDialog(
            onDismissRequest = { showVoiceDialog = false },
            title = { Text("Voice Save") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Speak or enter your command (e.g., \"Save this Python tutorial under Education and remind me tomorrow at 7 PM\").",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = voiceInputText,
                        onValueChange = { voiceInputText = it },
                        minLines = 2
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onVoiceCommandSubmit(voiceInputText)
                        voiceInputText = ""
                        showVoiceDialog = false
                    },
                    enabled = voiceInputText.isNotBlank()
                ) { Text("Continue") }
            },
            dismissButton = {
                TextButton(onClick = { showVoiceDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SectionHeader(
    title: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground
        )
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) {
                Text(actionLabel)
                Icon(Icons.Rounded.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
    }
}
