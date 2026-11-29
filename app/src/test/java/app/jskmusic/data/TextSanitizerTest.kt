package app.jskmusic.data

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The catalogue stores titles HTML-escaped, sometimes twice. These cases come
 * straight from real API responses — the first one is the bug a user reported
 * after sharing a song.
 */
class TextSanitizerTest {

    @Test
    fun decodesDoubleEscapedQuotes() {
        assertEquals(
            "Shararat (From \u201cDhurandhar\u201d)",
            TextSanitizer.clean("Shararat (From &amp;quot;Dhurandhar&amp;quot;)")
        )
    }

    @Test
    fun decodesSingleEscapedQuotes() {
        assertEquals(
            "Kesariya (From \u201cBrahmastra\u201d)",
            TextSanitizer.clean("Kesariya (From &quot;Brahmastra&quot;)")
        )
    }

    @Test
    fun decodesAmpersandsRepeatedly() {
        assertEquals("Rock & Roll", TextSanitizer.clean("Rock &amp;amp; Roll"))
    }

    @Test
    fun decodesNumericEntities() {
        assertEquals("Don't Stop", TextSanitizer.clean("Don&#39;t Stop"))
        assertEquals("Don't Stop", TextSanitizer.clean("Don&#x27;t Stop"))
    }

    @Test
    fun collapsesWhitespaceAndTrims() {
        assertEquals("Tu Mil Jaaye", TextSanitizer.clean("  Tu   Mil \n Jaaye  "))
    }

    @Test
    fun leavesCleanTextAlone() {
        assertEquals("Gehra Hua", TextSanitizer.clean("Gehra Hua"))
    }

    @Test
    fun handlesNullAndBlank() {
        assertEquals("", TextSanitizer.clean(null))
        assertEquals("", TextSanitizer.clean("   "))
    }

    @Test
    fun summarisesLongArtistLists() {
        assertEquals(
            "Arijit Singh, Pritam +2",
            TextSanitizer.summariseArtists("Arijit Singh, Pritam, Amitabh Bhattacharya, KK")
        )
        assertEquals("Arijit Singh", TextSanitizer.summariseArtists("Arijit Singh"))
        assertEquals("", TextSanitizer.summariseArtists("  "))
    }

    @Test
    fun doesNotMangleNonEnglishTitles() {
        // These arrive with correct Unicode and must survive untouched.
        assertEquals("Kesariya", TextSanitizer.clean("Kesariya"))
        assertEquals("Tum Hi Ho", TextSanitizer.clean("Tum Hi Ho"))
        assertEquals("Naatu Naatu", TextSanitizer.clean("Naatu Naatu"))
    }
}
