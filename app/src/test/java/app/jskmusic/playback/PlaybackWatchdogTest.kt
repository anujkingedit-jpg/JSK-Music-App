package app.jskmusic.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The watchdog decides when to disarm the 8D effect. Tripping too eagerly would
 * disable a feature for someone whose only problem was one dead song; tripping
 * too late leaves them with silence.
 */
class PlaybackWatchdogTest {

    @Test
    fun tripsOnlyAfterTheThresholdIsReached() {
        val watchdog = PlaybackWatchdog(threshold = 3)
        assertFalse(watchdog.recordFailure(0))
        assertFalse(watchdog.recordFailure(1_000))
        assertTrue(watchdog.recordFailure(2_000))
        assertEquals(3, watchdog.failureCount)
    }

    @Test
    fun aSuccessfulPlayClearsTheBurst() {
        val watchdog = PlaybackWatchdog(threshold = 3)
        watchdog.recordFailure(0)
        watchdog.recordFailure(1_000)
        watchdog.recordSuccess()
        assertFalse("successful playback resets the count", watchdog.recordFailure(2_000))
        assertEquals(1, watchdog.failureCount)
    }

    @Test
    fun failuresSpreadFarApartDoNotCount() {
        val watchdog = PlaybackWatchdog(threshold = 3)
        // Three failures two minutes apart are three separate incidents.
        assertFalse(watchdog.recordFailure(0))
        assertFalse(watchdog.recordFailure(120_000))
        assertFalse(watchdog.recordFailure(240_000))
        assertEquals(1, watchdog.failureCount)
    }

    @Test
    fun aTightBurstStillTripsAfterOlderFailuresAgeOut() {
        val watchdog = PlaybackWatchdog(threshold = 3)
        watchdog.recordFailure(0)
        watchdog.recordFailure(200_000) // prunes the first
        watchdog.recordFailure(201_000)
        assertTrue("two close failures plus the current one", watchdog.recordFailure(202_000))
    }

    @Test
    fun resetClearsEverything() {
        val watchdog = PlaybackWatchdog(threshold = 2)
        watchdog.recordFailure(0)
        watchdog.reset()
        assertEquals(0, watchdog.failureCount)
        assertFalse(watchdog.recordFailure(10_000))
    }

    @Test
    fun defaultThresholdIsThree() {
        val watchdog = PlaybackWatchdog()
        assertFalse(watchdog.recordFailure(0))
        assertFalse(watchdog.recordFailure(10))
        assertTrue(watchdog.recordFailure(20))
    }
}
