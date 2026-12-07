package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.StickyNote2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.model.ContentType
import com.example.data.model.MemoryCollection
import com.example.data.model.RepeatRule
import com.example.data.model.UserProfile
import com.example.reminders.ReminderScheduler
import com.example.ui.components.formatDateTimeMillis
import com.example.ui.viewmodel.IkyaMainViewModel
import com.example.ui.viewmodel.SaveDraftState
import java.util.Calendar

private val SUGGESTED_REASONS = listOf(
    "Want to buy this later",
    "Important for exam / study",
    "Gift idea",
    "Try this recipe",
    "Business inspiration",
    "Watch during free time"
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SaveAnythingSheet(
    draft: SaveDraftState,
    collections: List<MemoryCollection>,
    userProfile: UserProfile?,
    viewModel: IkyaMainViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showVoiceFallbackDialog by remember { mutableStateOf(false) }
    var voiceFallbackInput by remember { mutableStateOf("") }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* Permission handled gracefully; reminder still stored in Firestore */ }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val mime = context.contentResolver.getType(uri).orEmpty()
            val type = if (mime.startsWith("video/")) ContentType.VIDEO else ContentType.IMAGE
            viewModel.importMediaUri(uri, type)
        }
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importMediaUri(uri, ContentType.DOCUMENT)
        }
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importMediaUri(uri, ContentType.AUDIO)
        }
    }

    val speechForWhyLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                viewModel.updateSaveDraft {
                    val merged = if (it.description.isBlank()) spoken else "${it.description} $spoken"
                    it.copy(description = merged)
                }
            }
        }
    }

    val speechForVoiceSaveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                viewModel.parseVoiceCommand(spoken)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Text(
                        text = "Save Anything",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Only a title or link is needed — details are optional.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close save sheet")
                }
            }

            // Quick source selector row
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                FilterChip(
                    selected = draft.contentType == ContentType.LINK,
                    onClick = {
                        viewModel.updateSaveDraft { it.copy(contentType = ContentType.LINK, sourcePlatform = "Web") }
                    },
                    label = { Text("Link") },
                    leadingIcon = { Icon(Icons.Rounded.Link, null, Modifier.size(16.dp)) }
                )
                FilterChip(
                    selected = draft.contentType == ContentType.IMAGE || draft.contentType == ContentType.VIDEO,
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                        )
                    },
                    label = { Text("Photo / Video") },
                    leadingIcon = { Icon(Icons.Rounded.Image, null, Modifier.size(16.dp)) }
                )
                FilterChip(
                    selected = draft.contentType == ContentType.DOCUMENT,
                    onClick = {
                        documentPickerLauncher.launch(arrayOf("application/pdf", "text/*"))
                    },
                    label = { Text("PDF / Doc") },
                    leadingIcon = { Icon(Icons.Rounded.Description, null, Modifier.size(16.dp)) }
                )
                FilterChip(
                    selected = draft.contentType == ContentType.AUDIO,
                    onClick = {
                        audioPickerLauncher.launch(arrayOf("audio/*"))
                    },
                    label = { Text("Audio") },
                    leadingIcon = { Icon(Icons.Rounded.AudioFile, null, Modifier.size(16.dp)) }
                )
                FilterChip(
                    selected = draft.contentType == ContentType.NOTE,
                    onClick = {
                        viewModel.updateSaveDraft { it.copy(contentType = ContentType.NOTE, sourcePlatform = "Note") }
                    },
                    label = { Text("Note") },
                    leadingIcon = { Icon(Icons.Rounded.StickyNote2, null, Modifier.size(16.dp)) }
                )
                FilterChip(
                    selected = draft.contentType == ContentType.LOCATION,
                    onClick = {
                        viewModel.updateSaveDraft {
                            it.copy(contentType = ContentType.LOCATION, sourcePlatform = "Google Maps")
                        }
                    },
                    label = { Text("Location") },
                    leadingIcon = { Icon(Icons.Rounded.LocationOn, null, Modifier.size(16.dp)) }
                )
                AssistChip(
                    onClick = {
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_PROMPT, "Say what to save & optional reminder")
                        }
                        try {
                            speechForVoiceSaveLauncher.launch(intent)
                        } catch (_: Exception) {
                            showVoiceFallbackDialog = true
                        }
                    },
                    label = { Text("Voice Save") },
                    leadingIcon = { Icon(Icons.Rounded.Mic, null, Modifier.size(16.dp)) }
                )
            }

            if (draft.contentType == ContentType.LINK || draft.contentType == ContentType.VIDEO || draft.contentType == ContentType.LOCATION) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = draft.originalUrl,
                        onValueChange = { url -> viewModel.updateSaveDraft { it.copy(originalUrl = url) } },
                        label = {
                            Text(
                                if (draft.contentType == ContentType.LOCATION) "Google Maps link or address"
                                else "Paste URL (Instagram, YouTube, Amazon, Web…)"
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("save_url_input")
                    )
                    OutlinedButton(
                        onClick = { viewModel.fetchLinkMetadata(draft.originalUrl) },
                        enabled = draft.originalUrl.isNotBlank() && !draft.isFetchingPreview,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.height(54.dp)
                    ) {
                        if (draft.isFetchingPreview) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Preview")
                        }
                    }
                }
            }

            if (draft.localFilePath != null) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (draft.contentType == ContentType.VIDEO) Icons.Rounded.PlayCircle else Icons.Rounded.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "File attached securely (${draft.contentType.label})",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            OutlinedTextField(
                value = draft.title,
                onValueChange = { t -> viewModel.updateSaveDraft { it.copy(title = t) } },
                label = { Text("Title") },
                placeholder = { Text("e.g., Black Birthday Dress Reel or 12th Physics Video") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("save_title_input")
            )

            // Signature Remember Why field
            OutlinedTextField(
                value = draft.description,
                onValueChange = { d -> viewModel.updateSaveDraft { it.copy(description = d) } },
                label = { Text("Why did you save this? (optional)") },
                placeholder = { Text("I want to buy this dress for my birthday…") },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(14.dp),
                trailingIcon = {
                    IconButton(onClick = {
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_PROMPT, "Explain why you saved this")
                        }
                        try {
                            speechForWhyLauncher.launch(intent)
                        } catch (_: Exception) {
                            showVoiceFallbackDialog = true
                        }
                    }) {
                        Icon(Icons.Rounded.Mic, contentDescription = "Dictate why")
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("save_why_input")
            )

            // Suggested quick reasons
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                SUGGESTED_REASONS.forEach { reason ->
                    AssistChip(
                        onClick = {
                            viewModel.updateSaveDraft { it.copy(description = reason) }
                        },
                        label = { Text(reason, style = MaterialTheme.typography.bodySmall) }
                    )
                }
            }

            // Smart AI Categorization action
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Collections (${draft.selectedCollectionIds.size} selected)",
                    style = MaterialTheme.typography.titleSmall
                )
                TextButton(
                    onClick = { viewModel.runSmartSuggest() },
                    enabled = !draft.isAiSuggesting
                ) {
                    if (draft.isAiSuggesting) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                        Text("Thinking…")
                    } else {
                        Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Smart Suggest")
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                collections.forEach { col ->
                    val selected = col.id in draft.selectedCollectionIds
                    FilterChip(
                        selected = selected,
                        onClick = {
                            viewModel.updateSaveDraft {
                                val next = if (selected) it.selectedCollectionIds - col.id else it.selectedCollectionIds + col.id
                                it.copy(selectedCollectionIds = next)
                            }
                        },
                        label = { Text(col.name) }
                    )
                }
            }

            OutlinedTextField(
                value = draft.tagsText,
                onValueChange = { tags -> viewModel.updateSaveDraft { it.copy(tagsText = tags) } },
                label = { Text("Tags (comma separated, optional)") },
                placeholder = { Text("birthday, exam, laptop") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            // Optional Reminder toggle
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text("Add Reminder", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = if (draft.reminderEnabled) formatDateTimeMillis(draft.reminderAtMillis) else "Optional revisit alert",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = draft.reminderEnabled,
                            onCheckedChange = { enabled ->
                                if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (!granted) {
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                }
                                viewModel.updateSaveDraft { it.copy(reminderEnabled = enabled) }
                            }
                        )
                    }

                    AnimatedVisibility(visible = draft.reminderEnabled) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 12.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            ) {
                                AssistChip(
                                    onClick = {
                                        viewModel.updateSaveDraft {
                                            it.copy(reminderAtMillis = viewModel.buildQuickReminderMillis(hoursFromNow = 3))
                                        }
                                    },
                                    label = { Text("Today (+3h)") }
                                )
                                AssistChip(
                                    onClick = {
                                        viewModel.updateSaveDraft {
                                            it.copy(reminderAtMillis = viewModel.buildQuickReminderMillis(tomorrowAtHour = 19))
                                        }
                                    },
                                    label = { Text("Tomorrow 7 PM") }
                                )
                                AssistChip(
                                    onClick = {
                                        val start = (userProfile?.preferredFreeTimeStartHour ?: 19L).toInt()
                                        val end = (userProfile?.preferredFreeTimeEndHour ?: 21L).toInt()
                                        viewModel.updateSaveDraft {
                                            it.copy(
                                                reminderAtMillis = ReminderScheduler.computeFreeTimeMillis(start, end),
                                                reminderRepeat = RepeatRule.FREE_TIME
                                            )
                                        }
                                    },
                                    label = { Text("Free Time") }
                                )
                                AssistChip(
                                    onClick = { showDatePicker = true },
                                    label = { Text("Pick Date") }
                                )
                                AssistChip(
                                    onClick = { showTimePicker = true },
                                    label = { Text("Pick Time") }
                                )
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            ) {
                                RepeatRule.entries.forEach { rule ->
                                    FilterChip(
                                        selected = draft.reminderRepeat == rule,
                                        onClick = {
                                            viewModel.updateSaveDraft { it.copy(reminderRepeat = rule) }
                                        },
                                        label = { Text(rule.label) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (draft.errorMessage != null) {
                Text(
                    text = draft.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Button(
                onClick = { viewModel.commitSaveDraft() },
                enabled = !draft.isSaving,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("commit_save_button")
            ) {
                if (draft.isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Text("Save Memory", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = draft.reminderAtMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val selected = pickerState.selectedDateMillis
                    if (selected != null) {
                        val oldCal = Calendar.getInstance().apply { timeInMillis = draft.reminderAtMillis }
                        val newCal = Calendar.getInstance().apply {
                            timeInMillis = selected
                            set(Calendar.HOUR_OF_DAY, oldCal.get(Calendar.HOUR_OF_DAY))
                            set(Calendar.MINUTE, oldCal.get(Calendar.MINUTE))
                        }
                        viewModel.updateSaveDraft { it.copy(reminderAtMillis = newCal.timeInMillis) }
                    }
                    showDatePicker = false
                }) { Text("Set Date") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }

    if (showTimePicker) {
        val currentCal = Calendar.getInstance().apply { timeInMillis = draft.reminderAtMillis }
        val timeState = rememberTimePickerState(
            initialHour = currentCal.get(Calendar.HOUR_OF_DAY),
            initialMinute = currentCal.get(Calendar.MINUTE)
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Choose Reminder Time") },
            text = { TimePicker(state = timeState) },
            confirmButton = {
                TextButton(onClick = {
                    val updated = Calendar.getInstance().apply {
                        timeInMillis = draft.reminderAtMillis
                        set(Calendar.HOUR_OF_DAY, timeState.hour)
                        set(Calendar.MINUTE, timeState.minute)
                        set(Calendar.SECOND, 0)
                    }
                    viewModel.updateSaveDraft { it.copy(reminderAtMillis = updated.timeInMillis) }
                    showTimePicker = false
                }) { Text("Set Time") }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text("Cancel") }
            }
        )
    }

    if (showVoiceFallbackDialog) {
        AlertDialog(
            onDismissRequest = { showVoiceFallbackDialog = false },
            title = { Text("Voice Command Save") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Speak or type what you want to save — AI will extract title, why, collection, and reminder.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = voiceFallbackInput,
                        onValueChange = { voiceFallbackInput = it },
                        placeholder = { Text("Save this Physics video under Education and remind me tomorrow") },
                        minLines = 2
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.parseVoiceCommand(voiceFallbackInput)
                        voiceFallbackInput = ""
                        showVoiceFallbackDialog = false
                    },
                    enabled = voiceFallbackInput.isNotBlank()
                ) { Text("Parse & Fill") }
            },
            dismissButton = {
                TextButton(onClick = { showVoiceFallbackDialog = false }) { Text("Cancel") }
            }
        )
    }
}
