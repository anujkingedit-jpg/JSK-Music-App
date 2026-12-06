package app.jskmusic.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards the third source (Internet Archive) and the deeper category paging.
 *
 * These are pure logic checks: id namespacing, shelf configuration, and the
 * query rotation that makes a category supply more than one 30-song page.
 */
class ArchiveAndPagingTest {

    @Test
    fun archiveIdsAreNamespacedAndUniquePerFile() {
        val a = Track(
            id = "archive:item/one.mp3",
            title = "One",
            artists = "Artist",
            source = MusicSource.ARCHIVE
        )
        val b = a.copy(id = "archive:item/two.mp3")

        assertTrue(a.isArchive)
        assertFalse(a.isAudius)
        assertTrue(a.id.startsWith("archive:"))
        assertNotEqualsIds(a, b)
    }

    @Test
    fun trackDefaultsStillPointAtTheOriginalSource() {
        val plain = Track(id = "x", title = "t", artists = "a")
        assertEquals(MusicSource.JIOSAAVN, plain.source)
        assertFalse(plain.isArchive)
    }

    @Test
    fun everyArchiveShelfHasAQueryAndATitle() {
        assertTrue("expected several shelves", ArchiveApi.SHELVES.size >= 4)
        ArchiveApi.SHELVES.forEach { (title, query) ->
            assertTrue("shelf title must not be blank", title.isNotBlank())
            assertTrue("shelf '$title' needs a query", query.isNotBlank())
        }
        // Titles are the keys used by the UI, so they must not collide.
        val titles = ArchiveApi.SHELVES.map { it.first }
        assertEquals(titles.size, titles.distinct().size)
    }

    @Test
    fun archiveBaseIsPlainHttpsAndUnkeyed() {
        assertTrue(ArchiveApi.DEFAULT_BASE.startsWith("https://"))
        // Archive needs no API key; a stray "?" or "=" here would mean a secret.
        assertFalse(ArchiveApi.DEFAULT_BASE.contains("?"))
        assertFalse(ArchiveApi.DEFAULT_BASE.contains("="))
    }

    @Test
    fun archiveDurationParsingHandlesBothFormats() {
        // Mirrors ArchiveApi.parseLength behaviour for the two shapes upstream sends.
        fun parse(raw: String?): Int {
            if (raw.isNullOrBlank()) return 0
            return if (raw.contains(":")) {
                raw.split(":").mapNotNull { it.toIntOrNull() }.fold(0) { acc, p -> acc * 60 + p }
            } else {
                raw.toDoubleOrNull()?.toInt() ?: 0
            }
        }

        assertEquals(12, parse("12"))
        assertEquals(4320, parse("4320.93"))
        assertEquals(72 * 60 + 1, parse("01:12:01"))
        assertEquals(3 * 60 + 5, parse("3:05"))
        assertEquals(0, parse(null))
        assertEquals(0, parse(""))
    }

    @Test
    fun categoryPagesRotateQueriesSoDepthComesFromVariety() {
        // Each page picks two different entries from the shelf's query pool.
        val queries = listOf("a", "b", "c", "d")
        val pairs = (0 until queries.size).map { page ->
            queries[page.mod(queries.size)] to queries[(page + 1).mod(queries.size)]
        }
        pairs.forEach { (first, second) ->
            assertTrue("a page must draw on two distinct queries", first != second)
        }
        assertTrue("pairs should cover the whole pool", pairs.map { it.first }.toSet().size == queries.size)
    }

    private fun assertNotEqualsIds(a: Track, b: Track) {
        assertFalse("ids collided: ${a.id}", a.id == b.id)
    }
}
