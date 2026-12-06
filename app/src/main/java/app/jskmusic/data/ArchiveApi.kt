package app.jskmusic.data

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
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
 */
class ArchiveApi(
    private val baseUrl: String = DEFAULT_BASE
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; explicitNulls = false }

    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val base = baseUrl.trimEnd('/').toHttpUrl()

    private suspend fun getJson(url: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("Accept", "application/json").build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw ApiException(response.code, "Archive ${response.code}")
            response.body?.string() ?: throw ApiException(0, "Empty Archive response")
        }
    }

    /**
     * Find tracks for a query. Each result is one *item*, expanded to the audio
     * files inside it, because one item can hold a whole concert or album.
     */
    suspend fun search(query: String, limit: Int = 15): List<Track> = runCatching {
        val q = "(${query.encodeQuery()}) AND mediatype:(audio) AND collection:(audio_music OR etree OR audio_bookspoetry OR opensource_audio)"
        val url = base.newBuilder()
            .addPathSegments("advancedsearch.php")
            .addQueryParameter("q", q)
            .addQueryParameter("fl[]", "identifier")
            .addQueryParameter("fl[]", "title")
            .addQueryParameter("fl[]", "creator")
            .addQueryParameter("rows", limit.toString())
            .addQueryParameter("page", "1")
            .addQueryParameter("output", "json")
            .build()
            .toString()

        val docs = json.decodeFromString<SearchResponse>(getJson(url)).response?.docs.orEmpty()
        docs.mapNotNull { doc -> runCatching { expand(doc) }.getOrNull() }
            .filter { it.isNotEmpty() }
            .flatten()
            .distinctBy { it.id }
            .take(limit)
    }.onFailure { Log.w(TAG, "search failed", it) }.getOrDefault(emptyList())

    /** Curated shelves: each is a query that reliably returns real music. */
    suspend fun shelf(query: String, limit: Int = 20): List<Track> = search(query, limit)

    /** Turn one search hit into playable tracks by reading its file list. */
    private suspend fun expand(doc: SearchDoc): List<Track> {
        val meta = runCatching {
            json.decodeFromString<MetadataResponse>(getJson("$baseUrl/metadata/${doc.identifier}"))
        }.getOrNull() ?: return emptyList()

        // Some items are streaming-only. Respect that instead of offering a
        // download that will 403.
        if (meta.metadata?.accessRestricted == "true") return emptyList()

        val audioFiles = meta.files.orEmpty()
            .filter { file ->
                val name = file.name.lowercase()
                // Prefer MP3 derivatives: FLAC/WAV originals are enormous, and the
                // player has no reason to pull 400 MB for one track.
                name.endsWith(".mp3") && !name.startsWith("_") && file.name !in SKIP_FILES
            }
            .take(MAX_TRACKS_PER_ITEM)

        return audioFiles.mapNotNull { file ->
            val url = "$baseUrl/download/${doc.identifier}/${file.name.encodePath()}"
            Track(
                id = "archive:${doc.identifier}/${file.name}",
                title = TextSanitizer.clean(file.title ?: file.name.removeSuffix(".mp3")),
                artists = TextSanitizer.clean(doc.creator ?: meta.metadata?.creator ?: "Internet Archive"),
                album = TextSanitizer.clean(doc.title ?: meta.metadata?.title ?: "Internet Archive"),
                durationSec = parseLength(file.length),
                imageUrl = "$baseUrl/services/img/${doc.identifier}",
                streamUrl = url,
                shareUrl = "$baseUrl/details/${doc.identifier}",
                language = "English",
                year = meta.metadata?.date?.take(4),
                source = MusicSource.ARCHIVE
            )
        }
    }

    /** Archive durations come as "01:12:01" or "4320.93". Handle both. */
    private fun parseLength(raw: String?): Int {
        if (raw.isNullOrBlank()) return 0
        return if (raw.contains(":")) {
            raw.split(":").mapNotNull { it.toIntOrNull() }
                .fold(0) { acc, part -> acc * 60 + part }
        } else {
            raw.toDoubleOrNull()?.toInt() ?: 0
        }
    }

    private fun String.encodeQuery(): String =
        replace(Regex("([^A-Za-z0-9 ])"), " ").replace(Regex("\\s+"), " ").trim()

    private fun String.encodePath(): String = replace(" ", "%20").replace("#", "%23")

    companion object {
        private const val TAG = "ArchiveApi"
        const val DEFAULT_BASE = "https://archive.org"
        private const val MAX_TRACKS_PER_ITEM = 8

        /** Non-music files the Archive keeps alongside audio. */
        private val SKIP_FILES = setOf("files.xml", "meta.xml", "meta.sqlite")

        /** Shelves shown on the Archive screen: title to search query. */
        val SHELVES = listOf(
            "Jazz Archives" to "jazz",
            "Classical" to "classical piano",
            "Live Concerts" to "live concert",
            "Blues" to "blues",
            "Folk" to "folk music",
            "Radio Archive" to "old time radio music"
        )
    }
}

@Serializable
private data class SearchResponse(val response: SearchBody? = null)

@Serializable
private data class SearchBody(val docs: List<SearchDoc>? = null)

@Serializable
private data class SearchDoc(
    val identifier: String = "",
    val title: String? = null,
    val creator: String? = null
)

@Serializable
private data class MetadataResponse(
    val metadata: ArchiveMeta? = null,
    val files: List<ArchiveFile>? = null
)

@Serializable
private data class ArchiveMeta(
    val title: String? = null,
    val creator: String? = null,
    val date: String? = null,
    @kotlinx.serialization.SerialName("access-restricted-item") val accessRestricted: String? = null
)

@Serializable
private data class ArchiveFile(
    val name: String = "",
    val title: String? = null,
    val length: String? = null
)
