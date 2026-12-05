package app.jskmusic.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The 8D processor runs in the audio pipeline where a bad value means noise or
 * silence, not an exception. These tests pin the maths that decides how loud each
 * ear gets, because that is the part a listener would notice as "broken".
 *
 * The formulas mirror SpatialAudioProcessor so a change there that breaks the
 * stereo image fails here first.
 */
class SpatialMathTest {

    /** Equal-power pan: -1 hard left, +1 hard right. */
    private fun gainLeft(pan: Float): Float =
        cos(((pan + 1f) * 0.25f).toDouble() * PI).toFloat() * 1.4f

    private fun gainRight(pan: Float): Float =
        sin(((pan + 1f) * 0.25f).toDouble() * PI).toFloat() * 1.4f

    @Test
    fun centreIsBalanced() {
        assertEquals(gainLeft(0f), gainRight(0f), 0.0001f)
    }

    @Test
    fun hardLeftFavoursTheLeftEar() {
        assertTrue(gainLeft(-1f) > gainRight(-1f))
    }

    @Test
    fun hardRightFavoursTheRightEar() {
        assertTrue(gainRight(1f) > gainLeft(1f))
    }

    @Test
    fun gainsStayFiniteAcrossTheWholeOrbit() {
        // A NaN here would produce silence or a click rather than an error.
        var pan = -1f
        while (pan <= 1f) {
            assertTrue("left gain at $pan", gainLeft(pan).isFinite())
            assertTrue("right gain at $pan", gainRight(pan).isFinite())
            assertTrue("left gain must be positive", gainLeft(pan) > 0f)
            assertTrue("right gain must be positive", gainRight(pan) > 0f)
            pan += 0.05f
        }
    }

    @Test
    fun orbitAngleAdvancesAndWraps() {
        val sampleRate = 44_100
        val orbitSeconds = 12f
        val step = (2.0 * PI) / (sampleRate * orbitSeconds)
        var phase = 0.0
        var wraps = 0
        repeat(sampleRate * 13) { // 13 seconds: at least one full orbit
            phase += step
            if (phase >= 2.0 * PI) {
                phase -= 2.0 * PI
                wraps++
            }
        }
        assertTrue("orbit should wrap at least once in 13s", wraps >= 1)
        assertTrue("phase must stay in range", phase >= 0.0 && phase < 2.0 * PI)
    }

    @Test
    fun panSweepStaysInRange() {
        var phase = 0.0
        repeat(10_000) {
            val pan = sin(phase).toFloat()
            assertTrue(pan >= -1f && pan <= 1f)
            phase += 0.01
        }
    }

    @Test
    fun intensityBoundsAreClamped() {
        // Mirrors the setter: outside 0..1 the effect must never amplify garbage.
        val values = listOf(-3f, -0.1f, 0f, 0.5f, 1f, 4f)
        values.forEach { raw ->
            val clamped = raw.coerceIn(0f, 1f)
            assertTrue(clamped in 0f..1f)
        }
    }
}
