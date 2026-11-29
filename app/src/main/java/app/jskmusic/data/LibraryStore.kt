package app.jskmusic.data

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import java.io.File
import java.util.UUID

/**
 * On-device library. No accounts, no server: everything the user creates lives
 * in a single JSON file in the app's private storage.
 */
class LibraryStore(context: Context) {

    private val file = File(context.filesDir, "jsk_library.json")
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }

    @Volatile private var loaded = false

    private var liked: List<Track> = emptyList()
    private var recent: List<Track> = emptyList()
    private var playlists: List<UserPlaylist> = emptyList()

    @Synchronized
    private fun ensureLoaded() {
        if (loaded) return
        val snapshot = runCatching {
            if (file.exists()) json.decodeFromString<LibrarySnapshot>(file.readText()) else null
        }.getOrNull()
        liked = snapshot?.liked.orEmpty()
        recent = snapshot?.recent.orEmpty()
        playlists = snapshot?.playlists.orEmpty()
        loaded = true
    }

    @Synchronized
    private fun persist() {
        runCatching {
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(json.encodeToString(LibrarySnapshot(liked, recent, playlists)))
            tmp.renameTo(file)
        }
    }

    fun likedTracks(): List<Track> {
        ensureLoaded()
        return liked
    }

    fun isLiked(trackId: String): Boolean {
        ensureLoaded()
        return liked.any { it.id == trackId }
    }

    fun toggleLike(track: Track): Boolean {
        ensureLoaded()
        val nowLiked = if (liked.any { it.id == track.id }) {
            liked = liked.filterNot { it.id == track.id }
            false
        } else {
            liked = listOf(track.copy(streamUrl = null)) + liked
            true
        }
        persist()
        return nowLiked
    }

    fun recentTracks(): List<Track> {
        ensureLoaded()
        return recent
    }

    fun addRecent(track: Track) {
        ensureLoaded()
        recent = (listOf(track.copy(streamUrl = null)) + recent.filterNot { it.id == track.id }).take(60)
        persist()
    }

    fun playlists(): List<UserPlaylist> {
        ensureLoaded()
        return playlists
    }

    fun playlist(id: String): UserPlaylist? {
        ensureLoaded()
        return playlists.firstOrNull { it.id == id }
    }

    fun createPlaylist(name: String): UserPlaylist {
        ensureLoaded()
        val playlist = UserPlaylist(
            id = UUID.randomUUID().toString(),
            name = name.ifBlank { "My Playlist" }.trim(),
            createdAt = System.currentTimeMillis()
        )
        playlists = playlists + playlist
        persist()
        return playlist
    }

    fun renamePlaylist(id: String, name: String) {
        ensureLoaded()
        playlists = playlists.map { if (it.id == id) it.copy(name = name.trim()) else it }
        persist()
    }

    fun deletePlaylist(id: String) {
        ensureLoaded()
        playlists = playlists.filterNot { it.id == id }
        persist()
    }

    fun addToPlaylist(id: String, track: Track) {
        ensureLoaded()
        playlists = playlists.map { playlist ->
            if (playlist.id != id || playlist.tracks.any { it.id == track.id }) playlist
            else playlist.copy(tracks = playlist.tracks + track.copy(streamUrl = null))
        }
        persist()
    }

    fun removeFromPlaylist(id: String, trackId: String) {
        ensureLoaded()
        playlists = playlists.map { playlist ->
            if (playlist.id != id) playlist
            else playlist.copy(tracks = playlist.tracks.filterNot { it.id == trackId })
        }
        persist()
    }
}

@kotlinx.serialization.Serializable
private data class LibrarySnapshot(
    val liked: List<Track> = emptyList(),
    val recent: List<Track> = emptyList(),
    val playlists: List<UserPlaylist> = emptyList()
)
