package app.jskmusic.data

import android.util.Log
import app.jskmusic.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.decodeFromString
import okhttp3.Cache
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Thin OkHttp client for the saavn API. Every endpoint is a plain GET, so this
 * stays small: build a URL, get a body, deserialize the envelope.
 *
 * Search results do not carry playable URLs, only the song/album/artist/playlist
 * endpoints do — see [resolveStream].
 */
class MusicApi(
    cacheDir: File,
    private val baseUrl: String = BuildConfig.API_BASE
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
    }

    private val client = OkHttpClient.Builder()
        .cache(Cache(File(cacheDir, "jsk_http"), 64L * 1024 * 1024))
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val base: HttpUrl = (baseUrl.trimEnd('/') + "/").toHttpUrl()

    private val streamCache = HashMap<String, String?>()
    private val streamLock = Mutex()

    private suspend fun get(path: String, params: Map<String, String> = emptyMap()): String =
        withContext(Dispatchers.IO) {
            val url = base.newBuilder().apply {
                path.trim('/').split('/').filter { it.isNotBlank() }.forEach { addPathSegment(it) }
                params.forEach { (k, v) -> addQueryParameter(k, v) }
            }.build()

            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw ApiException(response.code, "Request failed (${response.code})")
                }
                response.body?.string() ?: throw ApiException(0, "Empty response")
            }
        }

    /** Songs, albums, artists, playlists in one ranked result set. */
    suspend fun searchAll(query: String): SearchResults {
        if (query.isBlank()) return SearchResults()
        val body = get("/api/search", mapOf("query" to query))
        val dto = json.decodeFromString<Envelope<GlobalSearchDto>>(body).data ?: return SearchResults()
        return SearchResults(
            top = dto.topQuery?.results.orEmpty().map { it.toSummary() },
            tracks = dto.songs?.results.orEmpty().map { it.toTrack() },
            albums = dto.albums?.results.orEmpty().map { it.toSummary() },
            artists = dto.artists?.results.orEmpty().map { it.toSummary() },
            playlists = dto.playlists?.results.orEmpty().map { it.toSummary() }
        )
    }

    suspend fun searchSongs(query: String, page: Int = 0, limit: Int = 30): List<Track> {
        if (query.isBlank()) return emptyList()
        val body = get(
            "/api/search/songs",
            mapOf("query" to query, "page" to page.toString(), "limit" to limit.toString())
        )
        return json.decodeFromString<Envelope<PageDto<SongDto>>>(body).data?.results.orEmpty().map { it.toTrack() }
    }

    suspend fun searchAlbums(query: String, limit: Int = 20): List<AlbumSummary> {
        if (query.isBlank()) return emptyList()
        val body = get(
            "/api/search/albums",
            mapOf("query" to query, "page" to "0", "limit" to limit.toString())
        )
        return json.decodeFromString<Envelope<PageDto<AlbumDto>>>(body).data?.results.orEmpty().map { it.toSummary() }
    }

    suspend fun searchArtists(query: String, limit: Int = 20): List<ArtistSummary> {
        if (query.isBlank()) return emptyList()
        val body = get(
            "/api/search/artists",
            mapOf("query" to query, "page" to "0", "limit" to limit.toString())
        )
        return json.decodeFromString<Envelope<PageDto<ArtistDto>>>(body).data?.results.orEmpty().map { it.toSummary() }
    }

    suspend fun searchPlaylists(query: String, limit: Int = 20): List<PlaylistSummary> {
        if (query.isBlank()) return emptyList()
        val body = get(
            "/api/search/playlists",
            mapOf("query" to query, "page" to "0", "limit" to limit.toString())
        )
        return json.decodeFromString<Envelope<PageDto<PlaylistCardDto>>>(body).data?.results.orEmpty()
            .map { it.toSummary() }
    }

    suspend fun album(id: String): AlbumDetail {
        val body = get("/api/albums", mapOf("id" to id))
        val dto = json.decodeFromString<Envelope<AlbumDto>>(body).data
            ?: throw ApiException(404, "Album not found")
        return dto.toDetail()
    }

    suspend fun playlist(id: String): PlaylistDetail {
        val body = get("/api/playlists", mapOf("id" to id))
        val dto = json.decodeFromString<Envelope<PlaylistDto>>(body).data
            ?: throw ApiException(404, "Playlist not found")
        return dto.toDetail()
    }

    suspend fun artist(id: String): ArtistDetail {
        val body = get("/api/artists/$id")
        val dto = json.decodeFromString<Envelope<ArtistDto>>(body).data
            ?: throw ApiException(404, "Artist not found")
        return dto.toDetail()
    }

    suspend fun artistSongs(id: String, page: Int = 0): List<Track> {
        val body = get("/api/artists/$id/songs", mapOf("page" to page.toString()))
        return json.decodeFromString<Envelope<SongsPageDto>>(body)
            .data?.songs.orEmpty().map { it.toTrack() }
    }

    suspend fun artistAlbums(id: String, page: Int = 0): List<AlbumSummary> {
        val body = get("/api/artists/$id/albums", mapOf("page" to page.toString()))
        return json.decodeFromString<Envelope<AlbumsPageDto>>(body)
            .data?.albums.orEmpty().map { it.toSummary() }
    }

    suspend fun song(id: String): Track? {
        val body = get("/api/songs/$id")
        return json.decodeFromString<Envelope<SongDto>>(body).data?.toTrack()
    }

    suspend fun suggestions(id: String, limit: Int = 12): List<Track> {
        val body = get("/api/songs/$id/suggestions", mapOf("limit" to limit.toString()))
        return json.decodeFromString<Envelope<List<SongDto>>>(body).data.orEmpty().map { it.toTrack() }
    }

    /**
     * Returns a playable URL for a track, fetching song details when the track
     * came from a search result (those omit `downloadUrl`). Results are memoised
     * for the session because the CDN URLs are stable.
     */
    suspend fun resolveStream(track: Track): String? {
        if (!track.streamUrl.isNullOrBlank()) return track.streamUrl

        streamLock.withLock {
            if (streamCache.containsKey(track.id)) return streamCache[track.id]
        }

        val resolved = runCatching {
            val body = get("/api/songs", mapOf("ids" to track.id))
            json.decodeFromString<Envelope<List<SongDto>>>(body)
                .data.orEmpty()
                .firstOrNull { it.id == track.id }
                ?.downloadUrl
                ?.bestStream()
        }.onFailure { Log.w(TAG, "resolveStream failed for ${track.id}", it) }.getOrNull()

        streamLock.withLock { streamCache[track.id] = resolved }
        return resolved
    }

    /** Several playable URLs at once — cheaper than one request per track. */
    suspend fun resolveStreams(tracks: List<Track>): Map<String, String> {
        val known = tracks.mapNotNull { t -> t.streamUrl?.let { t.id to it } }.toMap()
        val missing = tracks.filter { it.streamUrl.isNullOrBlank() }.map { it.id }.distinct()
        if (missing.isEmpty()) return known

        val fetched = runCatching {
            missing.chunked(20).flatMap { chunk ->
                val body = get("/api/songs", mapOf("ids" to chunk.joinToString(",")))
                json.decodeFromString<Envelope<List<SongDto>>>(body).data.orEmpty()
                    .mapNotNull { dto -> dto.downloadUrl.bestStream()?.let { dto.id to it } }
            }.toMap()
        }.onFailure { Log.w(TAG, "resolveStreams failed", it) }.getOrDefault(emptyMap())

        streamLock.withLock {
            fetched.forEach { (id, url) -> streamCache[id] = url }
        }
        return known + fetched
    }

    private companion object {
        const val TAG = "MusicApi"
    }
}

class ApiException(val code: Int, message: String) : Exception(message)
