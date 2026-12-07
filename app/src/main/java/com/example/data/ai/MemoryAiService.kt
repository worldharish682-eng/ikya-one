package com.example.data.ai

import android.util.Log
import com.example.data.model.ContentType
import com.example.data.model.SavedItem
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "MemoryAiService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
)

data class SmartSuggestionResult(
    val contentType: ContentType,
    val collectionName: String,
    val tags: List<String>,
    val suggestedWhy: String
)

data class VoiceSaveParsedResult(
    val title: String,
    val whyDescription: String,
    val contentType: ContentType,
    val collectionName: String,
    val tags: List<String>,
    val reminderOffsetHours: Int?,
    val reminderNote: String
)

data class AiSearchMatch(
    val itemId: String,
    val reason: String
)

class MemoryAiService {

    private val suggestSchema = Schema.obj(
        properties = mapOf(
            "contentType" to Schema.enumeration(
                values = ContentType.entries.map { it.name },
                description = "Best matching content type"
            ),
            "collectionName" to Schema.string(description = "Best matching collection name"),
            "tags" to Schema.array(
                items = Schema.string(),
                description = "Up to 4 short lowercase search tags"
            ),
            "suggestedWhy" to Schema.string(description = "A concise 1-sentence reason someone might save this")
        )
    )

