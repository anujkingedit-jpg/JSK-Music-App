package app.jskmusic.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * LRC parsing drives the "follow along" highlight, so a bad timestamp should
 * drop the line rather than freeze the sheet at line 0.
 */
class LyricsApiTest {

    @Test
    fun parsesTimestampsInEveryPrecision() {
        val raw = """
            [00:09.78] Mujhko
            [00:13.16] Itna bataaye koi
            [01:12.5] half precision
            [02:03] no fraction
        """.trimIndent()

        val lines = LyricsApi.parseLrc(raw)

        assertEquals(4, lines.size)
        assertEquals(9_780L, lines[0].timeMs)
        assertEquals(13_160L, lines[1].timeMs)
        assertEquals(72_500L, lines[2].timeMs)
        assertEquals(123_000L, lines[3].timeMs)
        assertEquals("Mujhko", lines[0].text)
    }

    @Test
    fun ignoresJunkAndBlankLinesButKeepsOrder() {
        val raw = """
            [ar:Pritam]
            [00:05.00] first

            not a timestamp
            [00:30.00] second
        """.trimIndent()

        val lines = LyricsApi.parseLrc(raw)

        assertEquals(listOf("first", "second"), lines.map { it.text })
        assertTrue("timestamps must be monotonic", lines[0].timeMs < lines[1].timeMs)
    }

    @Test
    fun timestampsBecomeOrderedSeekTargets() {
        val raw = "[01:00.00] a\n[00:10.00] b\n[00:45.00] c"
        val lines = LyricsApi.parseLrc(raw)
        // Source order is preserved (some LRC files are out of order), but every
        // line must map to a distinct position so highlighting can never stick.
        assertEquals(3, lines.map { it.timeMs }.distinct().size)
    }

    @Test
    fun untimedLyricsAreMarkedUnsynced() {
        val plain = Lyrics(lines = listOf("a", "b"), synced = false)
        assertFalse(plain.synced)
        assertTrue(plain.timed.isEmpty())

        val timed = Lyrics(
            timedLines = listOf(LyricLine(0, "a"), LyricLine(1000, "b")),
            synced = true
        )
        assertTrue(timed.synced)
        assertEquals(listOf("a", "b"), timed.lines)
    }

    @Test
    fun baseIsHttpsAndNeedsNoKey() {
        assertTrue(LyricsApi.BASE.startsWith("https://"))
        assertFalse(LyricsApi.BASE.contains("?"))
    }
}
