package app.jskmusic.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Metadata from open archives is **not** typed consistently.
 *
 * A real archive.org search returns `"creator":"Jimdrp"` for one row and
 * `"creator":["Clara Haskil","Chopin"]` for the next; durations arrive as
 * `"4320.93"`, `4320.93` or `"01:12:01"` depending on the item's age. Reading
 * those fields into `String` makes kotlinx.serialization throw, one bad row
 * takes the whole page down, and the screen just says "couldn't reach it" —
 * which is exactly how a working API looks broken.
 *
 * These helpers read whatever shape actually arrived.
 */
internal object JsonText {

    /** Raw text of a primitive, or null when the value is an object/array. */
    fun primitive(element: JsonElement?): String? =
        (element as? JsonPrimitive)?.contentOrNull

    /** First usable string from a value that may be a string, array or object. */
    fun string(element: JsonElement?): String? = when (element) {
        null, JsonNull -> null
        is JsonPrimitive -> element.contentOrNull?.takeIf { it.isNotBlank() }
        is JsonArray -> element.firstNotNullOfOrNull { string(it) }
        is JsonObject -> string(element["name"]) ?: string(element["title"])
    }

    /** All names from a value that may be a single string or an array of them. */
    fun strings(element: JsonElement?): List<String> = when (element) {
        null, JsonNull -> emptyList()
        is JsonArray -> element.mapNotNull { string(it) }
        else -> listOfNotNull(string(element))
    }

    /** A creator list joined for display, e.g. "Chopin, Haskil". */
    fun joined(element: JsonElement?, limit: Int = 3): String? =
        strings(element).take(limit).takeIf { it.isNotEmpty() }?.joinToString(", ")

    /** Numbers that may arrive as strings or doubles. */
    fun int(element: JsonElement?): Int? =
        string(element)?.toDoubleOrNull()?.toInt()

    /** A boolean that may arrive as true, "true" or 1. */
    fun bool(element: JsonElement?): Boolean? = when (val raw = string(element)) {
        null -> null
        else -> raw.equals("true", ignoreCase = true) || raw == "1"
    }
}
