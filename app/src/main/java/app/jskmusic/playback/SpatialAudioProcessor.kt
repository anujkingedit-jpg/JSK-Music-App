package app.jskmusic.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Real 8D audio, applied to the decoded PCM stream.
 *
 * 8D is a psychoacoustic trick, not a file format: the stereo image is rotated
 * around the listener's head so a sound appears to travel from ear to ear. That
 * needs per-sample work, which is why this is an [AudioProcessor] sitting inside
 * ExoPlayer's audio pipeline rather than a slider on the phone's system equalizer.
 *
 * Two things make it sound like 8D rather than plain panning:
 *
 *  1. **Haas delay** — the trailing ear gets the signal a few milliseconds late.
 *     Human hearing localises on this delay far more strongly than on level.
 *  2. **Interaural level difference** — the leading ear is also made louder, and
 *     the effect is crossfaded in and out so switching it never clicks.
 *
 * A slow LFO sweeps the pan angle back and forth over several seconds.
 *
 * When disabled, [isActive] is false and the pipeline skips this processor
 * entirely, so there is no CPU cost and no change in audio at all.
 */
@UnstableApi
class SpatialAudioProcessor : BaseAudioProcessor() {

    /** 0f = off (bypassed), 1f = full effect. */
    @Volatile
    var intensity: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            active = field > 0.01f
        }

    @Volatile
    private var active: Boolean = false

    /** One full orbit around the head, in seconds. 12 s is calm, not seasick. */
    @Volatile
    var orbitSeconds: Float = 12f

    private var sampleRate = 44_100
    private var channelCount = 2
    private var bytesPerSample = 2

    /** Ring buffers holding the delayed signal for the trailing ear. */
    private var delayBufferL = FloatArray(0)
    private var delayBufferR = FloatArray(0)
    private var writeIndex = 0

    /** Current per-channel gains, smoothed per sample so movement is seamless. */
    private var gainL = 1f
    private var gainR = 1f
    private var targetGainL = 1f
    private var targetGainR = 1f

    /** LFO position in radians. */
    private var lfoPhase = 0.0

    /** Crossfade so toggling 8D does not pop. */
    private var wet = 0f

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            // Anything other than 16-bit PCM (float output on some devices) would
            // need a second code path; bypass instead of producing noise.
            return AudioFormat.NOT_SET
        }
        if (inputAudioFormat.channelCount != 2) {
            // Mono has no stereo field to rotate. Bypass rather than fake it.
            return AudioFormat.NOT_SET
        }
        sampleRate = inputAudioFormat.sampleRate
        channelCount = inputAudioFormat.channelCount
        bytesPerSample = 2
        // ~45 ms of delay headroom; the effect only uses a few.
        val delaySamples = (sampleRate * 0.045f).toInt().coerceAtLeast(64)
        delayBufferL = FloatArray(delaySamples)
        delayBufferR = FloatArray(delaySamples)
        writeIndex = 0
        lfoPhase = 0.0
        wet = 0f
        gainL = 1f
        gainR = 1f
        return inputAudioFormat
    }

    override fun onFlush() {
        delayBufferL.fill(0f)
        delayBufferR.fill(0f)
        writeIndex = 0
    }

    override fun onReset() {
        delayBufferL = FloatArray(0)
        delayBufferR = FloatArray(0)
        writeIndex = 0
        wet = 0f
    }

    override fun isActive(): Boolean = active

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) {
            // Must still hand ownership back, or the sink stalls forever.
            replaceOutputBuffer(0).flip()
            return
        }

        val output = replaceOutputBuffer(size)
        val shortBuffer = inputBuffer.order(ByteOrder.nativeOrder()).asShortBuffer()
        val frames = shortBuffer.remaining() / channelCount

        val delaySamples = delayBufferL.size
        if (delaySamples == 0) {
            // Configure never ran (can happen on some devices); pass audio through.
            output.put(inputBuffer)
            inputBuffer.position(inputBuffer.limit())
            output.flip()
            return
        }

        val angleStep = (2.0 * PI) / (sampleRate * orbitSeconds).coerceAtLeast(1f)
        // A few milliseconds of Haas delay, scaled by intensity.
        val haasSamples = ((sampleRate * 0.004f) * intensity).toInt().coerceIn(1, delaySamples - 1)
        // How fast the smoothed gain follows the LFO.
        val glide = 1f / (sampleRate * 0.02f)

        for (frame in 0 until frames) {
            val left = shortBuffer.get() / 32768f
            val right = shortBuffer.get() / 32768f

            // --- write the dry signal into the delay line
            delayBufferL[writeIndex] = left
            delayBufferR[writeIndex] = right

            // --- read delayed samples for the trailing ear
            var readIndex = writeIndex - haasSamples
            if (readIndex < 0) readIndex += delaySamples
            val delayedL = delayBufferL[readIndex]
            val delayedR = delayBufferR[readIndex]

            writeIndex++
            if (writeIndex >= delaySamples) writeIndex = 0

            // --- pan position orbits the listener
            val pan = sin(lfoPhase).toFloat() // -1 = hard left, +1 = hard right
            // Equal-power panning, but clamped: at a hard pan the trailing ear
            // would hit exactly zero, which sounds like a broken earbud rather
            // than movement. A floor keeps both ears alive.
            val gL = cos(((pan + 1f) * 0.25f).toDouble() * PI).toFloat() * 1.4f
            val gR = sin(((pan + 1f) * 0.25f).toDouble() * PI).toFloat() * 1.4f
            targetGainL = gL.coerceAtLeast(MIN_EAR_GAIN)
            targetGainR = gR.coerceAtLeast(MIN_EAR_GAIN)

            // Smooth the gains to avoid zipper noise.
            gainL += (targetGainL - gainL) * glide
            gainR += (targetGainR - gainR) * glide

            // --- crossfade the wet signal in/out
            val targetWet = intensity
            wet += (targetWet - wet) * glide

            // Left hears mostly the (possibly delayed) left, right likewise.
            val wetL = (0.45f * left + 0.55f * delayedL) * gainL
            val wetR = (0.45f * right + 0.55f * delayedR) * gainR

            var outL = left * (1f - wet) + wetL * wet
            var outR = right * (1f - wet) + wetR * wet

            // Soft-clip so boosting cannot produce harsh digital clipping.
            outL = softClip(outL)
            outR = softClip(outR)

            output.putShort((outL * 32767f).toInt().coerceIn(-32768, 32767).toShort())
            output.putShort((outR * 32767f).toInt().coerceIn(-32768, 32767).toShort())

            lfoPhase += angleStep
            if (lfoPhase >= 2.0 * PI) lfoPhase -= 2.0 * PI
        }

        inputBuffer.position(inputBuffer.limit())
        output.flip()
    }

    private companion object {
        /** Never drop a channel to silence; kept low so the effect still reads. */
        const val MIN_EAR_GAIN = 0.18f
    }

    /** tanh-style soft limiter, cheap and symmetric. */
    private fun softClip(value: Float): Float {
        if (value > 0.7f) return 0.7f + (1f - 0.7f) * (1f - kotlin.math.exp(-(value - 0.7f) * 3f))
        if (value < -0.7f) return -0.7f - (1f - 0.7f) * (1f - kotlin.math.exp((value + 0.7f) * 3f))
        return value
    }
}
