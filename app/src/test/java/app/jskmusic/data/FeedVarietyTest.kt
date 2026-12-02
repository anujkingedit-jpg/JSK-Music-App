package app.jskmusic.data

import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards the "same ten songs every time" complaint.
 *
 * Two things caused it: a single fixed query per category, and the fact that
 * upstream search ranking is stable, so the same request always returned the
 * same ordered results. Categories now rotate a pool of queries and the feed is
 * shuffled.
 */
class FeedVarietyTest {

    @Test
    fun everyShelfHasSeveralQueries() {
        val shelves = MusicApiShelfAccess.shelves
        assertTrue("expected a real catalogue of shelves", shelves.size >= 8)
        shelves.forEach { shelf ->
            assertTrue(
                "shelf '${shelf.title}' needs more than one query or it will always " +
                    "return identical tracks",
                shelf.queries.size >= 3
            )
            assertTrue(
                "shelf '${shelf.title}' must not repeat a query",
                shelf.queries.toSet().size == shelf.queries.size
            )
        }
    }

    @Test
    fun laterPagesUseDifferentQueries() {
        val shelf = MusicApiShelfAccess.shelves.first()
        // Page 0 and page 2+ must not keep requesting the identical query, or
        // "scroll for more" just re-appends the same songs.
        assertNotEquals(shelf.queryForPage(0), shelf.queryForPage(2))
        assertNotEquals(shelf.queryForPage(0), shelf.queryForPage(4))
    }

    @Test
    fun queryForPageIsStableAndInRange() {
        val shelf = MusicApiShelfAccess.shelves.first()
        // Must never throw, no matter how far someone scrolls.
        (0..200).forEach { page ->
            assertTrue(shelf.queryForPage(page) in shelf.queries)
        }
        // Same page twice must give the same query so paging is deterministic.
        assertTrue(shelf.queryForPage(6) == shelf.queryForPage(6))
    }

    @Test
    fun shelfTitlesAreUnique() {
        val titles = MusicApiShelfAccess.shelves.map { it.title }
        assertTrue("duplicate shelf titles would merge in the feed map",
            titles.toSet().size == titles.size)
    }

    @Test
    fun shufflingActuallyReorders() {
        // A sample large enough that an unchanged order is essentially impossible.
        val source = (1..40).toList()
        val reordered = (1..20).any { source.shuffled() != source }
        assertTrue("shuffle produced no variation at all", reordered)
    }
}
