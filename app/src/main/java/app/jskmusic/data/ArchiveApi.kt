package app.jskmusic.data

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Internet Archive — public-domain and openly licensed audio.
 *
 * This is the cleanest legal footing of any source in the app: the Archive hosts
 * material that is out of copyright or explicitly licensed for reuse, and its
 * APIs are open with no key. It is a different kind of catalogue from the other
 * two (live jazz sets, 78rpm transfers, classical, radio archives), so it is
 * presented as its own shelf rather than blended into the mainstream feed.
 *
 * Flow:
 *  1. `advancedsearch.php` to find items (JSON, no key)
 *  2. `/metadata/{identifier}` to list that item's audio files
 *  3. stream the MP3 derivative directly
 *
 * **Parsing is deliberately manual.** Archive metadata is not strictly typed:
 * `creator` is a string for one item and an array for the next, durations are
 * strings, numbers or `"01:12:01"`, and half the catalogue has no audio files at
 * all. Strict data-class decoding throws on the first of those and takes the
 * whole screen down with it, so every field is read defensively instead.
 */
class ArchiveApi(
    private val baseUrl: String = DEFAULT_BASE
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val base = baseUrl.trimEnd('/').toHttpUrl()

    private suspend fun getJson(url: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            // Some networks route archive.org through a proxy that answers HTML
            // unless JSON is explicitly requested.
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw ApiException(response.code, "Archive ${response.code}")
            response.body?.string() ?: throw ApiException(0, "Empty Archive response")
        }
    }

    /**
     * Find tracks for a query.
     *
     * Ask for more items than needed: many hits are untitled uploads, stream-only
     * or have no MP3, so the first row is rarely a playable song. Expanding a few
     * in parallel keeps the shelf full without a slow serial walk.
     */
    suspend fun search(query: String, limit: Int = 15): List<Track> = runCatching {
        val cleaned = query.asArchiveQuery()
        if (cleaned.isBlank()) return emptyList()

        val q = "($cleaned) AND mediatype:(audio) AND collection:($COLLECTIONS)"
        val url = base.newBuilder()
            .addPathSegments("advancedsearch.php")
            .addQueryParameter("q", q)
            .addQueryParameter("fl[]", "identifier")
            .addQueryParameter("fl[]", "title")
            .addQueryParameter("fl[]", "creator")
            .addQueryParameter("rows", (limit * 3).coerceIn(12, 60).toString())
            .addQueryParameter("page", "1")
            .addQueryParameter("output", "json")
            .build()
            .toString()

        val docs = json.parseToJsonElement(getJson(url))
            .asResponseDocs()

        val expanded = coroutineScope {
            docs.map { doc -> async { runCatching { expand(doc) }.getOrDefault(emptyList()) } }
                .flatMap { it.await() }
        }
        expanded.distinctBy { it.id }.take(limit)
    }.onFailure { Log.w(TAG, "search failed for '$query'", it) }
        .getOrDefault(emptyList())

    /**
     * A minimal, *throwing* round trip used by the in-app connection check.
     * Unlike [search] it does not swallow failures, so the check can report the
     * real reason instead of "no results".
     */
    suspend fun probe(): Int {
        val url = base.newBuilder()
            .addPathSegments("advancedsearch.php")
            .addQueryParameter("q", "jazz AND mediatype:(audio) AND collection:($COLLECTIONS)")
            .addQueryParameter("fl[]", "identifier")
            .addQueryParameter("rows", "3")
            .addQueryParameter("output", "json")
            .build()
            .toString()
        return json.parseToJsonElement(getJson(url)).asResponseDocs().size
    }

    /** Curated shelves: each is a query that reliably returns real music. */
    suspend fun shelf(query: String, limit: Int = 20): List<Track> = search(query, limit)

    /** Turn one search hit into playable tracks by reading its file list. */
    private suspend fun expand(doc: JsonObject): List<Track> {
        val identifier = JsonText.primitive(doc["identifier"]) ?: return emptyList()
        if (identifier.isBlank()) return emptyList()

        val meta = runCatching {
            json.parseToJsonElement(getJson("$baseUrl/metadata/$identifier")).jsonObject
        }.getOrNull() ?: return emptyList()

        val metadata = meta["metadata"]?.let { runCatching { it.jsonObject }.getOrNull() }

        // Respect stream-only items instead of offering a download that 403s.
        val restricted = JsonText.bool(metadata?.get("access-restricted-item")) == true ||
            JsonText.strings(metadata?.get("collection"))
                .any { it.equals("stream_only", ignoreCase = true) }
        if (restricted) return emptyList()

        val files = meta["files"]?.let { runCatching { it.jsonArray }.getOrNull() }.orEmpty()

        val audio = files.mapNotNull { element ->
            val file = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
            val name = JsonText.primitive(file["name"]) ?: return@mapNotNull null
            val lower = name.lowercase()
            // Prefer MP3 derivatives: FLAC/WAV originals are enormous and the
            // player has no reason to pull 400 MB for one track. Items uploaded
            // without an extension are accepted when the format says MP3.
            val format = JsonText.primitive(file["format"])?.lowercase().orEmpty()
            val playable = lower.endsWith(".mp3") ||
                (!lower.contains('.') && format.contains("mp3"))
            if (!playable) return@mapNotNull null
            if (lower.startsWith("_") || lower.startsWith(".")) return@mapNotNull null
            if (lower.endsWith("_files.xml") || lower.contains("meta.xml")) return@mapNotNull null
            file
        }.take(MAX_TRACKS_PER_ITEM)

        val album = JsonText.string(metadata?.get("title"))
            ?: JsonText.string(doc["title"])
            ?: identifier
        val creator = JsonText.joined(metadata?.get("creator"))
            ?: JsonText.joined(doc["creator"])
            ?: "Internet Archive"
        val year = JsonText.string(metadata?.get("date"))?.take(4)?.takeIf { it.length == 4 }

        return audio.mapNotNull { file ->
            val name = JsonText.primitive(file["name"]) ?: return@mapNotNull null
            Track(
                id = "archive:$identifier/$name",
                title = TextSanitizer.clean(
                    JsonText.string(file["title"]) ?: name.substringBeforeLast('.')
                ).ifBlank { name.substringBeforeLast('.') },
                artists = TextSanitizer.clean(creator),
                album = TextSanitizer.clean(album),
                durationSec = parseLength(JsonText.string(file["length"])),
                imageUrl = "$baseUrl/services/img/$identifier",
                // Fire a rewrite: /download/ 302s to a data node, and going
                // straight to the canonical path avoids two extra round trips
                // on a phone connection.
                streamUrl = "$baseUrl/download/$identifier/${name.encodePath()}",
                shareUrl = "$baseUrl/details/$identifier",
                language = "English",
                year = year,
                source = MusicSource.ARCHIVE
            )
        }
    }

    /** Pulls `response.docs[]` out of a search payload, whatever else it holds. */
    private fun JsonElement.asResponseDocs(): List<JsonObject> = runCatching {
        jsonObject["response"]?.jsonObject?.get("docs")?.jsonArray
            ?.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
    }.getOrNull().orEmpty()

    /** Archive durations come as "01:12:01", "4320.93" or 4320. */
    private fun parseLength(raw: String?): Int {
        if (raw.isNullOrBlank()) return 0
        return if (raw.contains(":")) {
            raw.split(":").mapNotNull { it.trim().toIntOrNull() }
                .fold(0) { acc, part -> acc * 60 + part }
        } else {
            raw.toDoubleOrNull()?.toInt() ?: 0
        }
    }


    /** Archive's own query syntax chokes on quotes and operators. */
    private fun String.asArchiveQuery(): String =
        replace(Regex("[\"^~:()\\[\\]{}]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun String.encodePath(): String = replace(" ", "%20").replace("#", "%23")

    companion object {
        private const val TAG = "ArchiveApi"
        const val DEFAULT_BASE = "https://archive.org"
        private const val MAX_TRACKS_PER_ITEM = 10
        private const val USER_AGENT = "JSKMusic/1.0 (Android; +https://github.com/jagat764/JSK-Music-App)"

        /**
         * Collections that actually contain music. Deliberately excludes the
         * unmoderated `opensource_audio` dump, which is mostly silence tests and
         * stray uploads with no audio files at all.
         */
        const val COLLECTIONS = "audio_music OR etree OR netlabels OR 78rpm OR georgeblood"

        /** Shelves shown on the Archive screen: title to search query. */
        val SHELVES = listOf(
            "Jazz Archives" to "jazz",
            "Classical" to "classical piano",
            "Live Concerts" to "live concert",
            "Blues" to "blues guitar",
            "Folk" to "folk music",
            "Old-Time Radio" to "old time radio show"
        )
    }
}
