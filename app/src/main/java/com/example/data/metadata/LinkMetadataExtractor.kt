package com.example.data.metadata

import com.example.data.model.ContentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.net.URI
import java.util.concurrent.TimeUnit

data class ExtractedLinkMetadata(
    val normalizedUrl: String,
    val title: String,
    val description: String,
    val thumbnailUrl: String?,
    val sourcePlatform: String,
    val contentType: ContentType,
    val suggestedCollectionName: String,
    val suggestedTags: List<String>
)

object LinkMetadataExtractor {

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    fun extractFirstUrl(text: String): String? {
        val regex = Regex("""https?://[^\s<>"{}|\\^`\[\]]+""", RegexOption.IGNORE_CASE)
        return regex.find(text)?.value?.trimEnd('.', ',', ')', ';')
    }

    fun detectPlatformAndType(urlOrText: String): Pair<String, ContentType> {
        val lower = urlOrText.lowercase()
        return when {
            "youtube.com" in lower || "youtu.be" in lower -> "YouTube" to ContentType.VIDEO
            "instagram.com" in lower -> "Instagram" to ContentType.LINK
            "amazon." in lower || "amzn." in lower -> "Amazon" to ContentType.LINK
            "flipkart.com" in lower -> "Flipkart" to ContentType.LINK
            "maps.google." in lower || "maps.app.goo.gl" in lower || "goo.gl/maps" in lower ->
                "Google Maps" to ContentType.LOCATION
            "spotify.com" in lower || "music.apple.com" in lower || "soundcloud.com" in lower ->
                "Music" to ContentType.AUDIO
            "twitter.com" in lower || "x.com" in lower -> "X" to ContentType.LINK
            "reddit.com" in lower -> "Reddit" to ContentType.LINK
            "github.com" in lower -> "GitHub" to ContentType.LINK
            else -> "Web" to ContentType.LINK
        }
    }

    fun inferDeterministicCollection(
        title: String,
        description: String,
        platform: String,
        contentType: ContentType
    ): Pair<String, List<String>> {
        val combined = "$title $description $platform".lowercase()
        return when {
            platform == "Amazon" || platform == "Flipkart" ||
                listOf("buy", "price", "laptop", "product", "order", "deal", "shoe", "watch").any { it in combined } ->
                "Shopping" to listOf("shopping", platform.lowercase())
            listOf("dress", "outfit", "fashion", "shirt", "style", "wear", "kurta", "saree").any { it in combined } ->
                "Fashion" to listOf("fashion", "style")
            listOf("physics", "math", "exam", "board", "lecture", "tutorial", "python", "course", "study", "revision").any { it in combined } ->
                "Education" to listOf("study", "learning")
            contentType == ContentType.AUDIO || listOf("song", "music", "playlist", "album", "track").any { it in combined } ->
                "Music" to listOf("music")
            listOf("startup", "business", "idea", "saas", "pitch", "revenue", "market").any { it in combined } ->
                "Business Ideas" to listOf("business", "ideas")
            listOf("recipe", "cook", "pasta", "cake", "restaurant", "food", "dinner").any { it in combined } ->
                "Recipes" to listOf("food", "recipes")
            contentType == ContentType.LOCATION || listOf("hotel", "trip", "travel", "flight", "beach", "cafe", "restaurant").any { it in combined } ->
                "Travel" to listOf("places", "travel")
            listOf("gift", "birthday", "anniversary", "present").any { it in combined } ->
                "Gift Ideas" to listOf("gifts")
            listOf("android", "code", "kotlin", "ai", "github", "tech", "software").any { it in combined } ->
                "Technology" to listOf("tech")
            platform == "YouTube" || platform == "Instagram" ->
                "Entertainment" to listOf(platform.lowercase())
            else -> "Personal" to emptyList()
        }
    }

    fun isSafePublicHttpUrl(rawUrl: String): Boolean {
        return runCatching {
            val uri = URI(rawUrl.trim())
            val scheme = uri.scheme?.lowercase() ?: return@runCatching false
            if (scheme != "http" && scheme != "https") return@runCatching false
            val host = uri.host?.lowercase() ?: return@runCatching false
            if (host == "localhost" || host.endsWith(".local") || host.endsWith(".internal")) {
                return@runCatching false
            }
            val addresses = InetAddress.getAllByName(host)
            addresses.none { addr ->
                addr.isAnyLocalAddress ||
                    addr.isLoopbackAddress ||
                    addr.isLinkLocalAddress ||
                    addr.isSiteLocalAddress ||
                    addr.isMulticastAddress
            }
        }.getOrDefault(false)
    }

    suspend fun fetchMetadata(rawUrl: String): ExtractedLinkMetadata = withContext(Dispatchers.IO) {
        val normalized = rawUrl.trim().let {
            if (it.startsWith("http://", true) || it.startsWith("https://", true)) it else "https://$it"
        }
        val (platform, contentType) = detectPlatformAndType(normalized)
        val fallbackHostTitle = runCatching { URI(normalized).host?.removePrefix("www.") ?: normalized }.getOrDefault(normalized)

        var fetchedTitle: String? = null
        var fetchedDesc: String? = null
        var fetchedThumb: String? = null

        if (isSafePublicHttpUrl(normalized)) {
            runCatching {
                val req = Request.Builder()
                    .url(normalized)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string()?.take(65_000).orEmpty()
                        fetchedTitle = extractMetaContent(body, "og:title")
                            ?: extractMetaContent(body, "twitter:title")
                            ?: extractHtmlTitle(body)
                        fetchedDesc = extractMetaContent(body, "og:description")
                            ?: extractMetaContent(body, "description")
                        fetchedThumb = extractMetaContent(body, "og:image")
                            ?: extractMetaContent(body, "twitter:image")
                    }
                }
            }
        }

        val finalTitle = fetchedTitle?.takeIf { it.isNotBlank() } ?: "$platform Save ($fallbackHostTitle)"
        val finalDesc = fetchedDesc?.takeIf { it.isNotBlank() } ?: ""
        val (collection, tags) = inferDeterministicCollection(finalTitle, finalDesc, platform, contentType)

        ExtractedLinkMetadata(
            normalizedUrl = normalized,
            title = finalTitle.take(200),
            description = finalDesc.take(500),
            thumbnailUrl = fetchedThumb?.takeIf { it.startsWith("http", ignoreCase = true) },
            sourcePlatform = platform,
            contentType = contentType,
            suggestedCollectionName = collection,
            suggestedTags = tags
        )
    }

    private fun extractHtmlTitle(html: String): String? {
        val match = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)
        return match?.groupValues?.getOrNull(1)?.let(::decodeHtmlEntities)?.trim()
    }

    private fun extractMetaContent(html: String, key: String): String? {
        val escaped = Regex.escape(key)
        val patterns = listOf(
            Regex("""<meta[^>]+(?:property|name)=["']$escaped["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE),
            Regex("""<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["']$escaped["']""", RegexOption.IGNORE_CASE)
        )
        for (pattern in patterns) {
            val found = pattern.find(html)?.groupValues?.getOrNull(1)
            if (!found.isNullOrBlank()) return decodeHtmlEntities(found).trim()
        }
        return null
    }

    private fun decodeHtmlEntities(input: String): String {
        return input
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
            .replace(Regex("\\s+"), " ")
    }
}
