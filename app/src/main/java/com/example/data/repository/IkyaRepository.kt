package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.ContentType
import com.example.data.model.MemoryCollection
import com.example.data.model.MemoryReminder
import com.example.data.model.ReminderStatus
import com.example.data.model.RepeatRule
import com.example.data.model.SavedItem
import com.example.data.model.SecureVaultItem
import com.example.data.model.SubscriptionTier
import com.example.data.model.ThemeMode
import com.example.data.model.UserProfile
import com.example.data.model.VaultItemKind
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject

data class DefaultCollectionSeed(
    val id: String,
    val name: String,
    val iconName: String,
    val colorHex: String
)

val DEFAULT_COLLECTIONS = listOf(
    DefaultCollectionSeed("def_shopping", "Shopping", "shopping_bag", "#D96B38"),
    DefaultCollectionSeed("def_fashion", "Fashion", "checkroom", "#C2597E"),
    DefaultCollectionSeed("def_music", "Music", "music_note", "#6A5ACD"),
    DefaultCollectionSeed("def_education", "Education", "school", "#0F5C6E"),
    DefaultCollectionSeed("def_business", "Business Ideas", "lightbulb", "#D49B2A"),
    DefaultCollectionSeed("def_technology", "Technology", "devices", "#2B6CB0"),
    DefaultCollectionSeed("def_travel", "Travel", "flight", "#2E7D5B"),
    DefaultCollectionSeed("def_entertainment", "Entertainment", "movie", "#B84A62"),
    DefaultCollectionSeed("def_recipes", "Recipes", "restaurant", "#C96A2B"),
    DefaultCollectionSeed("def_gifts", "Gift Ideas", "card_giftcard", "#9B4DCA"),
    DefaultCollectionSeed("def_personal", "Personal", "person", "#4A6B82"),
    DefaultCollectionSeed("def_work", "Work", "work", "#3B526B"),
    DefaultCollectionSeed("def_other", "Other", "bookmark", "#6B7280")
)

class IkyaRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun <T> Flow<T>.handleStreamErrors(
        uid: String,
        operation: OperationType,
        path: String
    ): Flow<T> = catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, operation, path)
        }
        throw error
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch" }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { it.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .handleStreamErrors(uid, OperationType.GET, path)
        )
    }

    fun observeSavedItems(userId: String): Flow<List<SavedItem>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch" }
        val path = "users/$uid/saved_items"
        emitAll(
            db.collection("users").document(uid).collection("saved_items")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SavedItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.seconds ?: Long.MAX_VALUE }
                }
                .handleStreamErrors(uid, OperationType.LIST, path)
        )
    }

    fun observeCollections(userId: String): Flow<List<MemoryCollection>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch" }
        val path = "users/$uid/collections"
        emitAll(
            db.collection("users").document(uid).collection("collections")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        MemoryCollection::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(compareBy<MemoryCollection> { !it.systemDefault }.thenBy { it.name })
                }
                .handleStreamErrors(uid, OperationType.LIST, path)
        )
    }

    fun observeReminders(userId: String): Flow<List<MemoryReminder>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch" }
        val path = "users/$uid/reminders"
        emitAll(
            db.collection("users").document(uid).collection("reminders")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        MemoryReminder::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.triggerAtMillis }
                }
                .handleStreamErrors(uid, OperationType.LIST, path)
        )
    }

    fun observeVaultItems(userId: String): Flow<List<SecureVaultItem>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch" }
        val path = "users/$uid/vault_items"
        emitAll(
            db.collection("users").document(uid).collection("vault_items")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SecureVaultItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.label.lowercase() }
                }
                .handleStreamErrors(uid, OperationType.LIST, path)
        )
    }

    suspend fun ensureUserBootstrapped(user: FirebaseUser): Result<Unit> {
        val uid = user.uid
        val userDocPath = "users/$uid"
        return try {
            val userDocRef = db.collection("users").document(uid)
            val snapshot = userDocRef.get().await()
            if (!snapshot.exists()) {
                val displayName = user.displayName?.takeIf { it.isNotBlank() }?.take(80) ?: "IKYA Member"
                val email = user.email?.takeIf { it.length >= 3 }?.take(120) ?: "member@ikya.one"
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to displayName,
                    "email" to email,
                    "photoUrl" to user.photoUrl?.toString()?.take(500),
                    "subscriptionTier" to SubscriptionTier.FREE.name,
                    "preferredFreeTimeStartHour" to 19L,
                    "preferredFreeTimeEndHour" to 21L,
                    "notificationsEnabled" to true,
                    "themeMode" to ThemeMode.SYSTEM.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                userDocRef.set(payload).await()
            }

            val collectionsRef = userDocRef.collection("collections")
            val existingCollections = collectionsRef.limit(1).get().await()
            if (existingCollections.isEmpty) {
                val batch = db.batch()
                DEFAULT_COLLECTIONS.forEach { seed ->
                    val ref = collectionsRef.document(seed.id)
                    val colPayload = mapOf(
                        "userId" to uid,
                        "name" to seed.name,
                        "iconName" to seed.iconName,
                        "colorHex" to seed.colorHex,
                        "systemDefault" to true,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    batch.set(ref, colPayload)
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, userDocPath)
            Result.failure(e)
        }
    }

    suspend fun updateUserPreferences(
        displayName: String? = null,
        subscriptionTier: SubscriptionTier? = null,
        preferredFreeTimeStartHour: Int? = null,
        preferredFreeTimeEndHour: Int? = null,
        notificationsEnabled: Boolean? = null,
        themeMode: ThemeMode? = null
    ): Result<Unit> {
        var docPath = "users/unknown"
        return try {
            val uid = requireUserId()
            docPath = "users/$uid"
            val updates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            displayName?.trim()?.takeIf { it.isNotEmpty() }?.let {
                updates["displayName"] = it.take(80)
            }
            subscriptionTier?.let { updates["subscriptionTier"] = it.name }
            preferredFreeTimeStartHour?.let { updates["preferredFreeTimeStartHour"] = it.coerceIn(0, 23).toLong() }
            preferredFreeTimeEndHour?.let { updates["preferredFreeTimeEndHour"] = it.coerceIn(0, 23).toLong() }
            notificationsEnabled?.let { updates["notificationsEnabled"] = it }
            themeMode?.let { updates["themeMode"] = it.name }

            db.collection("users").document(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun createSavedItem(
        title: String,
        description: String,
        contentType: ContentType,
        originalUrl: String?,
        sourcePlatform: String,
        thumbnailUrl: String?,
        localFilePath: String?,
        extractedText: String?,
        collectionIds: List<String>,
        tags: List<String>,
        favorite: Boolean = false
    ): Result<String> {
        var docPath = "users/unknown/saved_items"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().ifEmpty { "Untitled Memory" }.take(200)
            val cleanDesc = description.trim().take(2000)
            val cleanPlatform = sourcePlatform.trim().ifEmpty { "Web" }.take(60)
            val docRef = db.collection("users").document(uid).collection("saved_items").document()
            docPath = docRef.path

            val payload = mapOf(
                "userId" to uid,
                "title" to cleanTitle,
                "description" to cleanDesc,
                "contentType" to contentType.name,
                "originalUrl" to originalUrl?.trim()?.takeIf { it.isNotEmpty() }?.take(2000),
                "sourcePlatform" to cleanPlatform,
                "thumbnailUrl" to thumbnailUrl?.trim()?.takeIf { it.isNotEmpty() }?.take(2000),
                "localFilePath" to localFilePath?.trim()?.takeIf { it.isNotEmpty() }?.take(500),
                "extractedText" to extractedText?.trim()?.takeIf { it.isNotEmpty() }?.take(5000),
                "collectionIds" to collectionIds.distinct().take(20),
                "tags" to tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(20),
                "favorite" to favorite,
                "openCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateSavedItem(
        itemId: String,
        title: String,
        description: String,
        contentType: ContentType,
        originalUrl: String?,
        sourcePlatform: String,
        collectionIds: List<String>,
        tags: List<String>
    ): Result<Unit> {
        var docPath = "users/unknown/saved_items/$itemId"
        return try {
            val uid = requireUserId()
            require(itemId.isNotBlank()) { "Item ID is required" }
            val docRef = db.collection("users").document(uid).collection("saved_items").document(itemId)
            docPath = docRef.path

            val updates = mutableMapOf<String, Any>(
                "title" to title.trim().ifEmpty { "Untitled Memory" }.take(200),
                "description" to description.trim().take(2000),
                "contentType" to contentType.name,
                "sourcePlatform" to sourcePlatform.trim().ifEmpty { "Web" }.take(60),
                "collectionIds" to collectionIds.distinct().take(20),
                "tags" to tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(20),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val cleanUrl = originalUrl?.trim()?.takeIf { it.isNotEmpty() }?.take(2000)
            if (cleanUrl != null) {
                updates["originalUrl"] = cleanUrl
            } else {
                updates["originalUrl"] = FieldValue.delete()
            }

            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleFavorite(itemId: String, favorite: Boolean): Result<Unit> {
        var docPath = "users/unknown/saved_items/$itemId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("saved_items").document(itemId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "favorite" to favorite,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun markItemOpened(itemId: String): Result<Unit> {
        var docPath = "users/unknown/saved_items/$itemId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("saved_items").document(itemId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "openCount" to FieldValue.increment(1L),
                    "lastOpenedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun bulkMoveToCollection(itemIds: List<String>, collectionId: String): Result<Unit> {
        var docPath = "users/unknown/saved_items"
        return try {
            val uid = requireUserId()
            docPath = "users/$uid/saved_items"
            val colRef = db.collection("users").document(uid).collection("saved_items")
            val batch = db.batch()
            itemIds.forEach { id ->
                batch.update(
                    colRef.document(id),
                    mapOf(
                        "collectionIds" to FieldValue.arrayUnion(collectionId),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun bulkSetFavorite(itemIds: List<String>, favorite: Boolean): Result<Unit> {
        var docPath = "users/unknown/saved_items"
        return try {
            val uid = requireUserId()
            docPath = "users/$uid/saved_items"
            val colRef = db.collection("users").document(uid).collection("saved_items")
            val batch = db.batch()
            itemIds.forEach { id ->
                batch.update(
                    colRef.document(id),
                    mapOf(
                        "favorite" to favorite,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteSavedItems(itemIds: List<String>): Result<Unit> {
        var docPath = "users/unknown/saved_items"
        return try {
            val uid = requireUserId()
            docPath = "users/$uid/saved_items"
            val userRef = db.collection("users").document(uid)
            val itemsRef = userRef.collection("saved_items")
            val remindersRef = userRef.collection("reminders")
            val batch = db.batch()
            itemIds.forEach { id ->
                batch.delete(itemsRef.document(id))
            }
            val linkedReminders = if (itemIds.size in 1..10) {
                remindersRef.whereIn("savedItemId", itemIds).get().await()
            } else null
            linkedReminders?.documents?.forEach { batch.delete(it.reference) }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun createCollection(
        name: String,
        iconName: String,
        colorHex: String
    ): Result<String> {
        var docPath = "users/unknown/collections"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(60)
            require(cleanName.isNotEmpty()) { "Collection name cannot be empty" }
            val docRef = db.collection("users").document(uid).collection("collections").document()
            docPath = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "name" to cleanName,
                    "iconName" to iconName.take(40),
                    "colorHex" to colorHex.take(16),
                    "systemDefault" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun renameCollection(collectionId: String, newName: String): Result<Unit> {
        var docPath = "users/unknown/collections/$collectionId"
        return try {
            val uid = requireUserId()
            val cleanName = newName.trim().take(60)
            require(cleanName.isNotEmpty()) { "Collection name cannot be empty" }
            val docRef = db.collection("users").document(uid).collection("collections").document(collectionId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "name" to cleanName,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteCollection(collectionId: String): Result<Unit> {
        var docPath = "users/unknown/collections/$collectionId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("collections").document(collectionId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun createReminder(
        savedItemId: String,
        savedItemTitle: String,
        whyText: String,
        triggerAtMillis: Long,
        timezoneId: String,
        repeatRule: RepeatRule
    ): Result<String> {
        var docPath = "users/unknown/reminders"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("reminders").document()
            docPath = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "savedItemId" to savedItemId,
                    "savedItemTitle" to savedItemTitle.trim().ifEmpty { "Saved Memory" }.take(200),
                    "whyText" to whyText.trim().take(500),
                    "triggerAtMillis" to triggerAtMillis.coerceAtLeast(1L),
                    "timezoneId" to timezoneId.take(64),
                    "repeatRule" to repeatRule.name,
                    "status" to ReminderStatus.ACTIVE.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateReminderStatus(
        reminderId: String,
        status: ReminderStatus,
        newTriggerAtMillis: Long? = null
    ): Result<Unit> {
        var docPath = "users/unknown/reminders/$reminderId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("reminders").document(reminderId)
            docPath = docRef.path
            val updates = mutableMapOf<String, Any>(
                "status" to status.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (newTriggerAtMillis != null) {
                updates["triggerAtMillis"] = newTriggerAtMillis.coerceAtLeast(1L)
            }
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteReminder(reminderId: String): Result<Unit> {
        var docPath = "users/unknown/reminders/$reminderId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("reminders").document(reminderId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun createVaultItem(
        kind: VaultItemKind,
        label: String,
        encryptedPayload: String,
        encryptionMetadata: String
    ): Result<String> {
        var docPath = "users/unknown/vault_items"
        return try {
            val uid = requireUserId()
            val cleanLabel = label.trim().take(120)
            require(cleanLabel.isNotEmpty()) { "Label is required" }
            val docRef = db.collection("users").document(uid).collection("vault_items").document()
            docPath = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "itemKind" to kind.name,
                    "label" to cleanLabel,
                    "encryptedPayload" to encryptedPayload.take(8000),
                    "encryptionMetadata" to encryptionMetadata.take(200),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteVaultItem(vaultItemId: String): Result<Unit> {
        var docPath = "users/unknown/vault_items/$vaultItemId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("vault_items").document(vaultItemId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    fun buildExportJson(
        profile: UserProfile?,
        items: List<SavedItem>,
        collections: List<MemoryCollection>,
        reminders: List<MemoryReminder>
    ): String {
        val root = JSONObject()
        root.put("exportedAt", System.currentTimeMillis())
        root.put("app", "IKYA ONE")
        profile?.let {
            root.put("profile", JSONObject().apply {
                put("displayName", it.displayName)
                put("email", it.email)
                put("subscriptionTier", it.subscriptionTier)
                put("preferredFreeTimeStartHour", it.preferredFreeTimeStartHour)
                put("preferredFreeTimeEndHour", it.preferredFreeTimeEndHour)
            })
        }
        root.put("collections", JSONArray().apply {
            collections.forEach { c ->
                put(JSONObject().apply {
                    put("id", c.id)
                    put("name", c.name)
                    put("iconName", c.iconName)
                    put("colorHex", c.colorHex)
                })
            }
        })
        root.put("savedItems", JSONArray().apply {
            items.forEach { item ->
                put(JSONObject().apply {
                    put("id", item.id)
                    put("title", item.title)
                    put("whyDescription", item.description)
                    put("contentType", item.contentType)
                    put("originalUrl", item.originalUrl)
                    put("sourcePlatform", item.sourcePlatform)
                    put("collectionIds", JSONArray(item.collectionIds))
                    put("tags", JSONArray(item.tags))
                    put("favorite", item.favorite)
                    put("openCount", item.openCount)
                    put("createdAtSeconds", item.createdAt?.seconds ?: 0L)
                })
            }
        })
        root.put("reminders", JSONArray().apply {
            reminders.forEach { rem ->
                put(JSONObject().apply {
                    put("id", rem.id)
                    put("savedItemId", rem.savedItemId)
                    put("savedItemTitle", rem.savedItemTitle)
                    put("whyText", rem.whyText)
                    put("triggerAtMillis", rem.triggerAtMillis)
                    put("timezoneId", rem.timezoneId)
                    put("repeatRule", rem.repeatRule)
                    put("status", rem.status)
                })
            }
        })
        return root.toString(2)
    }

    suspend fun deleteAllUserData(): Result<Unit> {
        var docPath = "users/unknown"
        return try {
            val uid = requireUserId()
            docPath = "users/$uid"
            val userRef = db.collection("users").document(uid)
            val subCollections = listOf("saved_items", "collections", "reminders", "vault_items")
            for (sub in subCollections) {
                val snap = userRef.collection(sub).get().await()
                val docs = snap.documents
                docs.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { batch.delete(it.reference) }
                    batch.commit().await()
                }
            }
            userRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
