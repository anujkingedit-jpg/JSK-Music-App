package app.jskmusic.ui.components

import android.content.Context
import android.util.Log
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.CachePolicy
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Shared Coil loader.
 *
 * The JioSaavn CDN is picky about direct image requests: some URLs answer 403
 * without a browser-ish User-Agent and a Referer, which is exactly why artwork
 * used to come out blank. This loader sends both, retries without the Referer if
 * that particular host rejects it, and keeps a disk cache so scrolling is smooth
 * and images still show up offline.
 */
object AppImageLoader {

    @Volatile private var instance: ImageLoader? = null

    fun get(context: Context): ImageLoader = instance ?: synchronized(this) {
        instance ?: build(context.applicationContext).also { instance = it }
    }

    private fun build(context: Context): ImageLoader {
        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .addInterceptor { chain ->
                val original = chain.request()
                val withHeaders = original.newBuilder()
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "image/avif,image/webp,image/*,*/*;q=0.8")
                    .header("Referer", REFERER)
                    .build()
                val response = chain.proceed(withHeaders)
                if (response.isSuccessful) {
                    response
                } else {
                    // Retry once without the Referer: a few CDN hosts reject it.
                    Log.d(TAG, "Retrying image without Referer (${response.code}) ${original.url}")
                    response.close()
                    chain.proceed(
                        original.newBuilder().header("User-Agent", USER_AGENT).build()
                    )
                }
            }
            .build()

        return ImageLoader.Builder(context)
            .okHttpClient(client)
            .crossfade(true)
            .respectCacheHeaders(true)
            .memoryCache {
                MemoryCache.Builder(context)
                    .maxSizePercent(0.2)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(context.cacheDir.resolve("image_cache"))
                    .maxSizeBytes(220L * 1024 * 1024)
                    .build()
            }
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .build()
    }

    private const val TAG = "AppImageLoader"

    /** Chrome on Android: some CDNs sniff this before serving artwork. */
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/122.0.0.0 Mobile Safari/537.36"

    private const val REFERER = "https://www.jiosaavn.com/"
}
