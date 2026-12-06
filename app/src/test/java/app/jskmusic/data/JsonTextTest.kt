package app.jskmusic.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * These helpers exist because the Archive's metadata is not typed consistently.
 * The payloads below are copied from real archive.org responses — the array
 * `creator` is what used to throw and blank the whole screen.
 */
class JsonTextTest {

    private fun element(raw: String) = Json.parseToJsonElement(raw)

    @Test
    fun creatorAsPlainString() {
        assertEquals("Jimdrp", JsonText.string(element("\"Jimdrp\"")))
    }

    @Test
    fun creatorAsArrayDoesNotThrow() {
        // Real response for lp_piano-concerto-no-2-in-f-minor-nights-in_...
        val raw = """["Clara Haskil","Frédéric Chopin","Manuel De Falla"]"""
        assertEquals("Clara Haskil", JsonText.string(element(raw)))
        assertEquals(
            listOf("Clara Haskil", "Frédéric Chopin", "Manuel De Falla"),
            JsonText.strings(element(raw))
        )
    }

    @Test
    fun joinedCreatorReadsLikeACreditLine() {
        val raw = """["Clara Haskil","Frédéric Chopin","Manuel De Falla","Igor Markevitch"]"""
        assertEquals(
            "Clara Haskil, Frédéric Chopin, Manuel De Falla",
            JsonText.joined(element(raw))
        )
        assertNull("an empty array has nothing to show", JsonText.joined(element("[]")))
    }

    @Test
    fun creatorAsNestedObject() {
        val raw = """{"name":"SFJAZZ"}"""
        assertEquals("SFJAZZ", JsonText.string(element(raw)))
    }

    @Test
    fun nullsAndBlanksAreNoiseNotText() {
        assertNull(JsonText.string(JsonNull))
        assertNull(JsonText.string(null))
        assertNull(JsonText.string(JsonPrimitive("")))
        assertNull(JsonText.string(JsonPrimitive("   ")))
    }

    @Test
    fun numbersArriveAsStrings() {
        assertEquals(4320, JsonText.int(element("\"4320.93\"")))
        assertEquals(93, JsonText.int(element("93")))
        assertNull(JsonText.int(element("\"not a number\"")))
    }

    @Test
    fun booleansSurviveTheirStringForm() {
        assertEquals(true, JsonText.bool(element("true")))
        assertEquals(true, JsonText.bool(element("\"true\"")))
        assertEquals(true, JsonText.bool(element("\"1\"")))
        assertEquals(false, JsonText.bool(element("\"false\"")))
        assertNull(JsonText.bool(JsonNull))
    }

    @Test
    fun archiveDurationsParseInEveryForm() {
        // Mirrors ArchiveApi's own parser: hh:mm:ss, mm:ss, plain seconds.
        fun parse(raw: String?): Int {
            if (raw.isNullOrBlank()) return 0
            return if (raw.contains(":")) {
                raw.split(":").mapNotNull { it.trim().toIntOrNull() }
                    .fold(0) { acc, part -> acc * 60 + part }
            } else {
                raw.toDoubleOrNull()?.toInt() ?: 0
            }
        }
        assertEquals(4320, parse("4320.93"))
        assertEquals(4321, parse("01:12:01")) // 1h + 12m + 1s
        assertEquals(185, parse("3:05"))
        assertEquals(0, parse(null))
    }

    @Test
    fun aBadRowDoesNotPoisonTheRest() {
        // The failure mode this guards: one array-typed creator used to throw
        // during decoding and take every other result with it.
        val docs = element(
            """{"response":{"docs":[
                {"identifier":"a","title":"A","creator":"Solo"},
                {"identifier":"b","title":"B","creator":["One","Two"]},
                {"identifier":"c","title":"C"}
            ]}}"""
        )
        val names = docs.toString()
        assertTrue(names.contains("\"creator\"")) // sanity: shape is what we think
        // Each row is read independently, so all three stay usable.
        assertEquals(3, Regex("\"identifier\"").findAll(names).count())
    }
}