    private val voiceSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Short clear title for the memory item"),
            "whyDescription" to Schema.string(description = "Why the user saved this item"),
            "contentType" to Schema.enumeration(
                values = ContentType.entries.map { it.name },
                description = "Detected content type"
            ),
            "collectionName" to Schema.string(description = "Matching collection name"),
            "tags" to Schema.array(items = Schema.string(), description = "Up to 4 tags"),
            "reminderOffsetHours" to Schema.integer(
                description = "Hours from now for reminder if requested, or -1 if no reminder mentioned",
                nullable = true
            ),
            "reminderNote" to Schema.string(description = "Human readable reminder summary or empty string")
        )
    )

    private val searchSchema = Schema.obj(
        properties = mapOf(
            "matches" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "itemId" to Schema.string(description = "Matching saved item ID"),
                        "reason" to Schema.string(description = "Short 1-line explanation of why this matches")
                    )
                ),
                description = "Ranked matching items, most relevant first"
            )
        )
    )

    private fun createStructuredModel(
        modelName: String,
        level: ThinkingLevel,
        schema: Schema,
        maxTokens: Int = 4096
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            responseMimeType = "application/json"
            responseSchema = schema
            maxOutputTokens = maxTokens
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        }
    )

    private val primarySuggestModel by lazy {
        createStructuredModel("gemini-4-hydrogen", ThinkingLevel.LOW, suggestSchema)
    }
    private val fallbackSuggestModel by lazy {
        createStructuredModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, suggestSchema)
    }

    private val primaryVoiceModel by lazy {
        createStructuredModel("gemini-4-hydrogen", ThinkingLevel.LOW, voiceSchema)
    }
    private val fallbackVoiceModel by lazy {
        createStructuredModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, voiceSchema)
    }

    private val primarySearchModel by lazy {
        createStructuredModel("gemini-4-hydrogen", ThinkingLevel.LOW, searchSchema, maxTokens = 8192)
    }
    private val fallbackSearchModel by lazy {
        createStructuredModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, searchSchema, maxTokens = 8192)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun streamJsonWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        prompt: String
    ): String {
        val block: suspend (GenerativeModel) -> String = { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                chunk.text?.let { buffer.append(it) }
            }
            buffer.toString()
        }

        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary AI model timed out; failing over to flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary AI model hit transient error; failing over to flash-lite", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun suggestMetadata(
        title: String,
        url: String?,
        platform: String,
        currentWhy: String,
        availableCollections: List<String>
    ): Result<SmartSuggestionResult> {
        return try {
            val prompt = """
                You are categorizing a personal digital memory item for IKYA ONE.
                Title: $title
                URL: ${url.orEmpty()}
                Platform: $platform
                User's Remember-Why note: $currentWhy
                Available Collections: ${availableCollections.joinToString(", ")}

                Pick the best collectionName from the available collections list, suggest up to 4 short tags, pick the best contentType, and write a friendly 1-sentence suggestedWhy note if the user note is blank (or refine it concisely).
            """.trimIndent()

            val jsonStr = streamJsonWithFallback(primarySuggestModel, fallbackSuggestModel, prompt)
            require(jsonStr.isNotBlank()) { "AI returned an empty suggestion." }
            val json = JSONObject(jsonStr)
            val tagsArr = json.optJSONArray("tags")
            val tags = buildList {
                if (tagsArr != null) {
                    for (i in 0 until tagsArr.length()) {
                        tagsArr.optString(i).trim().takeIf { it.isNotEmpty() }?.let(::add)
                    }
                }
            }
            Result.success(
                SmartSuggestionResult(
                    contentType = ContentType.fromRaw(json.optString("contentType")),
                    collectionName = json.optString("collectionName", "Personal"),
                    tags = tags.take(4),
                    suggestedWhy = json.optString("suggestedWhy", "")
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Smart categorization failed", e)
            Result.failure(e)
        }
    }

    suspend fun parseVoiceSaveCommand(
        spokenText: String,
        availableCollections: List<String>
    ): Result<VoiceSaveParsedResult> {
        return try {
            val prompt = """
                Convert this spoken memory command into a structured saved item for IKYA ONE.
                Spoken text: "$spokenText"
                Available Collections: ${availableCollections.joinToString(", ")}

                Extract:
                - title: concise item title
                - whyDescription: why they want to remember it
                - contentType: LINK, IMAGE, VIDEO, DOCUMENT, AUDIO, NOTE, or LOCATION
                - collectionName: closest matching collection from the list
                - tags: up to 4 keywords
                - reminderOffsetHours: integer hours from now if a reminder was requested (e.g. tomorrow = 24, tonight = 4), or -1 if none
                - reminderNote: short description like "Tomorrow at 6 PM" or ""
            """.trimIndent()

            val jsonStr = streamJsonWithFallback(primaryVoiceModel, fallbackVoiceModel, prompt)
            require(jsonStr.isNotBlank()) { "AI returned an empty voice parse." }
            val json = JSONObject(jsonStr)
            val tagsArr = json.optJSONArray("tags")
            val tags = buildList {
                if (tagsArr != null) {
                    for (i in 0 until tagsArr.length()) {
                        tagsArr.optString(i).trim().takeIf { it.isNotEmpty() }?.let(::add)
                    }
                }
            }
            val rawHours = if (json.has("reminderOffsetHours") && !json.isNull("reminderOffsetHours")) {
                json.optInt("reminderOffsetHours", -1)
            } else -1

            Result.success(
                VoiceSaveParsedResult(
                    title = json.optString("title").ifBlank { spokenText.take(60) },
                    whyDescription = json.optString("whyDescription").ifBlank { spokenText },
                    contentType = ContentType.fromRaw(json.optString("contentType")),
                    collectionName = json.optString("collectionName", "Personal"),
                    tags = tags.take(4),
                    reminderOffsetHours = rawHours.takeIf { it > 0 },
                    reminderNote = json.optString("reminderNote", "")
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Voice save parsing failed", e)
            Result.failure(e)
        }
    }

    /**
     * Semantic search across non-vault saved items ONLY.
     * Password Vault items are strictly excluded from AI requests.
     */
    suspend fun semanticSearch(
        query: String,
        items: List<SavedItem>,
        collectionNamesById: Map<String, String>
    ): Result<List<AiSearchMatch>> {
        return try {
            val catalog = items.take(80).joinToString("\n") { item ->
                val cols = item.collectionIds.mapNotNull { collectionNamesById[it] }.joinToString(", ")
                "ID:${item.id} | Title:${item.title} | Why:${item.description} | Type:${item.contentType} | Platform:${item.sourcePlatform} | Collections:$cols | Tags:${item.tags.joinToString(",")} | Opened:${item.openCount}"
            }
            val prompt = """
                You are the semantic memory search engine for IKYA ONE.
                User Query: "$query"

                Saved Items Catalog:
                $catalog

                Return only items that genuinely match the user's intent, ranked best first, with a short 1-line reason referencing why they saved it or what it is.
            """.trimIndent()

            val jsonStr = streamJsonWithFallback(primarySearchModel, fallbackSearchModel, prompt)
            require(jsonStr.isNotBlank()) { "AI returned an empty search response." }
            val json = JSONObject(jsonStr)
            val arr = json.optJSONArray("matches")
            val results = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("itemId").trim()
                        val reason = obj.optString("reason").trim()
                        if (id.isNotEmpty()) add(AiSearchMatch(id, reason))
                    }
                }
            }
            Result.success(results)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Semantic search failed", e)
            Result.failure(e)
        }
    }
}
