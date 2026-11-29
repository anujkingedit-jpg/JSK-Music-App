package app.jskmusic.playback

import android.content.Intent
import android.util.Log
import app.jskmusic.JskApp
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/**
 * Background playback with a Media3 session so the system media notification,
 * lock-screen controls, Bluetooth buttons and Android Auto all work.
 */
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    /** Android equalizer + bass boost attached to the audio session. */
    private val equalizerController: EqualizerController by lazy {
        (application as JskApp).container.equalizer
    }

    override fun onCreate() {
        super.onCreate()
        val exoPlayer = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                /* handleAudioFocus = */ true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        exoPlayer.repeatMode = Player.REPEAT_MODE_OFF

        // Attach DSP once the audio session exists, then keep it in sync with
        // whatever the user changes in Settings. `audioSessionId` is an
        // ExoPlayer API, not part of the Player interface.
        exoPlayer.addListener(object : Player.Listener {
            override fun onEvents(ignored: Player, events: Player.Events) {
                runCatching { equalizerController.attach(exoPlayer.audioSessionId) }
            }
        })

        // A device that refuses the session (rare DSP/session conflicts) must not
        // take the whole process down; playback simply stays unavailable.
        mediaSession = runCatching {
            MediaSession.Builder(this, exoPlayer).build()
        }.onFailure { Log.e("PlaybackService", "MediaSession creation failed", it) }.getOrNull()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.isPlaying || player.mediaItemCount == 0) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        equalizerController.release()
        super.onDestroy()
    }
}
