package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.media.MediaStorageHelper
import com.example.data.model.ContentType
import com.example.data.model.MemoryCollection
import com.example.data.model.MemoryReminder
import com.example.data.model.ReminderStatus
import com.example.data.model.RepeatRule
import com.example.data.model.SavedItem
import com.example.data.model.UserProfile
import com.example.reminders.ReminderScheduler
import com.example.ui.components.ItemThumbnailPreview
import com.example.ui.components.formatDateTimeMillis
import com.example.ui.components.formatSavedDate

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SavedItemDetailScreen(
    item: SavedItem,
    allItems: List<SavedItem>,
    collections: List<MemoryCollection>,
    reminders: List<MemoryReminder>,
    userProfile: UserProfile?,
    mediaHelper: MediaStorageHelper,
    onBack: () -> Unit,
    onMarkOpened: (String) -> Unit,
    onToggleFavorite: (SavedItem) -> Unit,
    onUpdateItem: (String, String, String, ContentType, String?, String, List<String>, List<String>) -> Unit,
    onCreateReminder: (String, String, String, Long, RepeatRule) -> Unit,
    onDeleteItem: (SavedItem) -> Unit,
    onOpenRelatedItem: (SavedItem) -> Unit
) {
    val context = LocalContext.current
    var showEditDialog by remember { mutableStateOf(false) }
    var showReminderDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var isPlayingAudio by remember { mutableStateOf(false) }

    val mediaPlayer = remember(item.id) { MediaPlayer() }
    DisposableEffect(item.id) {
        onDispose {
            runCatching {
                if (mediaPlayer.isPlaying) mediaPlayer.stop()
                mediaPlayer.release()
            }
        }
    }

    LaunchedEffect(item.id) {
        onMarkOpened(item.id)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    val itemCollections = remember(collections, item.collectionIds) {
        collections.filter { it.id in item.collectionIds }
    }
    val itemReminders = remember(reminders, item.id) {
        reminders.filter { it.savedItemId == item.id && it.resolvedStatus != ReminderStatus.COMPLETED }
    }
    val relatedItems = remember(allItems, item.id) {
        allItems.filter { other ->
            other.id != item.id && (
                other.collectionIds.any { it in item.collectionIds } ||
                    other.tags.any { it in item.tags } ||
                    other.sourcePlatform == item.sourcePlatform
                )
        }.take(4)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(item.sourcePlatform, style = MaterialTheme.typography.titleMedium) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { onToggleFavorite(item) }) {
                        Icon(
                            imageVector = if (item.favorite) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = "Favorite",
                            tint = if (item.favorite) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(onClick = { showEditDialog = true }) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Edit")
                    }
                    IconButton(onClick = { showDeleteConfirm = true }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ItemThumbnailPreview(
                item = item,
                mediaHelper = mediaHelper,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
            )

            // Audio Playback Card if Audio file
            if (item.resolvedType == ContentType.AUDIO && item.localFilePath != null) {
                val audioFile = mediaHelper.getFileOrNull(item.localFilePath)
                if (audioFile != null) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = {
                                if (isPlayingAudio) {
                                    runCatching { mediaPlayer.pause() }
                                    isPlayingAudio = false
                                } else {
                                    runCatching {
                                        mediaPlayer.reset()
                                        mediaPlayer.setDataSource(audioFile.absolutePath)
                                        mediaPlayer.prepare()
                                        mediaPlayer.setOnCompletionListener { isPlayingAudio = false }
                                        mediaPlayer.start()
                                        isPlayingAudio = true
                                    }
                                }
                            }) {
                                Icon(
                                    imageVector = if (isPlayingAudio) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isPlayingAudio) "Pause audio" else "Play audio"
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (isPlayingAudio) "Playing saved audio…" else "Tap to play saved audio",
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                    }
                }
            }

            // Title & Meta
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = item.resolvedType.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = "Saved ${formatSavedDate(item.createdAt)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Text(
                    text = item.title,
                    style = MaterialTheme.typography.headlineMedium
                )

                if (!item.originalUrl.isNullOrBlank()) {
                    Text(
                        text = item.originalUrl,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Remember Why Card
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "WHY I SAVED THIS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = item.description.ifBlank { "No reason added yet — tap Edit to add why you saved this." },
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontStyle = if (item.description.isNotBlank()) FontStyle.Normal else FontStyle.Italic
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            if (!item.extractedText.isNullOrBlank()) {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("Document Text Preview", style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = item.extractedText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 8
                        )
                    }
                }
            }

            // Collections & Tags
            if (itemCollections.isNotEmpty() || item.tags.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    itemCollections.forEach { col ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = col.name,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                    item.tags.forEach { tag ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = "#$tag",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            // Active Reminders
            if (itemReminders.isNotEmpty()) {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Scheduled Reminder", style = MaterialTheme.typography.titleSmall)
                        }
                        Spacer(Modifier.height(6.dp))
                        itemReminders.forEach { rem ->
                            Text(
                                text = "${formatDateTimeMillis(rem.triggerAtMillis)} (${rem.resolvedRepeat.label})",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }

            // Primary Actions
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (!item.originalUrl.isNullOrBlank() || !item.localFilePath.isNullOrBlank()) {
                    Button(
                        onClick = {
                            if (!item.originalUrl.isNullOrBlank()) {
                                val url = item.originalUrl.let {
                                    if (it.startsWith("http://", true) || it.startsWith("https://", true)) it
                                    else "https://$it"
                                }
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                }
                            } else if (!item.localFilePath.isNullOrBlank()) {
                                mediaHelper.openStoredFile(context, item.localFilePath)
                            }
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (!item.originalUrl.isNullOrBlank()) "Open Original" else "Open File")
                    }
                }

                OutlinedButton(
                    onClick = { showReminderDialog = true },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                ) {
                    Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Remind Me")
                }
            }

            OutlinedButton(
                onClick = {
                    val shareText = buildString {
                        append(item.title)
                        if (item.description.isNotBlank()) append("\nWhy: ${item.description}")
                        if (!item.originalUrl.isNullOrBlank()) append("\n${item.originalUrl}")
                    }
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, shareText)
                    }
                    context.startActivity(Intent.createChooser(shareIntent, "Share memory"))
                },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Share Memory")
            }

            // Related Saved Items
            if (relatedItems.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text("Related Memories", style = MaterialTheme.typography.titleLarge)
                relatedItems.forEach { rel ->
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onOpenRelatedItem(rel) }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ItemThumbnailPreview(rel, mediaHelper, Modifier.size(48.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rel.title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                Text(
                                    rel.description.ifBlank { rel.sourcePlatform },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditDialog) {
        var editTitle by remember { mutableStateOf(item.title) }
        var editDesc by remember { mutableStateOf(item.description) }
        var editUrl by remember { mutableStateOf(item.originalUrl.orEmpty()) }
        var editTags by remember { mutableStateOf(item.tags.joinToString(", ")) }
        var editCols by remember { mutableStateOf(item.collectionIds.toSet()) }

        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            title = { Text("Edit Memory") },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    OutlinedTextField(
                        value = editTitle,
                        onValueChange = { editTitle = it },
                        label = { Text("Title") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = editDesc,
                        onValueChange = { editDesc = it },
                        label = { Text("Why I saved this") },
                        minLines = 2
                    )
                    OutlinedTextField(
                        value = editUrl,
                        onValueChange = { editUrl = it },
                        label = { Text("Original URL (optional)") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = editTags,
                        onValueChange = { editTags = it },
                        label = { Text("Tags (comma separated)") },
                        singleLine = true
                    )
                    Text("Collections", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        collections.forEach { col ->
                            val selected = col.id in editCols
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    editCols = if (selected) editCols - col.id else editCols + col.id
                                },
                                label = { Text(col.name) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val parsedTags = editTags.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    onUpdateItem(
                        item.id,
                        editTitle,
                        editDesc,
                        item.resolvedType,
                        editUrl.ifBlank { null },
                        item.sourcePlatform,
                        editCols.toList(),
                        parsedTags
                    )
                    showEditDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showEditDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showReminderDialog) {
        var triggerAt by remember { mutableStateOf(System.currentTimeMillis() + 3_600_000L) }
        var repeatRule by remember { mutableStateOf(RepeatRule.NONE) }

        AlertDialog(
            onDismissRequest = { showReminderDialog = false },
            title = { Text("Set Reminder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(formatDateTimeMillis(triggerAt), style = MaterialTheme.typography.titleMedium)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        AssistChip(
                            onClick = { triggerAt = System.currentTimeMillis() + 3_600_000L },
                            label = { Text("In 1 hr") }
                        )
                        AssistChip(
                            onClick = { triggerAt = System.currentTimeMillis() + 3 * 3_600_000L },
                            label = { Text("Today (+3h)") }
                        )
                        AssistChip(
                            onClick = { triggerAt = System.currentTimeMillis() + 86_400_000L },
                            label = { Text("Tomorrow") }
                        )
                        AssistChip(
                            onClick = {
                                val start = (userProfile?.preferredFreeTimeStartHour ?: 19L).toInt()
                                val end = (userProfile?.preferredFreeTimeEndHour ?: 21L).toInt()
                                triggerAt = ReminderScheduler.computeFreeTimeMillis(start, end)
                                repeatRule = RepeatRule.FREE_TIME
                            },
                            label = { Text("Free Time") }
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        RepeatRule.entries.forEach { rule ->
                            FilterChip(
                                selected = repeatRule == rule,
                                onClick = { repeatRule = rule },
                                label = { Text(rule.label) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    onCreateReminder(item.id, item.title, item.description, triggerAt, repeatRule)
                    showReminderDialog = false
                }) { Text("Schedule") }
            },
            dismissButton = {
                TextButton(onClick = { showReminderDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete Saved Memory?") },
            text = { Text("This removes \"${item.title}\" and any linked reminders.") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    onDeleteItem(item)
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }
}
