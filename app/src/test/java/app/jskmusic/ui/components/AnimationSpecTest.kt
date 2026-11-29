package app.jskmusic.ui.components

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression test for a field crash:
 *
 *   java.lang.ArithmeticException: divide by zero
 *     at ...doFrame(Choreographer)
 *
 * The playing-bars animation used `tween(durationMillis = if (isPlaying) 900 else 0)`.
 * Compose computes an animation's progress by dividing by the spec duration, so a
 * zero-duration spec divides by zero on the next frame and kills the process. The
 * paused case is hit constantly: every paused track shows the meter.
 */
class AnimationSpecTest {

    @Test
    fun playingBarsCycleIsPositiveWhilePlaying() {
        assertTrue(barCycleMs(isPlaying = true) > 0)
    }

    @Test
    fun playingBarsCycleIsPositiveWhilePaused() {
        // This is the exact case that used to be 0 and crashed.
        assertTrue(barCycleMs(isPlaying = false) > 0)
    }

    @Test
    fun animationIsFasterWhilePlayingThanPaused() {
        // Sanity check that the two states still differ, so the paused meter
        // reads as "stopped" rather than running at full speed.
        assertTrue(barCycleMs(isPlaying = true) < barCycleMs(isPlaying = false))
    }
}
