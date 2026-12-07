package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.model.MemoryCollection
import com.example.data.model.SavedItem
import com.example.data.model.SubscriptionTier
import com.example.data.model.ThemeMode
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.reminders.ReminderScheduler
import java.io.OutputStreamWriter

@Composable
fun ProfileScreen(
    profileState: UiState<UserProfile?>,
    itemsState: UiState<List<SavedItem>>,
    collectionsState: UiState<List<MemoryCollection>>,
    usedStorageBytes: Long,
    onOpenPasswordVault: () -> Unit,
    onUpdatePreferences: (
        displayName: String?,
        tier: SubscriptionTier?,
        freeStart: Int?,
        freeEnd: Int?,
        notificationsEnabled: Boolean?,
        themeMode: ThemeMode?
    ) -> Unit,
    onCreateCollection: (String, String, String) -> Unit,
    onRenameCollection: (String, String) -> Unit,
    onDeleteCollection: (String) -> Unit,
    onClearLocalCache: () -> Unit,
    onGenerateExportJson: () -> String,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit
) {
    val context = LocalContext.current
    val profile = (profileState as? UiState.Success)?.data
    val items = (itemsState as? UiState.Success)?.data.orEmpty()
    val collections = (collectionsState as? UiState.Success)?.data.orEmpty()

    var showEditNameDialog by remember { mutableStateOf(false) }
    var showCollectionsDialog by remember { mutableStateOf(false) }
    var showFreeTimeDialog by remember { mutableStateOf(false) }
    var showPlansDialog by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    var showHelpDialog by remember { mutableStateOf(false) }
    var showDeleteAccountConfirm by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            runCatching {
                val json = onGenerateExportJson()
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    OutputStreamWriter(out, Charsets.UTF_8).use { writer ->
                        writer.write(json)
                    }
                }
            }
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    val currentTier = SubscriptionTier.fromRaw(profile?.subscriptionTier)
    val currentTheme = ThemeMode.fromRaw(profile?.themeMode)
    val storageMb = String.format("%.2f MB", usedStorageBytes / (1024f * 1024f))

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Profile & Settings", style = MaterialTheme.typography.headlineLarge)
        }

        // User Card
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(54.dp)
                    ) {
                        val initial = profile?.displayName?.firstOrNull()?.uppercaseChar() ?: 'I'
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Text(
                                text = initial.toString(),
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = profile?.displayName ?: "IKYA Member",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = profile?.email.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(4.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = "${currentTier.label} Plan • ${items.size} memories",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    IconButton(onClick = { showEditNameDialog = true }) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Edit display name")
                    }
                }
            }
        }

        // Password Vault Featured Card
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .clickable(onClick = onOpenPasswordVault)
                    .testTag("open_password_vault_card")
            ) {
                Row(
                    modifier = Modifier.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Password Vault",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "Client-side AES-256 encrypted • Biometric & PIN lock",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        // Theme Selector
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Palette, contentDescription = null)
                        Spacer(Modifier.width(10.dp))
                        Text("Appearance", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = currentTheme == mode,
                                onClick = {
                                    onUpdatePreferences(null, null, null, null, null, mode)
                                },
                                label = { Text(mode.label) }
                            )
                        }
                    }
                }
            }
        }

        // Settings List Card
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    ProfileActionRow(
                        icon = Icons.Rounded.CreateNewFolder,
                        title = "Collections Manager",
                        subtitle = "${collections.size} collections",
                        onClick = { showCollectionsDialog = true }
                    )
                    HorizontalDivider()
                    ProfileActionRow(
                        icon = Icons.Rounded.Schedule,
                        title = "Preferred Free-Time Window",
                        subtitle = "${profile?.preferredFreeTimeStartHour ?: 19}:00 – ${profile?.preferredFreeTimeEndHour ?: 21}:00",
                        onClick = { showFreeTimeDialog = true }
                    )
                    HorizontalDivider()
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Icon(Icons.Rounded.Notifications, contentDescription = null)
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Reminder Notifications", style = MaterialTheme.typography.titleSmall)
                            Text("Tap to send a test alert", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                            ) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                val first = items.firstOrNull()
                                ReminderScheduler.sendTestNotification(
                                    context = context,
                                    itemId = first?.id.orEmpty(),
                                    title = first?.title ?: "Welcome Memory",
                                    why = first?.description.orEmpty().ifBlank { "Your reminders are ready!" }
                                )
                            }
                        }) { Text("Test") }
                        Switch(
                            checked = profile?.notificationsEnabled ?: true,
                            onCheckedChange = { enabled ->
                                onUpdatePreferences(null, null, null, null, enabled, null)
                            }
                        )
                    }
                    HorizontalDivider()
                    ProfileActionRow(
                        icon = Icons.Rounded.Storage,
                        title = "Storage Management",
                        subtitle = "$storageMb local media cache • ${currentTier.storageQuotaMb} MB plan limit (Tap to clear cache)",
                        onClick = onClearLocalCache
                    )
                    HorizontalDivider()
                    ProfileActionRow(
                        icon = Icons.Rounded.Download,
                        title = "Data Export (JSON)",
                        subtitle = "Export all saved items, collections & reminders",
                        onClick = { exportLauncher.launch("ikya_one_backup.json") }
                    )
                    HorizontalDivider()
                    ProfileActionRow(
                        icon = Icons.Rounded.WorkspacePremium,
                        title = "Subscription Plans",
                        subtitle = "Current: ${currentTier.label}",
                        onClick = { showPlansDialog = true }
                    )
                    HorizontalDivider()
                    ProfileActionRow(
                        icon = Icons.Rounded.Security,
                        title = "Privacy & Security",
                        subtitle = "Per-user isolation & zero-knowledge vault",
                        onClick = { showPrivacyDialog = true }
                    )
                    HorizontalDivider()
                    ProfileActionRow(
                        icon = Icons.AutoMirrored.Rounded.HelpOutline,
                        title = "Help & Support",
                        subtitle = "How Share-to-IKYA, Voice Save & Search work",
                        onClick = { showHelpDialog = true }
                    )
                }
            }
        }

        // Sign Out & Account Deletion
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    ProfileActionRow(
                        icon = Icons.AutoMirrored.Rounded.Logout,
                        title = "Sign Out",
                        subtitle = "Switch Google account cleanly",
                        onClick = onSignOut
                    )
                    HorizontalDivider()
                    ProfileActionRow(
                        icon = Icons.Rounded.DeleteForever,
                        title = "Delete Account & Cloud Data",
                        subtitle = "Permanently remove all saved memories and vault items",
                        isDestructive = true,
                        onClick = { showDeleteAccountConfirm = true }
                    )
                }
            }
        }
    }

    if (showEditNameDialog) {
        var nameInput by remember { mutableStateOf(profile?.displayName.orEmpty()) }
        AlertDialog(
            onDismissRequest = { showEditNameDialog = false },
            title = { Text("Edit Display Name") },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    singleLine = true,
                    label = { Text("Your name") }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onUpdatePreferences(nameInput, null, null, null, null, null)
                        showEditNameDialog = false
                    },
                    enabled = nameInput.isNotBlank()
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showEditNameDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showFreeTimeDialog) {
        var startHour by remember { mutableIntStateOf((profile?.preferredFreeTimeStartHour ?: 19L).toInt()) }
        var endHour by remember { mutableIntStateOf((profile?.preferredFreeTimeEndHour ?: 21L).toInt()) }
        AlertDialog(
            onDismissRequest = { showFreeTimeDialog = false },
            title = { Text("Preferred Free-Time Window") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Used when you choose \"Remind me during my free time\".", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = startHour == 19,
                            onClick = { startHour = 19; endHour = 21 },
                            label = { Text("7–9 PM") }
                        )
                        FilterChip(
                            selected = startHour == 8,
                            onClick = { startHour = 8; endHour = 10 },
                            label = { Text("8–10 AM") }
                        )
                        FilterChip(
                            selected = startHour == 21,
                            onClick = { startHour = 21; endHour = 23 },
                            label = { Text("9–11 PM") }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onUpdatePreferences(null, null, startHour, endHour, null, null)
                    showFreeTimeDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showFreeTimeDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showCollectionsDialog) {
        var newColName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCollectionsDialog = false },
            title = { Text("Manage Collections") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newColName,
                            onValueChange = { newColName = it },
                            placeholder = { Text("New collection…") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                onCreateCollection(newColName, "folder", "#0F5C6E")
                                newColName = ""
                            },
                            enabled = newColName.isNotBlank()
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Create collection")
                        }
                    }
                    collections.take(10).forEach { col ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(col.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            if (!col.systemDefault) {
                                IconButton(onClick = { onDeleteCollection(col.id) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete collection", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCollectionsDialog = false }) { Text("Done") }
            }
        )
    }

    if (showPlansDialog) {
        AlertDialog(
            onDismissRequest = { showPlansDialog = false },
            title = { Text("IKYA ONE Plans") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SubscriptionTier.entries.forEach { tier ->
                        val selected = tier == currentTier
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onUpdatePreferences(null, tier, null, null, null, null)
                                    showPlansDialog = false
                                }
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = "${tier.label} (${tier.storageQuotaMb} MB)",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = when (tier) {
                                        SubscriptionTier.FREE -> "Core saving, search, reminders & collections"
                                        SubscriptionTier.PLUS -> "Expanded storage, advanced filters & more reminders"
                                        SubscriptionTier.PRO -> "AI semantic search, smart categorization & Voice Save"
                                        SubscriptionTier.FAMILY -> "Shared collections & family memory spaces"
                                    },
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPlansDialog = false }) { Text("Close") }
            }
        )
    }

    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            title = { Text("Privacy & Security") },
            text = {
                Text(
                    "• All memories are isolated to your authenticated Google account.\n" +
                        "• Password Vault secrets are encrypted on-device with AES-256-GCM in Android Keystore.\n" +
                        "• Vault entries are never included in search results or sent to AI models."
                )
            },
            confirmButton = { TextButton(onClick = { showPrivacyDialog = false }) { Text("Got it") } }
        )
    }

    if (showHelpDialog) {
        AlertDialog(
            onDismissRequest = { showHelpDialog = false },
            title = { Text("Using IKYA ONE") },
            text = {
                Text(
                    "1. Share from Instagram, YouTube, Amazon, or Chrome → tap IKYA ONE to quick-save.\n" +
                        "2. Add a quick \"Why\" note so you always remember context.\n" +
                        "3. Use Search or Ask Memory AI months later to find anything instantly."
                )
            },
            confirmButton = { TextButton(onClick = { showHelpDialog = false }) { Text("Close") } }
        )
    }

    if (showDeleteAccountConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteAccountConfirm = false },
            title = { Text("Delete Account Data?") },
            text = { Text("This permanently deletes all saved memories, collections, reminders, and encrypted vault entries.") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteAccountConfirm = false
                    onDeleteAccount()
                }) {
                    Text("Delete Forever", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAccountConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ProfileActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isDestructive: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
