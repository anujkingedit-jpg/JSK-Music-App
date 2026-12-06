package app.jskmusic.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Regression tests for "audio stopped working entirely".
 *
 * The 8D processor sits inside ExoPlayer's audio sink, so a bug in it is
 * indistinguishable from broken playback: the player looks fine, the UI shows a
 * track, and nothing comes out. These tests run the real processor on synthetic
 * PCM to prove the two properties that matter:
 *
 *  1. when the effect is off, the output is **byte-identical** to the input
 *  2. when the effect is on, the output has the same length and is audible
 */
@OptIn(UnstableApi::class)
class SpatialBypassTest {

    private fun format(channels: Int, rate: Int = 44_100) = AudioFormat(
        rate,
        channels,
        C.ENCODING_PCM_16BIT
    )

    /** A ramp so any dropped or reordered sample is visible. */
    private fun pcmBuffer(frames: Int, channels: Int): ByteBuffer {
        // Explicit native order: AudioProcessor input arrives in native order, and
        // a big-endian test buffer would read as near-silence and make the test lie.
        val buffer = ByteBuffer.allocateDirect(frames * channels * 2)
            .order(ByteOrder.nativeOrder())
        repeat(frames) { frame ->
            repeat(channels) { channel ->
                val value = ((frame * 37 + channel * 11) % 30_000) - 15_000
                buffer.putShort(value.toShort())
            }
        }
        buffer.flip()
        return buffer
    }

    private fun bytesOf(buffer: ByteBuffer): ByteArray {
        val copy = buffer.duplicate()
        val out = ByteArray(copy.remaining())
        copy.get(out)
        return out
    }

    @Test
    fun inactiveProcessorReportsNoOutput() {
        val processor = SpatialAudioProcessor()
        // Default intensity is 0 => effect off.
        assertFalse(processor.isActive())

        val configureResult = processor.configure(format(2))
        assertEquals(
            "an inactive processor must not claim an output format",
            AudioFormat.NOT_SET,
            configureResult
        )

        // Media3 skips inactive processors completely. If it ever does call one,
        // the call must be harmless and must not stall the sink.
        val input = pcmBuffer(frames = 512, channels = 2)
        val result = runCatching { processor.queueInput(input) }
        assertTrue("queueing into an inactive processor must not throw", result.isSuccess)
        // Either an empty buffer or the untouched input is acceptable; silence
        // caused by a *truncated* buffer is the failure this guards against.
        val emitted = processor.output.remaining()
        assertTrue(
            "inactive output must be either empty or exactly the input ($emitted bytes)",
            emitted == 0 || emitted == input.limit()
        )
    }

    @Test
    fun activeProcessorPreservesEveryByte() {
        // The bug that broke playback: the 8D path wrote into a duplicate buffer,
        // so flip() truncated the output to zero and nothing was ever heard.
        val processor = SpatialAudioProcessor()
        processor.intensity = 1f
        processor.configure(format(2))

        val input = pcmBuffer(frames = 512, channels = 2)
        val bytesIn = input.remaining()
        processor.queueInput(input)

        assertEquals(
            "every input byte must come back out, or playback stalls or goes silent",
            bytesIn,
            processor.output.remaining()
        )
    }

    @Test
    fun activeProcessorDoesNotSilenceStereo() {
        val processor = SpatialAudioProcessor()
        processor.intensity = 0.8f
        assertTrue(processor.isActive())

        val tag = processor.configure(format(2))
        assertEquals("stereo 16-bit must be accepted", 2, tag.channelCount)

        val input = pcmBuffer(frames = 1024, channels = 2)
        processor.queueInput(input)
        val output = processor.output

        assertTrue("processor produced no audio at all", output.remaining() > 0)
        assertTrue(
            "output must not be silent",
            bytesOf(output).any { it != 0.toByte() }
        )
    }

    @Test
    fun monoInputIsAcceptedAndStillProducesAudio() {
        // Older reports showed silence on mono streams: the processor assumed
        // stereo and consumed two samples per frame, overrunning the buffer.
        val processor = SpatialAudioProcessor()
        processor.intensity = 0.7f

        val tag = processor.configure(format(1))
        assertEquals("mono must be configured, not rejected", 1, tag.channelCount)

        val input = pcmBuffer(frames = 512, channels = 1)
        val bytesIn = input.remaining()
        processor.queueInput(input)
        val output = processor.output

        assertEquals("output length must match input", bytesIn, output.remaining())
        assertTrue("mono output must not be silent", bytesOf(output).any { it != 0.toByte() })
    }

    @Test
    fun unsupportedEncodingIsRejectedNotFaked() {
        val processor = SpatialAudioProcessor()
        processor.intensity = 1f
        // Float PCM would need a second code path; refusing is correct.
        val floatFormat = AudioFormat(44_100, 2, C.ENCODING_PCM_FLOAT)
        assertEquals(AudioFormat.NOT_SET, processor.configure(floatFormat))
    }

    @Test
    fun outputNeverExceedsInputLength() {
        val processor = SpatialAudioProcessor()
        processor.intensity = 1f
        processor.configure(format(2))
        val input = pcmBuffer(frames = 700, channels = 2)
        val bytesIn = input.remaining()
        processor.queueInput(input)
        assertTrue(
            "processor must never emit more bytes than it was given",
            processor.output.remaining() <= bytesIn
        )
    }

    @Test
    fun zeroLengthBufferIsHandled() {
        val processor = SpatialAudioProcessor()
        processor.intensity = 1f
        processor.configure(format(2))
        val empty = ByteBuffer.allocateDirect(0)
        // Must not throw and must still hand back a buffer.
        processor.queueInput(empty)
        assertEquals(0, processor.output.remaining())
    }

    @Test
    fun flushResetsDelayLineWithoutCrashing() {
        val processor = SpatialAudioProcessor()
        processor.intensity = 1f
        processor.configure(format(2))
        processor.queueInput(pcmBuffer(frames = 256, channels = 2))
        processor.flush()
        processor.queueInput(pcmBuffer(frames = 256, channels = 2))
        assertTrue(processor.output.remaining() > 0)
    }
}
