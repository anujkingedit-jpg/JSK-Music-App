package app.jskmusic.data

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Lyrics from LRCLIB — a free, open, key-less lyrics database that returns
 * both plain text and time-synced (LRC) lyrics.
 *
 * Matching is deliberately forgiving: exact track/artist first, then a fuzzy
 * search where the title has to line up, and finally a duration sanity check so
 * a same-named cover does not get attached to the wrong song.
 */
class LyricsApi(
    private val baseUrl: String = BASE
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; explicitNulls = false }

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    /** Returns timed lines when available, otherwise untimed ones. Null = no lyrics. */
    suspend fun find(title: String, artist: String, durationSec: Int): Lyrics? =
        withContext(Dispatchers.IO) {
            runCatching { search(title, artist, durationSec) }
                .onFailure { Log.w(TAG, "lyrics lookup failed", it) }
                .getOrNull()
        }

    /** Throwing round trip for the in-app connection check. */
    suspend fun probe(): Int = withContext(Dispatchers.IO) {
        json.decodeFromString<List<LrcEntry>>(fetch("$baseUrl/api/search?q=kesariya&limit=1")).size
    }

    private fun search(title: String, artist: String, durationSec: Int): Lyrics? {
        // 1. Exact match endpoint — cheap and accurate when it hits.
        val exact = buildString {
            append("$baseUrl/api/get?track_name=${title.enc()}")
            if (artist.isNotBlank()) append("&artist_name=${artist.enc()}")
            if (durationSec > 0) append("&duration=$durationSec")
        }
        runCatching { json.decodeFromString<LrcEntry>(fetch(exact)) }
            .getOrNull()
            ?.takeIf { it.isUsable() }
            ?.let { return it.toLyrics() }

        // 2. Fuzzy search — pick the best candidate that matches the title and
        //    is within 10 seconds of our duration (when we know it).
        val listUrl = "$baseUrl/api/search?q=${title.enc()}&limit=8"
        val candidates = runCatching { json.decodeFromString<List<LrcEntry>>(fetch(listUrl)) }
            .getOrDefault(emptyList())

        val wanted = normalise(title)
        return candidates
            .filter { it.isUsable() && normalise(it.trackName ?: it.name) == wanted }
            .minByOrNull { entry ->
                val theirs = entry.duration ?: 0.0
                if (durationSec > 0 && theirs > 0) kotlin.math.abs(theirs - durationSec) else 0.0
            }
            ?.takeIf { entry ->
                val theirs = entry.duration ?: 0.0
                // Reject a wildly different runtime (a remix, a live cut).
                durationSec <= 0 || theirs <= 0 || kotlin.math.abs(theirs - durationSec) < 10
            }
            ?.toLyrics()
    }

    private fun fetch(url: String): String {
        val request = Request.Builder().url(url).header("Accept", "application/json").build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw ApiException(response.code, "LRCLIB ${response.code}")
            return response.body?.string() ?: ""
        }
    }

    private fun normalise(text: String?): String = TextSanitizer.clean(text.orEmpty())
        .lowercase()
        .replace(Regex("\\(.*?\\)|\\[.*?]"), " ")
        .replace(Regex("[^a-z0-9\\u0900-\\u097F ]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun String.enc(): String = java.net.URLEncoder.encode(this, "UTF-8")

    private fun LrcEntry.toLyrics(): Lyrics {
        val synced = syncedLyrics
        if (!synced.isNullOrBlank()) {
            val lines = parseLrc(synced)
            if (lines.isNotEmpty()) return Lyrics(lines, synced = true)
        }
        val plain = plainLyrics.orEmpty().lines().map { it.trim() }
        return Lyrics(plain, synced = false)
    }

    private fun LrcEntry.isUsable(): Boolean =
        !plainLyrics.isNullOrBlank() || !syncedLyrics.isNullOrBlank()

    companion object {
        private const val TAG = "LyricsApi"
        const val BASE = "https://lrclib.net"

        /** Parses `[mm:ss.xx]` LRC into (timeMs, text), dropping blank lines. */
        fun parseLrc(raw: String): List<LyricLine> = raw.lines().mapNotNull { line ->
            val match = LRC_TIME.find(line) ?: return@mapNotNull null
            val minutes = match.groupValues[1].toLongOrNull() ?: return@mapNotNull null
            val seconds = match.groupValues[2].toLongOrNull() ?: return@mapNotNull null
            val fraction = match.groupValues[3]
            val millis = when (fraction.length) {
                0 -> 0L
                1 -> fraction.toLong() * 100
                2 -> fraction.toLong() * 10
                else -> fraction.take(3).toLong()
            }
            val text = TextSanitizer.clean(LRC_TIME.replace(line, "").trim())
            LyricLine(minutes * 60_000 + seconds * 1_000 + millis, text)
        }.filter { it.text.isNotBlank() }

        private val LRC_TIME = Regex("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]")
    }
}

/** One line of lyrics, optionally anchored to a playback position. */
data class LyricLine(val timeMs: Long, val text: String)

/** Lyrics for a track: synced when the source provides timings. */
data class Lyrics(
    val lines: List<String> = emptyList(),
    val synced: Boolean = false,
    val timed: List<LyricLine> = emptyList()
) {
    constructor(timedLines: List<LyricLine>, synced: Boolean) : this(
        lines = timedLines.map { it.text },
        synced = synced,
        timed = timedLines
    )
}

@Serializable
private data class LrcEntry(
    val id: Long = 0,
    val name: String? = null,
    val trackName: String? = null,
    val artistName: String? = null,
    val albumName: String? = null,
    val duration: Double? = null,
    val instrumental: Boolean = false,
    val plainLyrics: String? = null,
    val syncedLyrics: String? = null
)
