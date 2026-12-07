package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddAlarm
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.model.MemoryReminder
import com.example.data.model.ReminderStatus
import com.example.data.model.RepeatRule
import com.example.data.model.SavedItem
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.reminders.ReminderScheduler
import com.example.ui.components.EmptyStateView
import com.example.ui.components.formatDateTimeMillis
import java.util.Calendar

private enum class ReminderTab(val label: String) {
    TODAY("Today"),
    UPCOMING("Upcoming"),
    OVERDUE("Overdue"),
    SNOOZED("Snoozed"),
    COMPLETED("Completed")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemindersScreen(
    remindersState: UiState<List<MemoryReminder>>,
    itemsState: UiState<List<SavedItem>>,
    profileState: UiState<UserProfile?>,
    onOpenItem: (SavedItem) -> Unit,
    onCreateReminder: (String, String, String, Long, RepeatRule) -> Unit,
    onCompleteReminder: (MemoryReminder) -> Unit,
    onSnoozeReminder: (MemoryReminder, Long) -> Unit,
    onDeleteReminder: (MemoryReminder) -> Unit
) {
    val context = LocalContext.current
    val reminders = (remindersState as? UiState.Success)?.data.orEmpty()
    val items = (itemsState as? UiState.Success)?.data.orEmpty()
    val profile = (profileState as? UiState.Success)?.data

    var activeTab by remember { mutableStateOf(ReminderTab.TODAY) }
    var showCreateDialog by remember { mutableStateOf(false) }

    var hasNotifPermission by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted
    }

