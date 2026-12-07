package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class ContentType(val label: String) {
    LINK("Links"),
    IMAGE("Images"),
    VIDEO("Videos"),
    DOCUMENT("Documents"),
    AUDIO("Audio"),
    NOTE("Notes"),
    LOCATION("Locations");

    companion object {
        fun fromRaw(raw: String?): ContentType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: LINK
    }
}

enum class SubscriptionTier(val label: String, val storageQuotaMb: Int) {
    FREE("Free", 100),
    PLUS("Plus", 2048),
    PRO("Pro", 10240),
    FAMILY("Family", 51200);

    companion object {
        fun fromRaw(raw: String?): SubscriptionTier =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: FREE
    }
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark");

    companion object {
        fun fromRaw(raw: String?): ThemeMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: SYSTEM
    }
}

enum class RepeatRule(val label: String) {
    NONE("One-time"),
    DAILY("Daily"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly"),
    FREE_TIME("During free time");

    companion object {
        fun fromRaw(raw: String?): RepeatRule =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NONE
    }
}

enum class ReminderStatus(val label: String) {
    ACTIVE("Active"),
    COMPLETED("Completed"),
    SNOOZED("Snoozed");

    companion object {
        fun fromRaw(raw: String?): ReminderStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: ACTIVE
    }
}

enum class VaultItemKind(val label: String) {
    LOGIN("Website / App"),
    WIFI("Wi-Fi Network"),
    PERSONAL_INFO("Personal Info");

    companion object {
        fun fromRaw(raw: String?): VaultItemKind =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: LOGIN
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String? = null,
    val subscriptionTier: String = SubscriptionTier.FREE.name,
    val preferredFreeTimeStartHour: Long = 19L,
    val preferredFreeTimeEndHour: Long = 21L,
    val notificationsEnabled: Boolean = true,
    val themeMode: String = ThemeMode.SYSTEM.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SavedItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val description: String = "",
    val contentType: String = ContentType.LINK.name,
    val originalUrl: String? = null,
    val sourcePlatform: String = "Web",
    val thumbnailUrl: String? = null,
    val localFilePath: String? = null,
    val extractedText: String? = null,
    val collectionIds: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val favorite: Boolean = false,
    val openCount: Long = 0L,
    val lastOpenedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val resolvedType: ContentType get() = ContentType.fromRaw(contentType)
}

@Keep
@IgnoreExtraProperties
data class MemoryCollection(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val iconName: String = "folder",
    val colorHex: String = "#0F5C6E",
    val systemDefault: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MemoryReminder(
    @DocumentId val id: String = "",
    val userId: String = "",
    val savedItemId: String = "",
    val savedItemTitle: String = "",
    val whyText: String = "",
    val triggerAtMillis: Long = 0L,
    val timezoneId: String = "UTC",
    val repeatRule: String = RepeatRule.NONE.name,
    val status: String = ReminderStatus.ACTIVE.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val resolvedRepeat: RepeatRule get() = RepeatRule.fromRaw(repeatRule)
    val resolvedStatus: ReminderStatus get() = ReminderStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class SecureVaultItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val itemKind: String = VaultItemKind.LOGIN.name,
    val label: String = "",
    val encryptedPayload: String = "",
    val encryptionMetadata: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val resolvedKind: VaultItemKind get() = VaultItemKind.fromRaw(itemKind)
}

data class DecryptedVaultEntry(
    val id: String,
    val kind: VaultItemKind,
    val label: String,
    val usernameOrSsid: String,
    val secretValue: String,
    val url: String,
    val notes: String
)

enum class SortOrder(val label: String) {
    NEWEST("Newest first"),
    OLDEST("Oldest first"),
    TITLE_AZ("Title A–Z"),
    FAVORITES_FIRST("Favorites first")
}
