package app.jskmusic.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * Offline caching for streamed tracks.
 *
 * Audio is served from `<cache>/audio/<id>.<ext>` whenever the file exists, so a
 * track you have played once replays without touching the network. Downloads are
 * driven by the player (whatever it is about to play gets cached) and the whole
 * cache is trimmed to the limit chosen in Settings.
 */
class TrackCache(
    context: Context,
    private val settings: SettingsStore
) {
    private val root = File(context.filesDir, "audio_cache").apply { mkdirs() }

    private val _sizeBytes = MutableStateFlow(directorySize(root))
    val sizeBytes: StateFlow<Long> = _sizeBytes.asStateFlow()

    private val _cachedIds = MutableStateFlow(cachedIds())
    val cachedIds: StateFlow<Set<String>> = _cachedIds.asStateFlow()

    private val _downloading = MutableStateFlow<Set<String>>(emptySet())
    val downloading: StateFlow<Set<String>> = _downloading.asStateFlow()

    fun isCached(trackId: String): Boolean = fileFor(trackId) != null

    /** Local file URI (file://) for a cached track, if present. */
    fun localUri(trackId: String): String? = fileFor(trackId)?.toURI()?.toString()

    fun markDownloading(trackId: String, active: Boolean) {
        _downloading.value = if (active) _downloading.value + trackId else _downloading.value - trackId
    }

    /** Destination file for a new download; extension follows the CDN format. */
    fun destinationFor(trackId: String, sourceUrl: String): File {
        val ext = when {
            sourceUrl.contains(".mp4") -> "m4a"
            sourceUrl.contains(".m4a") -> "m4a"
            sourceUrl.contains(".mp3") -> "mp3"
            else -> "m4a"
        }
        return File(root, "${safeName(trackId)}.$ext")
    }

    fun refresh() {
        _cachedIds.value = cachedIds()
        _sizeBytes.value = directorySize(root)
    }

    fun totalBytes(): Long = directorySize(root)

    /** Deletes oldest files first until the cache fits inside the configured limit. */
    fun trimToLimit() {
        val limit = settings.current.cacheLimitMb.toLong() * 1024 * 1024
        if (limit <= 0) return
        if (directorySize(root) <= limit) {
            refresh()
            return
        }
        val files = root.listFiles()?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (file in files) {
            if (total <= limit) break
            val length = file.length()
            if (file.delete()) total -= length
        }
        refresh()
    }

    fun clear() {
        root.listFiles()?.forEach { it.delete() }
        refresh()
    }

    private fun fileFor(trackId: String): File? {
        val safe = safeName(trackId)
        return root.listFiles()?.firstOrNull { it.name.substringBeforeLast('.') == safe && it.length() > 0 }
    }

    private fun cachedIds(): Set<String> =
        root.listFiles()
            ?.filter { it.length() > 0 }
            ?.map { it.name.substringBeforeLast('.') }
            ?.toSet()
            .orEmpty()

    private fun safeName(id: String): String =
        id.replace(Regex("[^A-Za-z0-9_-]"), "_").take(80)

    private fun directorySize(dir: File): Long =
        dir.listFiles()?.sumOf { it.length() } ?: 0L

    private fun log(message: String, error: Throwable? = null) =
        Log.w("TrackCache", message, error)
}
