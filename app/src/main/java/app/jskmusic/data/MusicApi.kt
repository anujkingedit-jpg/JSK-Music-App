package app.jskmusic.data

import android.util.Log
import app.jskmusic.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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
    private val settings: SettingsStore,
    private val cache: TrackCache,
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
        // `artists=1` asks the wrapper for the artist images on the album; the
        // parameter is ignored gracefully if an older build does not know it.
        val body = get("/api/albums", mapOf("id" to id, "artists" to "1"))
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

    /**
     * Everything the home screen needs, fetched concurrently. Individual
     * failures degrade to an empty shelf instead of blanking the whole page.
     */
    suspend fun homeFeed(): HomeFeed = coroutineScope {
        val trendingDeferred = async {
            runCatching { searchSongs("top hits 2025", limit = 20) }.getOrDefault(emptyList())
        }
        val albumsDeferred = async {
            runCatching { searchAlbums(HOME_ALBUM_QUERIES.random(), limit = 20) }.getOrDefault(emptyList())
        }
        val artistsDeferred = async {
            runCatching { searchArtists(HOME_ARTIST_QUERIES.random(), limit = 20) }.getOrDefault(emptyList())
        }
        val playlistsDeferred = async {
            runCatching { searchPlaylists("mood", limit = 20) }.getOrDefault(emptyList())
        }
        val shelvesDeferred = async {
            SHELF_QUERIES.map { (title, query) ->
                title to runCatching { searchSongs(query, limit = 12) }.getOrDefault(emptyList())
            }.toMap()
        }
        val languagesDeferred = async {
            LANGUAGE_QUERIES.map { (language, queries) ->
                language to runCatching { searchSongs(queries.random(), limit = 14) }.getOrDefault(emptyList())
            }.toMap()
        }

        HomeFeed(
            trending = trendingDeferred.await(),
            albums = albumsDeferred.await(),
            artists = artistsDeferred.await(),
            playlists = playlistsDeferred.await(),
            shelves = shelvesDeferred.await(),
            languages = languagesDeferred.await()
        )
    }

    /**
     * One song with its download URLs. `/api/songs?ids=` is a batch endpoint and
     * has been seen returning rows without `downloadUrl`; `/api/songs/{id}`
     * always carries them, so fall back to it rather than failing to play.
     */
    private suspend fun fetchSong(id: String): SongDto? {
        val batch = runCatching {
            val body = get("/api/songs", mapOf("ids" to id))
            json.decodeFromString<Envelope<List<SongDto>>>(body).data.orEmpty()
                .firstOrNull { it.id == id }
        }.getOrNull()
        if (batch?.downloadUrl?.isNotEmpty() == true) return batch

        return runCatching {
            val body = get("/api/songs/$id")
            json.decodeFromString<Envelope<SongDto>>(body).data
        }.getOrNull() ?: batch
    }

    suspend fun song(id: String): Track? {
        val body = get("/api/songs/$id")
        return json.decodeFromString<Envelope<SongDto>>(body).data?.toTrack()
    }

    /**
     * Autoplay radio: songs similar to [seedId], excluding tracks already heard
     * in this session so the queue keeps flowing instead of looping.
     */
    suspend fun radio(seedId: String, exclude: Set<String>, limit: Int = 15): List<Track> {
        // Suggestions alone are usually enough; if the API is thin, fall back to
        // the seed's album so the queue always grows.
        val suggestions = runCatching { suggestions(seedId, limit = limit + exclude.size) }
            .getOrDefault(emptyList())

        val pool = suggestions.ifEmpty {
            runCatching { song(seedId)?.albumId?.let { album(it).tracks }.orEmpty() }
                .getOrDefault(emptyList())
        }

        return pool
            .filterNot { it.id in exclude || it.id == seedId }
            .distinctBy { it.id }
            .take(limit)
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
        // A cached copy always wins: instant start, works with no connection.
        cache.localUri(track.id)?.let { return it }
        if (!track.streamUrl.isNullOrBlank()) return track.streamUrl

        streamLock.withLock {
            if (streamCache.containsKey(track.id)) return streamCache[track.id]
        }

        val resolved = runCatching {
            val dto = fetchSong(track.id)
            dto?.downloadUrl?.bestStream(settings.current.audioQuality.key)
        }.onFailure { Log.w(TAG, "resolveStream failed for ${track.id}", it) }.getOrNull()

        streamLock.withLock { streamCache[track.id] = resolved }
        return resolved
    }

    /** Several playable URLs at once — cheaper than one request per track. */
    suspend fun resolveStreams(tracks: List<Track>): Map<String, String> {
        val cached = tracks.mapNotNull { t -> cache.localUri(t.id)?.let { t.id to it } }.toMap()
        val known = cached + tracks.mapNotNull { t ->
            if (cached.containsKey(t.id)) null else t.streamUrl?.let { t.id to it }
        }
        val missing = tracks
            .filter { !cached.containsKey(it.id) && it.streamUrl.isNullOrBlank() }
            .map { it.id }
            .distinct()
        if (missing.isEmpty()) return known

        val preferred = settings.current.audioQuality.key
        val fetched: Map<String, String> = runCatching {
            missing.chunked(20).fold(emptyMap<String, String>()) { acc, chunk ->
                val body = get("/api/songs", mapOf("ids" to chunk.joinToString(",")))
                val dtos = json.decodeFromString<Envelope<List<SongDto>>>(body).data.orEmpty()
                val resolvedHere: Map<String, String> = dtos
                    .mapNotNull { dto: SongDto ->
                        dto.downloadUrl.bestStream(preferred)?.let { url: String -> dto.id to url }
                    }
                    .toMap()
                // Some catalog rows come back without `downloadUrl`; ask the
                // single-song endpoint before declaring the track unplayable.
                val stillMissing = chunk.filter { id: String -> !resolvedHere.containsKey(id) }
                val extra: Map<String, String> = stillMissing
                    .mapNotNull { id: String ->
                        fetchSong(id)?.downloadUrl?.bestStream(preferred)
                            ?.let { url: String -> id to url }
                    }
                    .toMap()
                acc + resolvedHere + extra
            }
        }.onFailure { Log.w(TAG, "resolveStreams failed", it) }.getOrDefault(emptyMap())

        streamLock.withLock {
            fetched.forEach { (id, url) -> streamCache[id] = url }
        }
        return known + fetched
    }

    private companion object {
        const val TAG = "MusicApi"

        val HOME_ALBUM_QUERIES = listOf("latest hindi albums", "top albums", "new releases")
        val HOME_ARTIST_QUERIES = listOf(
            "arijit singh", "shreya ghoshal", "diljit dosanjh",
            "pritam", "ed sheeran", "anirudh ravichander"
        )

        /** Home carousels: title to search query. */
        val SHELF_QUERIES = listOf(
            "Bollywood Hits" to "hindi hits",
            "Lo-Fi & Chill" to "lofi chill",
            "Punjabi Bangers" to "punjabi hits",
            "Romantic" to "romantic love songs",
            "Workout" to "workout gym energy",
            "Indie India" to "indie india",
            "90s Nostalgia" to "90s hindi songs",
            "Party Night" to "party dance hits"
        )

        /** Language tabs on the home screen. */
        val LANGUAGE_QUERIES = listOf(
            "Hindi" to listOf("hindi new songs", "hindi hits"),
            "Punjabi" to listOf("punjabi hits", "punjabi new songs"),
            "Tamil" to listOf("tamil hits", "tamil melody"),
            "Telugu" to listOf("telugu hits", "telugu melody"),
            "English" to listOf("english pop hits", "english top songs"),
            "Bhojpuri" to listOf("bhojpuri hits", "bhojpuri songs")
        )
    }
}

/**
 * The CDN occasionally hands back `http://` links. Cleartext is disabled in the
 * manifest, so such a URL fails deep inside the player with an opaque error;
 * upgrading to https here makes those songs simply work.
 */
internal fun String.asPlayableUrl(): String =
    if (startsWith("http://")) "https://" + removePrefix("http://") else this

class ApiException(val code: Int, message: String) : Exception(message)
