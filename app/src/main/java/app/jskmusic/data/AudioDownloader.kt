package app.jskmusic.data

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Downloads streamed audio into [TrackCache] so it can be replayed offline.
 * Runs on its own small thread pool and de-duplicates in-flight work.
 */
class AudioDownloader(
    private val cache: TrackCache,
    private val settings: SettingsStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlight = ConcurrentHashMap.newKeySet<String>()

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /** Fire-and-forget prefetch: silently ignores failures. */
    fun prefetch(track: Track, url: String?) {
        if (!settings.current.offlineCache || url.isNullOrBlank()) return
        if (url.startsWith("file:")) return
        if (cache.isCached(track.id) || !inFlight.add(track.id)) return

        cache.markDownloading(track.id, true)
        scope.launch {
            runCatching { download(track.id, url) }
                .onFailure { Log.w(TAG, "Prefetch failed for ${track.id}", it) }
            cache.markDownloading(track.id, false)
            inFlight.remove(track.id)
            cache.refresh()
            cache.trimToLimit()
        }
    }

    /** Blocks until the file is on disk. Returns the file on success. */
    suspend fun downloadNow(track: Track, url: String): File? = withContext(Dispatchers.IO) {
        runCatching { download(track.id, url) }.getOrNull()
    }

    private fun download(trackId: String, url: String): File? {
        val target = cache.destinationFor(trackId, url)
        if (target.exists() && target.length() > 0) return target

        val request = Request.Builder().url(url).build()
        return client.newCall(request).execute().use { response ->
            val body = response.body
            if (!response.isSuccessful || body == null) {
                null
            } else {
                val temp = File(target.parentFile, "${target.name}.part")
                body.byteStream().use { input ->
                    temp.outputStream().use { output -> input.copyTo(output, DEFAULT_BUFFER_SIZE) }
                }
                if (temp.length() <= 0) {
                    temp.delete()
                    null
                } else {
                    // Rename last so a half-finished download never looks cached.
                    if (temp.renameTo(target)) {
                        target
                    } else {
                        temp.delete()
                        null
                    }
                }
            }
        }
    }

    fun cancelAll() {
        inFlight.clear()
    }

    private companion object {
        const val TAG = "AudioDownloader"
    }
}
