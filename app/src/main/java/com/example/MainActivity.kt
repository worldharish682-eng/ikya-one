package com.example

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.ai.MemoryAiService
import com.example.data.media.MediaStorageHelper
import com.example.data.model.SavedItem
import com.example.data.model.ThemeMode
import com.example.data.model.UiState
import com.example.data.repository.IkyaRepository
import com.example.reminders.ReminderReceiver
import com.example.security.VaultCryptoManager
import com.example.security.configureAppCheck
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOut
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MySavesScreen
import com.example.ui.screens.PasswordVaultScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.RemindersScreen
import com.example.ui.screens.SaveAnythingSheet
import com.example.ui.screens.SavedItemDetailScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.theme.IkyaOneTheme
import com.example.ui.viewmodel.IkyaMainViewModel
import com.example.ui.viewmodel.SharedIncomingPayload
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

private enum class IkyaTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    HOME("Home", Icons.Rounded.Home, Icons.Outlined.Home, "tab_home"),
    SAVES("My Saves", Icons.Rounded.Bookmark, Icons.Outlined.BookmarkBorder, "tab_saves"),
    SEARCH("Search", Icons.Rounded.Search, Icons.Outlined.Search, "tab_search"),
    REMINDERS("Reminders", Icons.Rounded.NotificationsActive, Icons.Outlined.Notifications, "tab_reminders"),
    PROFILE("Profile", Icons.Rounded.Person, Icons.Outlined.Person, "tab_profile")
}

class MainActivity : ComponentActivity() {

    private val incomingShareFlow = MutableStateFlow<SharedIncomingPayload?>(null)
    private val incomingNotificationItemFlow = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Mandatory Step 1: Configure App Check with launch intent before setContent or ViewModels
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        ReminderReceiver.ensureChannel(this)
        handleIntentPayload(intent)

        setContent {
            val incomingShare by incomingShareFlow.asStateFlow().collectAsStateWithLifecycle()
            val incomingNotifItemId by incomingNotificationItemFlow.asStateFlow().collectAsStateWithLifecycle()

            AppContent(
                incomingShare = incomingShare,
                onConsumeShare = { incomingShareFlow.value = null },
                incomingNotificationItemId = incomingNotifItemId,
                onConsumeNotificationItem = { incomingNotificationItemFlow.value = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntentPayload(intent)
    }

    private fun handleIntentPayload(intent: Intent?) {
        if (intent == null) return
        val notifItemId = intent.getStringExtra(ReminderReceiver.EXTRA_SAVED_ITEM_ID)
        if (!notifItemId.isNullOrBlank()) {
            incomingNotificationItemFlow.value = notifItemId
        }

        when (intent.action) {
            Intent.ACTION_SEND -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)
                val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                if (!text.isNullOrBlank() || uri != null) {
                    incomingShareFlow.value = SharedIncomingPayload(
                        text = text,
                        mediaUri = uri,
                        mimeType = intent.type
                    )
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris: ArrayList<Uri>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                val first = uris?.firstOrNull()
                if (first != null) {
                    incomingShareFlow.value = SharedIncomingPayload(
                        mediaUri = first,
                        mimeType = intent.type
                    )
                }
            }
        }
    }
}

@Composable
private fun AppContent(
    incomingShare: SharedIncomingPayload?,
    onConsumeShare: () -> Unit,
    incomingNotificationItemId: String?,
    onConsumeNotificationItem: () -> Unit
) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    if (currentUser == null) {
        IkyaOneTheme {
            AuthScreen(
                onAuthSuccess = { currentUser = Firebase.auth.currentUser }
            )
        }
    } else {
        val uid = currentUser!!.uid
        key(uid) {
            AuthenticatedIkyaShell(
                currentUserId = uid,
                incomingShare = incomingShare,
                onConsumeShare = onConsumeShare,
                incomingNotificationItemId = incomingNotificationItemId,
                onConsumeNotificationItem = onConsumeNotificationItem
            )
        }
    }
}

