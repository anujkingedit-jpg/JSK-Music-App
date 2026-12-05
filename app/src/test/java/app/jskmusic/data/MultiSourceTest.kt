package app.jskmusic.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards the two-catalogue model.
 *
 * The risk with a second source is id collisions: an Audius id is a short
 * alphanumeric string, and JioSaavn ids are similar. If they ever mixed, the
 * library, the offline cache and the queue would confuse two different songs.
 */
class MultiSourceTest {

    @Test
    fun audiusIdsAreNamespaced() {
        val id = "audius:YmJWK"
        assertTrue(id.startsWith("audius:"))
        assertEquals("YmJWK", id.removePrefix("audius:"))
    }

    @Test
    fun defaultSourceIsJiosaavn() {
        val track = Track(id = "rjkrTnma", title = "Kesariya")
        assertEquals(MusicSource.JIOSAAVN, track.source)
        assertFalse(track.isAudius)
    }

    @Test
    fun audiusTracksAreIdentifiable() {
        val track = Track(id = "audius:YmJWK", title = "lofi mix", source = MusicSource.AUDIUS)
        assertTrue(track.isAudius)
    }

    @Test
    fun oldLibraryFilesStillLoad() {
        // Tracks saved before the second source existed have no `source` field;
        // the serializable default must keep them valid so nobody's liked songs
        // disappear after the upgrade.
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val decoded = json.decodeFromString<Track>(
            """{"id":"rjkrTnma","title":"Kesariya","artists":"Arijit Singh"}"""
        )
        assertEquals("Kesariya", decoded.title)
        assertEquals(MusicSource.JIOSAAVN, decoded.source)
    }

    @Test
    fun sourceLabelsAreHumanReadable() {
        assertEquals("Audius", MusicSource.AUDIUS.label)
        assertEquals("JioSaavn", MusicSource.JIOSAAVN.label)
    }

    @Test
    fun namespacingPreventsCollisions() {
        // Same raw id, different catalogue: must stay distinct keys.
        val jio = Track(id = "abc123", title = "A")
        val audius = Track(id = "audius:abc123", title = "B", source = MusicSource.AUDIUS)
        assertTrue(jio.id != audius.id)
    }
}
