package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiSearchMatch
import com.example.data.ai.MemoryAiService
import com.example.data.ai.SmartSuggestionResult
import com.example.data.ai.VoiceSaveParsedResult
import com.example.data.media.MediaStorageHelper
import com.example.data.metadata.ExtractedLinkMetadata
import com.example.data.metadata.LinkMetadataExtractor
import com.example.data.model.ContentType
import com.example.data.model.DecryptedVaultEntry
import com.example.data.model.MemoryCollection
import com.example.data.model.MemoryReminder
import com.example.data.model.ReminderStatus
import com.example.data.model.RepeatRule
import com.example.data.model.SavedItem
import com.example.data.model.SecureVaultItem
import com.example.data.model.SubscriptionTier
import com.example.data.model.ThemeMode
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.model.VaultItemKind
import com.example.data.repository.IkyaRepository
import com.example.reminders.ReminderScheduler
import com.example.security.VaultCryptoManager
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Calendar
import java.util.TimeZone

sealed interface AiSearchUiState {
    data object Idle : AiSearchUiState
    data object Loading : AiSearchUiState
    data class Results(val query: String, val matches: List<AiSearchMatch>) : AiSearchUiState
    data class Error(val message: String) : AiSearchUiState
}

data class SaveDraftState(
    val isOpen: Boolean = false,
    val title: String = "",
    val description: String = "",
    val contentType: ContentType = ContentType.LINK,
    val originalUrl: String = "",
    val sourcePlatform: String = "Web",
    val thumbnailUrl: String? = null,
    val localFilePath: String? = null,
    val extractedText: String? = null,
    val selectedCollectionIds: Set<String> = emptySet(),
    val tagsText: String = "",
    val reminderEnabled: Boolean = false,
    val reminderAtMillis: Long = System.currentTimeMillis() + 3_600_000L,
    val reminderRepeat: RepeatRule = RepeatRule.NONE,
    val isFetchingPreview: Boolean = false,
    val isAiSuggesting: Boolean = false,
    val isSaving: Boolean = false,
    val errorMessage: String? = null
)

data class SharedIncomingPayload(
    val text: String? = null,
    val mediaUri: Uri? = null,
    val mimeType: String? = null
)

