package app.jskmusic.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Guards the rules that keep playback from failing silently.
 *
 * Regression context: songs were reported as "crashing" the app on play. Two of
 * the causes were upstream data problems rather than player bugs, and both are
 * cheap to keep pinned here.
 */
class StreamUrlTest {

    @Test
    fun upgradesCleartextCdnLinks() {
        assertEquals(
            "https://aac.saavncdn.com/871/abc_320.mp4",
            "http://aac.saavncdn.com/871/abc_320.mp4".asPlayableUrl()
        )
    }

    @Test
    fun keepsHttpsUntouched() {
        val url = "https://aac.saavncdn.com/871/abc_320.mp4"
        assertEquals(url, url.asPlayableUrl())
    }

    @Test
    fun localFileUrisPassThrough() {
        val url = "file:/data/user/0/app.jskmusic/files/audio_cache/rjkrTnma.m4a"
        assertEquals(url, url.asPlayableUrl())
    }

    @Test
    fun prefersRequestedQuality() {
        val tiers = listOf(
            DownloadUrlDto("12kbps", "https://cdn/12.mp4"),
            DownloadUrlDto("96kbps", "https://cdn/96.mp4"),
            DownloadUrlDto("320kbps", "https://cdn/320.mp4")
        )
        assertEquals("https://cdn/320.mp4", tiers.bestStream("320kbps"))
        assertEquals("https://cdn/96.mp4", tiers.bestStream("96kbps"))
    }

    @Test
    fun fallsBackWhenRequestedQualityIsMissing() {
        val tiers = listOf(DownloadUrlDto("96kbps", "https://cdn/96.mp4"))
        // Asking for 320 must still yield something playable, not null.
        assertEquals("https://cdn/96.mp4", tiers.bestStream("320kbps"))
    }

    @Test
    fun ignoresEntriesWithNoUrl() {
        val tiers = listOf(
            DownloadUrlDto("320kbps", null),
            DownloadUrlDto("160kbps", ""),
            DownloadUrlDto("96kbps", "https://cdn/96.mp4")
        )
        assertEquals("https://cdn/96.mp4", tiers.bestStream("320kbps"))
    }

    @Test
    fun returnsNullWhenNothingIsPlayable() {
        assertNull(emptyList<DownloadUrlDto>().bestStream())
        assertNull(listOf(DownloadUrlDto("320kbps", null)).bestStream("320kbps"))
    }

    @Test
    fun upgradesCleartextEvenWhenItIsTheOnlyOption() {
        val tiers = listOf(DownloadUrlDto("48kbps", "http://cdn/48.mp4"))
        assertEquals("https://cdn/48.mp4", tiers.bestStream("320kbps"))
    }
}