    val now = System.currentTimeMillis()
    val endOfToday = remember(now) {
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
        }.timeInMillis
    }

    val filtered = remember(reminders, activeTab, now, endOfToday) {
        when (activeTab) {
            ReminderTab.TODAY -> reminders.filter {
                it.resolvedStatus == ReminderStatus.ACTIVE && it.triggerAtMillis in now..endOfToday
            }
            ReminderTab.UPCOMING -> reminders.filter {
                it.resolvedStatus == ReminderStatus.ACTIVE && it.triggerAtMillis > endOfToday
            }
            ReminderTab.OVERDUE -> reminders.filter {
                it.resolvedStatus == ReminderStatus.ACTIVE && it.triggerAtMillis < now
            }
            ReminderTab.SNOOZED -> reminders.filter {
                it.resolvedStatus == ReminderStatus.SNOOZED
            }
            ReminderTab.COMPLETED -> reminders.filter {
                it.resolvedStatus == ReminderStatus.COMPLETED
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Reminders", style = MaterialTheme.typography.headlineLarge)
                Button(
                    onClick = { showCreateDialog = true },
                    enabled = items.isNotEmpty(),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.AddAlarm, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("New")
                }
            }

            if (!hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Spacer(Modifier.height(10.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Text(
                            text = "Allow notifications so IKYA ONE can alert you when a memory is due.",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }) {
                            Text("Enable")
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                ReminderTab.entries.forEach { tab ->
                    FilterChip(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        label = { Text(tab.label) }
                    )
                }
            }
        }

        when {
            remindersState is UiState.Loading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            filtered.isEmpty() -> {
                EmptyStateView(
                    icon = Icons.Rounded.NotificationsActive,
                    title = "No ${activeTab.label.lowercase()} reminders",
                    subtitle = if (items.isEmpty()) {
                        "Save something first, then attach a reminder to revisit it at the right moment."
                    } else {
                        "Schedule a reminder on any saved item for today, tomorrow, or your free time."
                    },
                    actionLabel = if (items.isNotEmpty()) "Create Reminder" else null,
                    onAction = if (items.isNotEmpty()) { { showCreateDialog = true } } else null
                )
            }
            else -> {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(filtered, key = { it.id }) { rem ->
                        val linkedItem = items.firstOrNull { it.id == rem.savedItemId }
                        Card(
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .clickable {
                                    if (linkedItem != null) onOpenItem(linkedItem)
                                }
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer
                                    ) {
                                        Text(
                                            text = rem.resolvedRepeat.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                    Text(
                                        text = formatDateTimeMillis(rem.triggerAtMillis),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = rem.savedItemTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (rem.whyText.isNotBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = rem.whyText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Spacer(Modifier.height(10.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (rem.resolvedStatus != ReminderStatus.COMPLETED) {
                                        OutlinedButton(
                                            onClick = { onCompleteReminder(rem) },
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Icon(Icons.Rounded.CheckCircle, null, Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Done")
                                        }
                                        OutlinedButton(
                                            onClick = { onSnoozeReminder(rem, 3_600_000L) },
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Icon(Icons.Rounded.Snooze, null, Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("+1h")
                                        }
                                    }
                                    Spacer(Modifier.weight(1f))
                                    IconButton(onClick = { onDeleteReminder(rem) }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete reminder")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog && items.isNotEmpty()) {
        var selectedItem by remember { mutableStateOf(items.first()) }
        var showItemPicker by remember { mutableStateOf(false) }
        var triggerAt by remember { mutableStateOf(System.currentTimeMillis() + 3_600_000L) }
        var repeatRule by remember { mutableStateOf(RepeatRule.NONE) }
        var showDatePicker by remember { mutableStateOf(false) }
        var showTimePicker by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create Reminder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box {
                        OutlinedButton(
                            onClick = { showItemPicker = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(selectedItem.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        DropdownMenu(
                            expanded = showItemPicker,
                            onDismissRequest = { showItemPicker = false }
                        ) {
                            items.take(20).forEach { item ->
                                DropdownMenuItem(
                                    text = { Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    onClick = {
                                        selectedItem = item
                                        showItemPicker = false
                                    }
                                )
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(formatDateTimeMillis(triggerAt), style = MaterialTheme.typography.titleSmall)
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        AssistChip(
                            onClick = { triggerAt = System.currentTimeMillis() + 3_600_000L },
                            label = { Text("Today (+1h)") }
                        )
                        AssistChip(
                            onClick = { triggerAt = System.currentTimeMillis() + 86_400_000L },
                            label = { Text("Tomorrow") }
                        )
                        AssistChip(
                            onClick = {
                                val s = (profile?.preferredFreeTimeStartHour ?: 19L).toInt()
                                val e = (profile?.preferredFreeTimeEndHour ?: 21L).toInt()
                                triggerAt = ReminderScheduler.computeFreeTimeMillis(s, e)
                                repeatRule = RepeatRule.FREE_TIME
                            },
                            label = { Text("Free Time") }
                        )
                        AssistChip(
                            onClick = { showDatePicker = true },
                            label = { Text("Date") }
                        )
                        AssistChip(
                            onClick = { showTimePicker = true },
                            label = { Text("Time") }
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
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPermission) {
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    onCreateReminder(
                        selectedItem.id,
                        selectedItem.title,
                        selectedItem.description,
                        triggerAt,
                        repeatRule
                    )
                    showCreateDialog = false
                }) { Text("Schedule") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            }
        )

        if (showDatePicker) {
            val dateState = rememberDatePickerState(initialSelectedDateMillis = triggerAt)
            DatePickerDialog(
                onDismissRequest = { showDatePicker = false },
                confirmButton = {
                    TextButton(onClick = {
                        dateState.selectedDateMillis?.let { sel ->
                            val old = Calendar.getInstance().apply { timeInMillis = triggerAt }
                            val updated = Calendar.getInstance().apply {
                                timeInMillis = sel
                                set(Calendar.HOUR_OF_DAY, old.get(Calendar.HOUR_OF_DAY))
                                set(Calendar.MINUTE, old.get(Calendar.MINUTE))
                            }
                            triggerAt = updated.timeInMillis
                        }
                        showDatePicker = false
                    }) { Text("OK") }
                },
                dismissButton = {
                    TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
                }
            ) { DatePicker(state = dateState) }
        }

        if (showTimePicker) {
            val cal = Calendar.getInstance().apply { timeInMillis = triggerAt }
            val timeState = rememberTimePickerState(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
            AlertDialog(
                onDismissRequest = { showTimePicker = false },
                title = { Text("Select Time") },
                text = { TimePicker(state = timeState) },
                confirmButton = {
                    TextButton(onClick = {
                        val updated = Calendar.getInstance().apply {
                            timeInMillis = triggerAt
                            set(Calendar.HOUR_OF_DAY, timeState.hour)
                            set(Calendar.MINUTE, timeState.minute)
                        }
                        triggerAt = updated.timeInMillis
                        showTimePicker = false
                    }) { Text("OK") }
                },
                dismissButton = {
                    TextButton(onClick = { showTimePicker = false }) { Text("Cancel") }
                }
            )
        }
    }
}