class IkyaMainViewModel(
    private val repository: IkyaRepository,
    private val aiService: MemoryAiService,
    private val mediaHelper: MediaStorageHelper,
    val vaultCrypto: VaultCryptoManager,
    private val appContext: Context,
    private val currentUserId: String
) : ViewModel() {

    private companion object {
        const val TAG = "IkyaMainVM"
        const val STOP_TIMEOUT_MS = 5000L
    }

    private fun <T> Flow<T>.toUiState(label: String): StateFlow<UiState<T>> =
        map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing $label", rootError)
                emit(UiState.Error(rootError.localizedMessage ?: "Failed to load $label"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    val profileState: StateFlow<UiState<UserProfile?>> =
        repository.observeUserProfile(currentUserId).toUiState("profile")

    val itemsState: StateFlow<UiState<List<SavedItem>>> =
        repository.observeSavedItems(currentUserId).toUiState("saved items")

    val collectionsState: StateFlow<UiState<List<MemoryCollection>>> =
        repository.observeCollections(currentUserId).toUiState("collections")

    val remindersState: StateFlow<UiState<List<MemoryReminder>>> =
        repository.observeReminders(currentUserId).toUiState("reminders")

    val vaultItemsState: StateFlow<UiState<List<SecureVaultItem>>> =
        repository.observeVaultItems(currentUserId).toUiState("vault items")

    private val _saveDraft = MutableStateFlow(SaveDraftState())
    val saveDraft: StateFlow<SaveDraftState> = _saveDraft.asStateFlow()

    private val _aiSearchState = MutableStateFlow<AiSearchUiState>(AiSearchUiState.Idle)
    val aiSearchState: StateFlow<AiSearchUiState> = _aiSearchState.asStateFlow()

    private val _recentSearches = MutableStateFlow<List<String>>(emptyList())
    val recentSearches: StateFlow<List<String>> = _recentSearches.asStateFlow()

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    private val _usedStorageBytes = MutableStateFlow(0L)
    val usedStorageBytes: StateFlow<Long> = _usedStorageBytes.asStateFlow()

    private val _pendingOpenItemId = MutableStateFlow<String?>(null)
    val pendingOpenItemId: StateFlow<String?> = _pendingOpenItemId.asStateFlow()

    private val _voiceParseState = MutableStateFlow<UiState<VoiceSaveParsedResult>?>(null)
    val voiceParseState: StateFlow<UiState<VoiceSaveParsedResult>?> = _voiceParseState.asStateFlow()

    init {
        viewModelScope.launch {
            FirebaseAuth.getInstance().currentUser?.let { user ->
                repository.ensureUserBootstrapped(user)
            }
            refreshStorageUsage()
        }
    }

    fun clearFeedback() {
        _feedbackMessage.value = null
    }

    fun consumePendingOpenItemId() {
        _pendingOpenItemId.value = null
    }

    fun requestOpenItemFromNotification(itemId: String) {
        if (itemId.isNotBlank()) {
            _pendingOpenItemId.value = itemId
        }
    }

    fun refreshStorageUsage() {
        viewModelScope.launch(Dispatchers.IO) {
            _usedStorageBytes.value = mediaHelper.computeUsedStorageBytes()
        }
    }

    fun clearLocalMediaCache() {
        viewModelScope.launch(Dispatchers.IO) {
            mediaHelper.clearAllLocalMedia()
            _usedStorageBytes.value = mediaHelper.computeUsedStorageBytes()
            _feedbackMessage.value = "Local media cache cleared."
        }
    }

    fun openSaveSheet(initialType: ContentType = ContentType.LINK) {
        _saveDraft.value = SaveDraftState(
            isOpen = true,
            contentType = initialType,
            sourcePlatform = when (initialType) {
                ContentType.NOTE -> "Note"
                ContentType.IMAGE, ContentType.VIDEO, ContentType.DOCUMENT, ContentType.AUDIO -> "Device"
                ContentType.LOCATION -> "Google Maps"
                ContentType.LINK -> "Web"
            }
        )
    }

    fun closeSaveSheet() {
        _saveDraft.value = SaveDraftState(isOpen = false)
        _voiceParseState.value = null
    }

    fun updateSaveDraft(transform: (SaveDraftState) -> SaveDraftState) {
        _saveDraft.value = transform(_saveDraft.value)
    }

    fun handleIncomingShare(payload: SharedIncomingPayload) {
        _saveDraft.value = SaveDraftState(isOpen = true)
        if (payload.mediaUri != null) {
            val type = when {
                payload.mimeType?.startsWith("image/") == true -> ContentType.IMAGE
                payload.mimeType?.startsWith("video/") == true -> ContentType.VIDEO
                payload.mimeType?.startsWith("audio/") == true -> ContentType.AUDIO
                else -> ContentType.DOCUMENT
            }
            importMediaUri(payload.mediaUri, type)
        } else if (!payload.text.isNullOrBlank()) {
            val url = LinkMetadataExtractor.extractFirstUrl(payload.text)
            if (url != null) {
                _saveDraft.value = _saveDraft.value.copy(
                    originalUrl = url,
                    description = payload.text.replace(url, "").trim()
                )
                fetchLinkMetadata(url)
            } else {
                _saveDraft.value = _saveDraft.value.copy(
                    contentType = ContentType.NOTE,
                    sourcePlatform = "Note",
                    title = payload.text.lineSequence().firstOrNull()?.take(80) ?: "Shared Note",
                    description = payload.text
                )
            }
        }
    }

    fun fetchLinkMetadata(rawUrl: String) {
        if (rawUrl.isBlank()) return
        viewModelScope.launch {
            _saveDraft.value = _saveDraft.value.copy(isFetchingPreview = true, errorMessage = null)
            val meta: ExtractedLinkMetadata = LinkMetadataExtractor.fetchMetadata(rawUrl)
            val collections = (collectionsState.value as? UiState.Success)?.data.orEmpty()
            val matchedColId = collections.firstOrNull {
                it.name.equals(meta.suggestedCollectionName, ignoreCase = true)
            }?.id
            _saveDraft.value = _saveDraft.value.copy(
                isFetchingPreview = false,
                originalUrl = meta.normalizedUrl,
                title = _saveDraft.value.title.ifBlank { meta.title },
                description = _saveDraft.value.description.ifBlank { meta.description },
                thumbnailUrl = meta.thumbnailUrl,
                sourcePlatform = meta.sourcePlatform,
                contentType = meta.contentType,
                selectedCollectionIds = if (matchedColId != null) {
                    _saveDraft.value.selectedCollectionIds + matchedColId
                } else _saveDraft.value.selectedCollectionIds,
                tagsText = if (_saveDraft.value.tagsText.isBlank()) {
                    meta.suggestedTags.joinToString(", ")
                } else _saveDraft.value.tagsText
            )
        }
    }

    fun importMediaUri(uri: Uri, contentType: ContentType) {
        viewModelScope.launch {
            _saveDraft.value = _saveDraft.value.copy(isFetchingPreview = true, errorMessage = null)
            val fallbackExt = when (contentType) {
                ContentType.IMAGE -> "jpg"
                ContentType.VIDEO -> "mp4"
                ContentType.AUDIO -> "mp3"
                ContentType.DOCUMENT -> "pdf"
                else -> "bin"
            }
            val result = mediaHelper.copyUriToInternalStorage(uri, fallbackExt)
            result.onSuccess { stored ->
                val cleanName = stored.displayName.substringBeforeLast('.').replace('_', ' ').take(120)
                _saveDraft.value = _saveDraft.value.copy(
                    isFetchingPreview = false,
                    contentType = contentType,
                    sourcePlatform = "Device",
                    title = _saveDraft.value.title.ifBlank { cleanName.ifBlank { "Saved ${contentType.label}" } },
                    localFilePath = stored.relativePath,
                    thumbnailUrl = stored.thumbnailPath,
                    extractedText = stored.extractedText
                )
                refreshStorageUsage()
            }.onFailure { err ->
                _saveDraft.value = _saveDraft.value.copy(
                    isFetchingPreview = false,
                    errorMessage = err.localizedMessage ?: "Failed to attach selected file"
                )
            }
        }
    }

    fun runSmartSuggest() {
        val draft = _saveDraft.value
        val collections = (collectionsState.value as? UiState.Success)?.data.orEmpty()
        if (draft.title.isBlank() && draft.originalUrl.isBlank() && draft.description.isBlank()) {
            _saveDraft.value = draft.copy(errorMessage = "Enter a title, link, or note first for smart suggestions.")
            return
        }
        viewModelScope.launch {
            _saveDraft.value = _saveDraft.value.copy(isAiSuggesting = true, errorMessage = null)
            val colNames = collections.map { it.name }.ifEmpty { listOf("Personal", "Shopping", "Education") }
            val result = aiService.suggestMetadata(
                title = draft.title.ifBlank { draft.originalUrl },
                url = draft.originalUrl,
                platform = draft.sourcePlatform,
                currentWhy = draft.description,
                availableCollections = colNames
            )
            result.onSuccess { suggestion: SmartSuggestionResult ->
                val matchedCol = collections.firstOrNull {
                    it.name.equals(suggestion.collectionName, ignoreCase = true)
                }?.id
                _saveDraft.value = _saveDraft.value.copy(
                    isAiSuggesting = false,
                    contentType = if (draft.localFilePath != null) draft.contentType else suggestion.contentType,
                    selectedCollectionIds = if (matchedCol != null) {
                        _saveDraft.value.selectedCollectionIds + matchedCol
                    } else _saveDraft.value.selectedCollectionIds,
                    tagsText = suggestion.tags.joinToString(", "),
                    description = _saveDraft.value.description.ifBlank { suggestion.suggestedWhy }
                )
            }.onFailure { err ->
                // Deterministic fallback if AI unavailable/offline, while surfacing transparent status
                val (fallbackCol, fallbackTags) = LinkMetadataExtractor.inferDeterministicCollection(
                    draft.title,
                    draft.description,
                    draft.sourcePlatform,
                    draft.contentType
                )
                val matchedCol = collections.firstOrNull { it.name.equals(fallbackCol, ignoreCase = true) }?.id
                _saveDraft.value = _saveDraft.value.copy(
                    isAiSuggesting = false,
                    selectedCollectionIds = if (matchedCol != null) {
                        _saveDraft.value.selectedCollectionIds + matchedCol
                    } else _saveDraft.value.selectedCollectionIds,
                    tagsText = _saveDraft.value.tagsText.ifBlank { fallbackTags.joinToString(", ") },
                    errorMessage = "AI suggestion unavailable (${err.localizedMessage ?: "offline"}). Applied smart local tags."
                )
            }
        }
    }

    fun parseVoiceCommand(spokenText: String) {
        if (spokenText.isBlank()) return
        val collections = (collectionsState.value as? UiState.Success)?.data.orEmpty()
        viewModelScope.launch {
            _voiceParseState.value = UiState.Loading
            val colNames = collections.map { it.name }.ifEmpty { listOf("Personal", "Education", "Shopping") }
            val res = aiService.parseVoiceSaveCommand(spokenText, colNames)
            res.onSuccess { parsed ->
                _voiceParseState.value = UiState.Success(parsed)
                val matchedCol = collections.firstOrNull {
                    it.name.equals(parsed.collectionName, ignoreCase = true)
                }?.id
                val reminderMillis = parsed.reminderOffsetHours?.let { hours ->
                    System.currentTimeMillis() + hours * 3_600_000L
                }
                _saveDraft.value = _saveDraft.value.copy(
                    isOpen = true,
                    title = parsed.title,
                    description = parsed.whyDescription,
                    contentType = parsed.contentType,
                    sourcePlatform = if (parsed.contentType == ContentType.NOTE) "Voice Note" else "Voice Save",
                    selectedCollectionIds = matchedCol?.let { setOf(it) } ?: emptySet(),
                    tagsText = parsed.tags.joinToString(", "),
                    reminderEnabled = reminderMillis != null,
                    reminderAtMillis = reminderMillis ?: _saveDraft.value.reminderAtMillis
                )
            }.onFailure { err ->
                _voiceParseState.value = UiState.Error(err.localizedMessage ?: "Voice parsing failed")
                _saveDraft.value = _saveDraft.value.copy(
                    isOpen = true,
                    contentType = ContentType.NOTE,
                    sourcePlatform = "Voice Note",
                    title = spokenText.take(60),
                    description = spokenText
                )
            }
        }
    }

    fun commitSaveDraft() {
        val draft = _saveDraft.value
        val resolvedTitle = draft.title.trim().ifBlank {
            draft.originalUrl.trim().take(80).ifBlank {
                draft.description.trim().lineSequence().firstOrNull()?.take(80) ?: ""
            }
        }
        if (resolvedTitle.isBlank()) {
            _saveDraft.value = draft.copy(errorMessage = "Please add a link, file, note, or title.")
            return
        }

        viewModelScope.launch {
            _saveDraft.value = draft.copy(isSaving = true, errorMessage = null)
            val tags = draft.tagsText.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            val createResult = repository.createSavedItem(
                title = resolvedTitle,
                description = draft.description,
                contentType = draft.contentType,
                originalUrl = draft.originalUrl.ifBlank { null },
                sourcePlatform = draft.sourcePlatform,
                thumbnailUrl = draft.thumbnailUrl,
                localFilePath = draft.localFilePath,
                extractedText = draft.extractedText,
                collectionIds = draft.selectedCollectionIds.toList(),
                tags = tags
            )

            createResult.onSuccess { newItemId ->
                if (draft.reminderEnabled) {
                    val trigger = if (draft.reminderRepeat == RepeatRule.FREE_TIME) {
                        val profile = (profileState.value as? UiState.Success)?.data
                        ReminderScheduler.computeFreeTimeMillis(
                            freeStartHour = (profile?.preferredFreeTimeStartHour ?: 19L).toInt(),
                            freeEndHour = (profile?.preferredFreeTimeEndHour ?: 21L).toInt()
                        )
                    } else {
                        draft.reminderAtMillis
                    }
                    createAndScheduleReminder(
                        savedItemId = newItemId,
                        title = resolvedTitle,
                        whyText = draft.description,
                        triggerAtMillis = trigger,
                        repeatRule = draft.reminderRepeat
                    )
                }
                closeSaveSheet()
                _feedbackMessage.value = "Saved to your memory!"
            }.onFailure { err ->
                _saveDraft.value = _saveDraft.value.copy(
                    isSaving = false,
                    errorMessage = err.localizedMessage ?: "Failed to save item"
                )
            }
        }
    }

    fun updateSavedItem(
        itemId: String,
        title: String,
        description: String,
        contentType: ContentType,
        originalUrl: String?,
        sourcePlatform: String,
        collectionIds: List<String>,
        tags: List<String>
    ) {
        viewModelScope.launch {
            repository.updateSavedItem(
                itemId = itemId,
                title = title,
                description = description,
                contentType = contentType,
                originalUrl = originalUrl,
                sourcePlatform = sourcePlatform,
                collectionIds = collectionIds,
                tags = tags
            ).onSuccess {
                _feedbackMessage.value = "Memory updated."
            }.onFailure { err ->
                _feedbackMessage.value = err.localizedMessage ?: "Failed to update item"
            }
        }
    }

    fun toggleFavorite(item: SavedItem) {
        viewModelScope.launch {
            repository.toggleFavorite(item.id, !item.favorite)
                .onFailure { err ->
                    _feedbackMessage.value = err.localizedMessage ?: "Could not update favorite"
                }
        }
    }

    fun markItemOpened(itemId: String) {
        viewModelScope.launch {
            repository.markItemOpened(itemId)
        }
    }

    fun deleteItems(items: List<SavedItem>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            val ids = items.map { it.id }
            repository.deleteSavedItems(ids).onSuccess {
                items.forEach { item ->
                    mediaHelper.deleteFile(item.localFilePath)
                    if (item.thumbnailUrl != null && !item.thumbnailUrl.startsWith("http")) {
                        mediaHelper.deleteFile(item.thumbnailUrl)
                    }
                }
                refreshStorageUsage()
                _feedbackMessage.value = if (ids.size == 1) "Deleted saved item." else "Deleted ${ids.size} items."
            }.onFailure { err ->
                _feedbackMessage.value = err.localizedMessage ?: "Delete failed"
            }
        }
    }

    fun bulkFavorite(itemIds: List<String>, favorite: Boolean) {
        if (itemIds.isEmpty()) return
        viewModelScope.launch {
            repository.bulkSetFavorite(itemIds, favorite).onSuccess {
                _feedbackMessage.value = if (favorite) "Added to Favorites." else "Removed from Favorites."
            }.onFailure { err ->
                _feedbackMessage.value = err.localizedMessage ?: "Bulk update failed"
            }
        }
    }

    fun bulkMoveToCollection(itemIds: List<String>, collectionId: String) {
        if (itemIds.isEmpty()) return
        viewModelScope.launch {
            repository.bulkMoveToCollection(itemIds, collectionId).onSuccess {
                _feedbackMessage.value = "Added items to collection."
            }.onFailure { err ->
                _feedbackMessage.value = err.localizedMessage ?: "Could not move items"
            }
        }
    }

    fun createCollection(name: String, iconName: String, colorHex: String) {
        viewModelScope.launch {
            repository.createCollection(name, iconName, colorHex).onSuccess {
                _feedbackMessage.value = "Collection \"$name\" created."
            }.onFailure { err ->
                _feedbackMessage.value = err.localizedMessage ?: "Could not create collection"
            }
        }
    }

    fun renameCollection(collectionId: String, newName: String) {
        viewModelScope.launch {
            repository.renameCollection(collectionId, newName).onSuccess {
                _feedbackMessage.value = "Collection renamed."
            }.onFailure { err ->
                _feedbackMessage.value = err.localizedMessage ?: "Rename failed"
            }
        }
    }

    fun deleteCollection(collectionId: String) {
        viewModelScope.launch {
            repository.deleteCollection(collectionId).onSuccess {
                _feedbackMessage.value = "Collection removed."
            }.onFailure { err ->
                _feedbackMessage.value = err.localizedMessage ?: "Delete collection failed"
            }
        }
    }

    fun createAndScheduleReminder(
        savedItemId: String,
        title: String,
        whyText: String,
        triggerAtMillis: Long,
        repeatRule: RepeatRule
    ) {
        viewModelScope.launch {
            val tz = TimeZone.getDefault().id
            repository.createReminder(
                savedItemId = savedItemId,
                savedItemTitle = title,
                whyText = whyText,
                triggerAtMillis = triggerAtMillis,
                timezoneId = tz,
                repeatRule = repeatRule
            ).onSuccess { remId ->
                val reminder = MemoryReminder(
                    id = remId,
                    userId = currentUserId,
                    savedItemId = savedItemId,
                    savedItemTitle = title,
                    whyText = whyText,
                    triggerAtMillis = triggerAtMillis,
                    timezoneId = tz,
                    repeatRule = repeatRule.name,
                    status = ReminderStatus.ACTIVE.name
                )
                ReminderScheduler.scheduleReminder(appContext, reminder)
                _feedbackMessage.value = "Reminder scheduled!"
            }.onFailure { err ->
                _feedbackMessage.value = err.localizedMessage ?: "Failed to schedule reminder"
            }
        }
    }

    fun completeReminder(reminder: MemoryReminder) {
        viewModelScope.launch {
            repository.updateReminderStatus(reminder.id, ReminderStatus.COMPLETED).onSuccess {
                ReminderScheduler.cancelReminder(appContext, reminder.id)
                _feedbackMessage.value = "Reminder completed."
            }
        }
    }

    fun snoozeReminder(reminder: MemoryReminder, delayMillis: Long) {
        viewModelScope.launch {
            val nextTime = maxOf(System.currentTimeMillis(), reminder.triggerAtMillis) + delayMillis
            repository.updateReminderStatus(reminder.id, ReminderStatus.SNOOZED, nextTime).onSuccess {
                ReminderScheduler.scheduleReminder(
                    appContext,
                    reminder.copy(triggerAtMillis = nextTime, status = ReminderStatus.SNOOZED.name)
                )
                _feedbackMessage.value = "Reminder snoozed."
            }
        }
    }

    fun deleteReminder(reminder: MemoryReminder) {
        viewModelScope.launch {
            repository.deleteReminder(reminder.id).onSuccess {
                ReminderScheduler.cancelReminder(appContext, reminder.id)
                _feedbackMessage.value = "Reminder deleted."
            }
        }
    }

    fun runAiSemanticSearch(query: String) {
        val clean = query.trim()
        if (clean.isEmpty()) return
        _recentSearches.value = (listOf(clean) + _recentSearches.value).distinct().take(6)

        val items = (itemsState.value as? UiState.Success)?.data.orEmpty()
        if (items.isEmpty()) {
            _aiSearchState.value = AiSearchUiState.Results(clean, emptyList())
            return
        }
        val collections = (collectionsState.value as? UiState.Success)?.data.orEmpty()
        val colMap = collections.associate { it.id to it.name }

        viewModelScope.launch {
            _aiSearchState.value = AiSearchUiState.Loading
            val res = aiService.semanticSearch(clean, items, colMap)
            res.onSuccess { matches ->
                _aiSearchState.value = AiSearchUiState.Results(clean, matches)
            }.onFailure { err ->
                _aiSearchState.value = AiSearchUiState.Error(
                    err.localizedMessage ?: "Smart AI search unavailable right now."
                )
            }
        }
    }

    fun clearAiSearch() {
        _aiSearchState.value = AiSearchUiState.Idle
    }

    fun recordRecentSearch(query: String) {
        val clean = query.trim()
        if (clean.length >= 2) {
            _recentSearches.value = (listOf(clean) + _recentSearches.value).distinct().take(6)
        }
    }

    fun updateProfilePreferences(
        displayName: String? = null,
        subscriptionTier: SubscriptionTier? = null,
        preferredFreeTimeStartHour: Int? = null,
        preferredFreeTimeEndHour: Int? = null,
        notificationsEnabled: Boolean? = null,
        themeMode: ThemeMode? = null
    ) {
        viewModelScope.launch {
            repository.updateUserPreferences(
                displayName = displayName,
                subscriptionTier = subscriptionTier,
                preferredFreeTimeStartHour = preferredFreeTimeStartHour,
                preferredFreeTimeEndHour = preferredFreeTimeEndHour,
                notificationsEnabled = notificationsEnabled,
                themeMode = themeMode
            ).onSuccess {
                _feedbackMessage.value = "Preferences updated."
            }.onFailure { err ->
                _feedbackMessage.value = err.localizedMessage ?: "Failed to update settings"
            }
        }
    }

    fun saveEncryptedVaultEntry(
        kind: VaultItemKind,
        label: String,
        usernameOrSsid: String,
        secretValue: String,
        url: String,
        notes: String
    ) {
        viewModelScope.launch {
            val json = JSONObject().apply {
                put("usernameOrSsid", usernameOrSsid.trim())
                put("secretValue", secretValue)
                put("url", url.trim())
                put("notes", notes.trim())
            }
            val encrypted = withContext(Dispatchers.Default) {
                vaultCrypto.encryptJson(json)
            }
            repository.createVaultItem(
                kind = kind,
                label = label,
                encryptedPayload = encrypted,
                encryptionMetadata = VaultCryptoManager.ENCRYPTION_METADATA_V1
            ).onSuccess {
                _feedbackMessage.value = "Encrypted and saved to Vault."
            }.onFailure { err ->
                _feedbackMessage.value = err.localizedMessage ?: "Failed to save vault entry"
            }
        }
    }

    fun decryptVaultItem(item: SecureVaultItem): DecryptedVaultEntry? {
        val json = vaultCrypto.decryptJson(item.encryptedPayload).getOrNull() ?: return null
        return DecryptedVaultEntry(
            id = item.id,
            kind = item.resolvedKind,
            label = item.label,
            usernameOrSsid = json.optString("usernameOrSsid"),
            secretValue = json.optString("secretValue"),
            url = json.optString("url"),
            notes = json.optString("notes")
        )
    }

    fun deleteVaultItem(id: String) {
        viewModelScope.launch {
            repository.deleteVaultItem(id).onSuccess {
                _feedbackMessage.value = "Vault entry deleted."
            }
        }
    }

    fun generateExportJson(): String {
        val profile = (profileState.value as? UiState.Success)?.data
        val items = (itemsState.value as? UiState.Success)?.data.orEmpty()
        val cols = (collectionsState.value as? UiState.Success)?.data.orEmpty()
        val rems = (remindersState.value as? UiState.Success)?.data.orEmpty()
        return repository.buildExportJson(profile, items, cols, rems)
    }

    fun deleteAccountData(onComplete: () -> Unit) {
        viewModelScope.launch {
            repository.deleteAllUserData().onSuccess {
                withContext(Dispatchers.IO) {
                    mediaHelper.clearAllLocalMedia()
                    vaultCrypto.clearPin()
                }
                onComplete()
            }.onFailure { err ->
                _feedbackMessage.value = err.localizedMessage ?: "Could not delete account data"
            }
        }
    }

    fun buildQuickReminderMillis(hoursFromNow: Int? = null, tomorrowAtHour: Int? = null): Long {
        if (hoursFromNow != null) {
            return System.currentTimeMillis() + hoursFromNow * 3_600_000L
        }
        val cal = Calendar.getInstance(TimeZone.getDefault()).apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, tomorrowAtHour ?: 19)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }
}