@Composable
private fun AuthenticatedIkyaShell(
    currentUserId: String,
    incomingShare: SharedIncomingPayload?,
    onConsumeShare: () -> Unit,
    incomingNotificationItemId: String?,
    onConsumeNotificationItem: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val mediaHelper = remember(context) { MediaStorageHelper(context) }

    val viewModel: IkyaMainViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                IkyaMainViewModel(
                    repository = IkyaRepository(db),
                    aiService = MemoryAiService(),
                    mediaHelper = MediaStorageHelper(app),
                    vaultCrypto = VaultCryptoManager(app),
                    appContext = app,
                    currentUserId = currentUserId
                )
            }
        }
    )

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val itemsState by viewModel.itemsState.collectAsStateWithLifecycle()
    val collectionsState by viewModel.collectionsState.collectAsStateWithLifecycle()
    val remindersState by viewModel.remindersState.collectAsStateWithLifecycle()
    val vaultItemsState by viewModel.vaultItemsState.collectAsStateWithLifecycle()
    val saveDraft by viewModel.saveDraft.collectAsStateWithLifecycle()
    val aiSearchState by viewModel.aiSearchState.collectAsStateWithLifecycle()
    val recentSearches by viewModel.recentSearches.collectAsStateWithLifecycle()
    val feedbackMessage by viewModel.feedbackMessage.collectAsStateWithLifecycle()
    val usedStorageBytes by viewModel.usedStorageBytes.collectAsStateWithLifecycle()
    val pendingOpenItemId by viewModel.pendingOpenItemId.collectAsStateWithLifecycle()

    val profile = (profileState as? UiState.Success)?.data
    val items = (itemsState as? UiState.Success)?.data.orEmpty()
    val collections = (collectionsState as? UiState.Success)?.data.orEmpty()
    val reminders = (remindersState as? UiState.Success)?.data.orEmpty()

    val themeMode = ThemeMode.fromRaw(profile?.themeMode)
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    var currentTab by remember { mutableStateOf(IkyaTab.HOME) }
    var activeCollectionFilter by remember { mutableStateOf<String?>(null) }
    var detailItemId by remember { mutableStateOf<String?>(null) }
    var showVaultScreen by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(feedbackMessage) {
        val msg = feedbackMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearFeedback()
        }
    }

    LaunchedEffect(incomingShare) {
        if (incomingShare != null) {
            viewModel.handleIncomingShare(incomingShare)
            onConsumeShare()
        }
    }

    LaunchedEffect(incomingNotificationItemId) {
        if (!incomingNotificationItemId.isNullOrBlank()) {
            viewModel.requestOpenItemFromNotification(incomingNotificationItemId)
            onConsumeNotificationItem()
        }
    }

    LaunchedEffect(pendingOpenItemId, items) {
        val targetId = pendingOpenItemId
        if (!targetId.isNullOrBlank() && items.any { it.id == targetId }) {
            detailItemId = targetId
            showVaultScreen = false
            viewModel.consumePendingOpenItemId()
        }
    }

    IkyaOneTheme(darkTheme = darkTheme) {
        val selectedItem: SavedItem? = detailItemId?.let { id -> items.firstOrNull { it.id == id } }

        when {
            showVaultScreen -> {
                PasswordVaultScreen(
                    vaultItemsState = vaultItemsState,
                    vaultCrypto = viewModel.vaultCrypto,
                    onDecryptItem = { viewModel.decryptVaultItem(it) },
                    onSaveEntry = { kind, label, userOrSsid, secret, url, notes ->
                        viewModel.saveEncryptedVaultEntry(kind, label, userOrSsid, secret, url, notes)
                    },
                    onDeleteEntry = { viewModel.deleteVaultItem(it) },
                    onBack = { showVaultScreen = false }
                )
            }
            selectedItem != null -> {
                BackHandler { detailItemId = null }
                SavedItemDetailScreen(
                    item = selectedItem,
                    allItems = items,
                    collections = collections,
                    reminders = reminders,
                    userProfile = profile,
                    mediaHelper = mediaHelper,
                    onBack = { detailItemId = null },
                    onMarkOpened = { viewModel.markItemOpened(it) },
                    onToggleFavorite = { viewModel.toggleFavorite(it) },
                    onUpdateItem = { id, title, desc, type, url, platform, colIds, tags ->
                        viewModel.updateSavedItem(id, title, desc, type, url, platform, colIds, tags)
                    },
                    onCreateReminder = { itemId, title, why, millis, repeat ->
                        viewModel.createAndScheduleReminder(itemId, title, why, millis, repeat)
                    },
                    onDeleteItem = { item ->
                        detailItemId = null
                        viewModel.deleteItems(listOf(item))
                    },
                    onOpenRelatedItem = { rel -> detailItemId = rel.id }
                )
            }
            else -> {
                if (currentTab != IkyaTab.HOME) {
                    BackHandler { currentTab = IkyaTab.HOME }
                }

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val useNavigationRail = maxWidth >= 600.dp

                    Scaffold(
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        contentWindowInsets = WindowInsets(0, 0, 0, 0),
                        bottomBar = {
                            if (!useNavigationRail) {
                                NavigationBar {
                                    IkyaTab.entries.forEach { tab ->
                                        val selected = currentTab == tab
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = { currentTab = tab },
                                            icon = {
                                                Icon(
                                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                    contentDescription = tab.label
                                                )
                                            },
                                            label = { Text(tab.label) },
                                            modifier = Modifier.testTag(tab.testTag)
                                        )
                                    }
                                }
                            }
                        }
                    ) { innerPadding ->
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            if (useNavigationRail) {
                                NavigationRail {
                                    IkyaTab.entries.forEach { tab ->
                                        val selected = currentTab == tab
                                        NavigationRailItem(
                                            selected = selected,
                                            onClick = { currentTab = tab },
                                            icon = {
                                                Icon(
                                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                    contentDescription = tab.label
                                                )
                                            },
                                            label = { Text(tab.label) },
                                            modifier = Modifier.testTag(tab.testTag)
                                        )
                                    }
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(top = 8.dp),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                Box(modifier = Modifier.widthIn(max = 840.dp).fillMaxSize()) {
                                    when (currentTab) {
                                        IkyaTab.HOME -> HomeScreen(
                                            profileState = profileState,
                                            itemsState = itemsState,
                                            collectionsState = collectionsState,
                                            remindersState = remindersState,
                                            mediaHelper = mediaHelper,
                                            onOpenSearch = { currentTab = IkyaTab.SEARCH },
                                            onOpenSaveAnything = { viewModel.openSaveSheet() },
                                            onVoiceCommandSubmit = { spoken -> viewModel.parseVoiceCommand(spoken) },
                                            onOpenItem = { detailItemId = it.id },
                                            onToggleFavorite = { viewModel.toggleFavorite(it) },
                                            onOpenCollection = { colId ->
                                                activeCollectionFilter = colId
                                                currentTab = IkyaTab.SAVES
                                            },
                                            onOpenRemindersTab = { currentTab = IkyaTab.REMINDERS },
                                            onOpenMySavesTab = { currentTab = IkyaTab.SAVES },
                                            onDeleteForgottenItem = { viewModel.deleteItems(listOf(it)) },
                                            onRemindForgottenItem = { treasure ->
                                                viewModel.createAndScheduleReminder(
                                                    savedItemId = treasure.id,
                                                    title = treasure.title,
                                                    whyText = treasure.description,
                                                    triggerAtMillis = viewModel.buildQuickReminderMillis(hoursFromNow = 3),
                                                    repeatRule = com.example.data.model.RepeatRule.NONE
                                                )
                                            }
                                        )

                                        IkyaTab.SAVES -> MySavesScreen(
                                            itemsState = itemsState,
                                            collectionsState = collectionsState,
                                            remindersState = remindersState,
                                            mediaHelper = mediaHelper,
                                            initialCollectionFilter = activeCollectionFilter,
                                            onClearCollectionFilter = { activeCollectionFilter = null },
                                            onOpenItem = { detailItemId = it.id },
                                            onToggleFavorite = { viewModel.toggleFavorite(it) },
                                            onBulkFavorite = { ids, fav -> viewModel.bulkFavorite(ids, fav) },
                                            onBulkMoveToCollection = { ids, colId ->
                                                viewModel.bulkMoveToCollection(ids, colId)
                                            },
                                            onDeleteItems = { viewModel.deleteItems(it) },
                                            onOpenSaveAnything = { viewModel.openSaveSheet() }
                                        )

                                        IkyaTab.SEARCH -> SearchScreen(
                                            itemsState = itemsState,
                                            collectionsState = collectionsState,
                                            remindersState = remindersState,
                                            aiSearchState = aiSearchState,
                                            recentSearches = recentSearches,
                                            mediaHelper = mediaHelper,
                                            onRunAiSearch = { viewModel.runAiSemanticSearch(it) },
                                            onClearAiSearch = { viewModel.clearAiSearch() },
                                            onRecordRecentSearch = { viewModel.recordRecentSearch(it) },
                                            onOpenItem = { detailItemId = it.id },
                                            onToggleFavorite = { viewModel.toggleFavorite(it) }
                                        )

                                        IkyaTab.REMINDERS -> RemindersScreen(
                                            remindersState = remindersState,
                                            itemsState = itemsState,
                                            profileState = profileState,
                                            onOpenItem = { detailItemId = it.id },
                                            onCreateReminder = { itemId, title, why, millis, repeat ->
                                                viewModel.createAndScheduleReminder(itemId, title, why, millis, repeat)
                                            },
                                            onCompleteReminder = { viewModel.completeReminder(it) },
                                            onSnoozeReminder = { rem, delay -> viewModel.snoozeReminder(rem, delay) },
                                            onDeleteReminder = { viewModel.deleteReminder(it) }
                                        )

                                        IkyaTab.PROFILE -> ProfileScreen(
                                            profileState = profileState,
                                            itemsState = itemsState,
                                            collectionsState = collectionsState,
                                            usedStorageBytes = usedStorageBytes,
                                            onOpenPasswordVault = { showVaultScreen = true },
                                            onUpdatePreferences = { name, tier, start, end, notif, theme ->
                                                viewModel.updateProfilePreferences(name, tier, start, end, notif, theme)
                                            },
                                            onCreateCollection = { name, icon, hex ->
                                                viewModel.createCollection(name, icon, hex)
                                            },
                                            onRenameCollection = { id, name ->
                                                viewModel.renameCollection(id, name)
                                            },
                                            onDeleteCollection = { viewModel.deleteCollection(it) },
                                            onClearLocalCache = { viewModel.clearLocalMediaCache() },
                                            onGenerateExportJson = { viewModel.generateExportJson() },
                                            onSignOut = {
                                                signOut(credentialManager, scope)
                                            },
                                            onDeleteAccount = {
                                                viewModel.deleteAccountData {
                                                    signOut(credentialManager, scope)
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (saveDraft.isOpen) {
            SaveAnythingSheet(
                draft = saveDraft,
                collections = collections,
                userProfile = profile,
                viewModel = viewModel,
                onDismiss = { viewModel.closeSaveSheet() }
            )
        }
    }
}
