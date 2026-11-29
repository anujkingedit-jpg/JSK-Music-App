package app.jskmusic.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.jskmusic.data.AudioDownloader
import app.jskmusic.data.LibraryStore
import app.jskmusic.data.MusicApi
import app.jskmusic.data.SettingsStore
import app.jskmusic.data.Track
import app.jskmusic.data.TrackCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Single source of truth for playback. Connects to [PlaybackService] through a
 * MediaController, resolves playable URLs lazily (search results carry no audio
 * URL), and exposes a small immutable snapshot the Compose UI can observe.
 */
class PlayerController(
    private val context: Context,
    private val api: MusicApi,
    private val library: LibraryStore,
    private val settings: SettingsStore,
    private val cache: TrackCache,
    private val downloader: AudioDownloader
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var controller: MediaController? = null
    @Volatile private var building: Boolean = false

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    /** Tracks keyed by media id so the player's item list can be shown as songs. */
    private val tracksById = HashMap<String, Track>()

    @Volatile private var queuedTracks: List<Track> = emptyList()
    @Volatile private var currentIndex: Int = -1
    @Volatile private var playbackSpeed: Float = 1f

    private var resolveJob: Job? = null
    private var sleepJob: Job? = null
    private var radioJob: Job? = null

    /** Every song id heard this session — radio never repeats these. */
    private val heardIds = java.util.Collections.synchronizedSet(LinkedHashSet<String>())

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            syncState(player)
            if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) {
                player.currentMediaItem?.mediaId?.let { id ->
                    heardIds.add(id)
                    val seed = tracksById[id]
                    val session = controller
                    if (seed != null && session != null) maybeQueueRadio(session, seed)
                }
            }
        }
    }

    fun start() {
        if (controller != null || building) return
        building = true
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            runCatching { future.get() }.onSuccess { mediaController ->
                controller = mediaController
                mediaController.addListener(listener)
                syncState(mediaController)
            }.onFailure { Log.e(TAG, "Controller connection failed", it) }
            building = false
        }, ContextCompat.getMainExecutor(context))
    }

    fun release() {
        resolveJob?.cancel()
        sleepJob?.cancel()
        controller?.removeListener(listener)
        controller?.release()
        controller = null
    }

    // ---------------------------------------------------------------- commands

    fun playTracks(tracks: List<Track>, startIndex: Int = 0, shuffle: Boolean = false) {
        if (tracks.isEmpty()) return
        queuedTracks = tracks
        currentIndex = startIndex.coerceIn(0, tracks.lastIndex)
        heardIds.clear()
        heardIds.addAll(tracks.map { it.id })
        radioJob?.cancel()

        val c = controller
        if (c == null) {
            // The service connection is still being established; show the song
            // immediately and prepare as soon as the controller arrives.
            _state.value = _state.value.copy(
                current = tracks[currentIndex],
                currentIndex = currentIndex,
                queue = tracks,
                isPlaying = false,
                isLoading = true,
                shuffle = shuffle,
                error = null
            )
            start()
            scope.launch {
                val connected = awaitController()
                if (connected != null) {
                    connected.shuffleModeEnabled = shuffle
                    prepareQueue(connected, currentIndex)
                }
            }
            return
        }
        c.shuffleModeEnabled = shuffle
        prepareQueue(c, currentIndex)
    }

    fun play(track: Track) {
        val c = controller
        val existing = queuedTracks.indexOfFirst { it.id == track.id }
        if (existing >= 0 && c != null && existing < c.mediaItemCount) {
            currentIndex = existing
            c.seekToDefaultPosition(existing)
            if (c.playbackState == Player.STATE_IDLE) prepareQueue(c, existing)
            else c.play()
            return
        }
        playTracks(listOf(track))
    }

    fun togglePlayPause() {
        val c = controller ?: return
        when {
            c.playbackState == Player.STATE_IDLE -> prepareQueue(c, currentIndex.coerceAtLeast(0))
            c.isPlaying -> c.pause()
            else -> c.play()
        }
        syncState(c)
    }

    fun next() {
        controller?.seekToNextMediaItem()
    }

    fun previous() {
        val c = controller ?: return
        if (c.currentPosition > 3_000) c.seekTo(0) else c.seekToPreviousMediaItem()
    }

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs.coerceAtLeast(0))
        _state.value = _state.value.copy(positionMs = positionMs)
    }

    fun toggleShuffle() {
        val c = controller ?: return
        c.shuffleModeEnabled = !c.shuffleModeEnabled
        _state.value = _state.value.copy(shuffle = c.shuffleModeEnabled)
    }

    fun cycleRepeat() {
        val c = controller ?: return
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        _state.value = _state.value.copy(repeat = c.repeatMode)
    }

    /** Appends a song to the end of the active queue. */
    fun addToQueue(track: Track) {
        queuedTracks = queuedTracks + track
        _state.value = _state.value.copy(queue = queuedTracks)
        val c = controller ?: return
        scope.launch {
            val url = withContext(Dispatchers.IO) { api.resolveStream(track) } ?: return@launch
            tracksById[track.id] = track
            runCatching { c.addMediaItem(buildMediaItem(track, url)) }
        }
    }

    /** Queues a song to play right after the current one. */
    fun playNextInQueue(track: Track) {
        val c = controller ?: return
        val insertAt = (c.currentMediaItemIndex + 1).coerceAtLeast(0)
        queuedTracks = queuedTracks.toMutableList().apply {
            val index = (currentIndex + 1).coerceIn(0, size)
            add(index, track)
        }
        _state.value = _state.value.copy(queue = queuedTracks)
        scope.launch {
            val url = withContext(Dispatchers.IO) { api.resolveStream(track) } ?: return@launch
            tracksById[track.id] = track
            runCatching { c.addMediaItem(insertAt, buildMediaItem(track, url)) }
        }
    }

    /** 0.5x – 2x, applied to the active player and remembered for the next queue. */
    fun setSpeed(speed: Float) {
        playbackSpeed = speed.coerceIn(0.5f, 2f)
        controller?.setPlaybackSpeed(playbackSpeed)
        _state.value = _state.value.copy(speed = playbackSpeed)
    }

    /**
     * Start a "song radio": the seed first, then similar tracks that keep
     * flowing. This is the endless-play feature other apps gate behind premium.
     */
    fun startRadio(seed: Track) {
        playTracks(listOf(seed), 0)
        radioJob?.cancel()
        radioJob = scope.launch {
            val picks = withContext(Dispatchers.IO) { api.radio(seed.id, setOf(seed.id), 20) }
            if (picks.isEmpty()) return@launch
            val urls = withContext(Dispatchers.IO) { api.resolveStreams(picks) }
            queuedTracks = listOf(seed) + picks.filter { urls.containsKey(it.id) }
            picks.forEach { track ->
                urls[track.id]?.let { url ->
                    tracksById[track.id] = track
                    heardIds.add(track.id)
                    downloader.prefetch(track, url)
                }
            }
            controller?.let { c ->
                c.clearMediaItems()
                val items = listOfNotNull(
                    urls[seed.id]?.let { buildMediaItem(seed, it) } ?: seed.streamUrl?.let {
                        buildMediaItem(seed, it)
                    }
                ) + picks.mapNotNull { track ->
                    urls[track.id]?.let { buildMediaItem(track, it) }
                }
                if (items.isNotEmpty()) {
                    c.addMediaItems(items)
                    c.prepare()
                    c.seekTo(0, 0)
                    c.playWhenReady = true
                    c.setPlaybackSpeed(playbackSpeed)
                }
            }
            _state.value = _state.value.copy(queue = queuedTracks, currentIndex = 0, current = seed)
        }
    }

    fun sleepTimer(minutes: Int) {
        sleepJob?.cancel()
        if (minutes <= 0) {
            _state.value = _state.value.copy(sleepTimerEndsAt = 0L)
            return
        }
        _state.value = _state.value.copy(
            sleepTimerEndsAt = System.currentTimeMillis() + minutes * 60_000L
        )
        sleepJob = scope.launch {
            delay(minutes * 60_000L)
            controller?.pause()
            _state.value = _state.value.copy(sleepTimerEndsAt = 0L)
        }
    }

    // ---------------------------------------------------------------- internals

    private suspend fun awaitController(): MediaController? {
        repeat(50) {
            controller?.let { return it }
            start()
            delay(100)
        }
        return controller
    }

    /**
     * Autoplay radio: when the queue has three or fewer tracks left, pull
     * suggestions for the current song and append them. Turn it off in Settings
     * for strict album listening.
     */
    private fun maybeQueueRadio(c: MediaController, seed: Track) {
        if (!settings.current.autoplayRadio) return
        if (radioJob?.isActive == true) return
        val remaining = c.mediaItemCount - c.currentMediaItemIndex
        if (remaining > 3) return

        radioJob = scope.launch {
            val suggestion = withContext(Dispatchers.IO) {
                api.radio(seed.id, heardIds)
            }
            if (suggestion.isEmpty()) return@launch

            val urls = withContext(Dispatchers.IO) { api.resolveStreams(suggestion) }
            suggestion.forEach { track ->
                val url = urls[track.id] ?: return@forEach
                tracksById[track.id] = track
                queuedTracks = queuedTracks + track
                runCatching { c.addMediaItem(buildMediaItem(track, url)) }
                downloader.prefetch(track, url)
            }
            _state.value = _state.value.copy(queue = queuedTracks, radioActive = true)
            // One shot per track change; onEvents will call us again if needed.
        }
    }

    /** Number of songs available offline, for the Library/Downloads screen. */
    fun cachedCount(): Int = cache.cachedIds.value.size

    fun cachedBytes(): Long = cache.totalBytes()

    /** Explicit download (used by the ⋮ menu); returns true when the file landed. */
    suspend fun download(track: Track): Boolean {
        val url = cache.localUri(track.id)
            ?: api.resolveStream(track)
            ?: return false
        if (url.startsWith("file:")) return true
        val file = downloader.downloadNow(track, url)
        cache.refresh()
        return file != null
    }

    /**
     * Resolves the whole queue in batched requests (one call per 20 songs), then
     * loads it into the player and seeks to [index]. Resolving up front means
     * next/previous always have a real URL, so skipping never hits a 404.
     */
    private fun prepareQueue(c: MediaController, index: Int) {
        val snapshot = queuedTracks
        if (snapshot.isEmpty()) return
        val safeIndex = index.coerceIn(0, snapshot.lastIndex)
        _state.value = _state.value.copy(
            isLoading = true,
            current = snapshot[safeIndex],
            currentIndex = safeIndex,
            queue = snapshot,
            error = null
        )

        resolveJob?.cancel()
        resolveJob = scope.launch {
            val urls = withContext(Dispatchers.IO) { api.resolveStreams(snapshot) }
            val playable = snapshot.mapNotNull { track -> urls[track.id]?.let { track to it } }
            if (playable.isEmpty()) {
                _state.value = _state.value.copy(
                    isLoading = false,
                    error = "Couldn't load \"${snapshot[safeIndex].title}\". Check your connection."
                )
                return@launch
            }

            playable.forEach { (track, url) ->
                tracksById[track.id] = track
                heardIds.add(track.id)
                // Cache in the background so the next play works offline.
                if (!url.startsWith("file:")) downloader.prefetch(track, url)
            }
            val playIndex = playable.indexOfFirst { it.first.id == snapshot[safeIndex].id }
                .coerceAtLeast(0)

            runCatching {
                c.clearMediaItems()
                c.addMediaItems(playable.map { (track, url) -> buildMediaItem(track, url) })
                c.prepare()
                c.seekTo(playIndex, 0)
                c.setPlaybackSpeed(playbackSpeed)
                c.playWhenReady = true
                playable[playIndex].first.let { library.addRecent(it) }
                currentIndex = playIndex
                syncState(c)
                maybeQueueRadio(c, playable[playIndex].first)
            }.onFailure {
                Log.w(TAG, "Queue preparation failed", it)
                _state.value = _state.value.copy(isLoading = false, error = "Playback error")
            }
        }
    }

    private fun syncState(c: Player) {
        // Mirror the player's own item list so the queue sheet never drifts.
        val items = (0 until c.mediaItemCount).mapNotNull { i ->
            tracksById[c.getMediaItemAt(i).mediaId]
        }
        if (items.isNotEmpty()) queuedTracks = items

        val index = c.currentMediaItemIndex
        if (index >= 0) currentIndex = index
        val current = items.getOrNull(index) ?: queuedTracks.getOrNull(currentIndex)

        _state.value = _state.value.copy(
            queue = items.ifEmpty { queuedTracks },
            currentIndex = currentIndex,
            current = current,
            isPlaying = c.isPlaying,
            isLoading = c.playbackState == Player.STATE_BUFFERING,
            positionMs = c.currentPosition.coerceAtLeast(0),
            durationMs = c.duration.takeIf { it > 0 } ?: current?.durationMs ?: 0L,
            shuffle = c.shuffleModeEnabled,
            repeat = c.repeatMode,
            error = null
        )
    }

    private fun buildMediaItem(track: Track, url: String): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artists)
            .setAlbumTitle(track.album)
            .setArtworkUri(track.imageUrl?.let { Uri.parse(it) })
            .setIsPlayable(true)
            .build()

        return MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(url)
            .setMediaMetadata(metadata)
            .build()
    }

    private companion object {
        const val TAG = "PlayerController"
    }
}

data class PlayerUiState(
    val current: Track? = null,
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeat: Int = 0,
    val sleepTimerEndsAt: Long = 0L,
    val error: String? = null,
    val radioActive: Boolean = false,
    val speed: Float = 1f
)
