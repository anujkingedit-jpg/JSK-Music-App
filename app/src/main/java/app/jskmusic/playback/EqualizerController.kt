package app.jskmusic.playback

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer
import android.util.Log
import app.jskmusic.data.AppSettings
import app.jskmusic.data.EqPreset
import app.jskmusic.data.SettingsStore

/**
 * Real DSP: an Android [Equalizer] plus optional bass boost and virtualizer
 * attached to the player's audio session. This is the same effect stack the
 * "premium" music apps charge for — here it is simply on.
 */
class EqualizerController(private val settings: SettingsStore) {

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var attachedSession: Int = -1

    /** Number of bands the device exposes (usually 5, sometimes 3). */
    var bandCount: Int = 5
        private set

    /** Shortest usable band level in millibels — used to clamp UI values. */
    var levelRange: IntRange = -1500..1500
        private set

    fun attach(audioSessionId: Int) {
        if (audioSessionId == 0 || audioSessionId == android.media.AudioManager.ERROR) return
        if (attachedSession == audioSessionId && equalizer != null) return
        release()

        runCatching {
            val eq = Equalizer(0, audioSessionId)
            eq.enabled = settings.current.equalizerEnabled
            equalizer = eq
            bandCount = eq.numberOfBands.toInt().coerceAtLeast(1)
            levelRange = eq.bandLevelRange.let { it[0].toInt()..it[1].toInt() }
            bassBoost = BassBoost(0, audioSessionId).apply {
                enabled = settings.current.bassBoost > 0
                setStrength(settings.current.bassBoost.toShort())
            }
            virtualizer = Virtualizer(0, audioSessionId).apply {
                enabled = settings.current.virtualizer > 0
                setStrength(settings.current.virtualizer.toShort())
            }
            attachedSession = audioSessionId
            apply(settings.current)
        }.onFailure { Log.w(TAG, "Equalizer unavailable on this device/session", it) }
    }

    fun apply(config: AppSettings) {
        val eq = equalizer ?: return
        runCatching {
            eq.enabled = config.equalizerEnabled
            if (config.equalizerEnabled) {
                config.equalizerBands.forEachIndexed { index, gainMb ->
                    if (index < bandCount) {
                        eq.setBandLevel(index.toShort(), gainMb.coerceIn(levelRange).toShort())
                    }
                }
            }
            bassBoost?.apply {
                enabled = config.bassBoost > 0
                setStrength(config.bassBoost.coerceIn(0, 1000).toShort())
            }
            virtualizer?.apply {
                enabled = config.virtualizer > 0
                setStrength(config.virtualizer.coerceIn(0, 1000).toShort())
            }
        }.onFailure { Log.w(TAG, "Failed to apply equalizer config", it) }
    }

    fun presetGains(preset: EqPreset): List<Int> {
        // Stretch the 5-band preset across devices that expose a different count.
        val src = preset.gains
        return List(bandCount) { i ->
            val mapped = (i * src.size) / bandCount
            src[mapped.coerceIn(0, src.lastIndex)]
        }
    }

    fun release() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { virtualizer?.release() }
        equalizer = null
        bassBoost = null
        virtualizer = null
        attachedSession = -1
    }

    private companion object {
        const val TAG = "EqualizerController"
    }
}
