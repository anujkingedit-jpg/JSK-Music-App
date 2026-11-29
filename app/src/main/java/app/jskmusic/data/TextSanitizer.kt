package app.jskmusic.data

/**
 * Clean-up for text coming out of the API.
 *
 * The upstream catalogue stores titles HTML-escaped and sometimes double-escaped,
 * so a song can arrive as `Shararat (From &amp;quot;Dhurandhar&amp;quot;)` or
 * `Rock &amp;amp; Roll`. Left alone this leaks straight into the UI and into
 * shared links. [clean] decodes until stable, normalises the typographic noise,
 * and collapses whitespace.
 */
object TextSanitizer {

    private val named = listOf(
        "&quot;" to "\"",
        "&apos;" to "'",
        "&lt;" to "<",
        "&gt;" to ">",
        "&amp;" to "&",
        "&#39;" to "'",
        "&#34;" to "\"",
        "&#x27;" to "'",
        "&nbsp;" to " "
    )

    /**
     * `(From "Dhurandhar")` -> `(From “Dhurandhar”)`.
     * The prefix is captured so it survives the rewrite — dropping it was a bug
     * the unit tests caught.
     */
    private val fromPattern = Regex("""\(\s*([Ff]rom)\s+["“']([^"”']+)["”']\s*\)""")

    fun clean(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        var text: String = raw
        repeat(3) {
            val decoded: String = decodeOnce(text)
            if (decoded == text) return@repeat
            text = decoded
        }
        text = fromPattern.replace(text) { match ->
            "(${match.groupValues[1]} \u201c${match.groupValues[2]}\u201d)"
        }
        return text.replace(Regex("\\s+"), " ").trim()
    }

    private fun decodeOnce(input: String): String {
        var text = input
        for ((entity, char) in named) {
            text = text.replace(entity, char, ignoreCase = true)
        }
        // Numeric references: &#39; / &#x2019;
        text = NUMERIC.replace(text) { match ->
            val raw = match.groupValues[1]
            val code = if (raw.startsWith("x", ignoreCase = true)) {
                raw.drop(1).toIntOrNull(16)
            } else {
                raw.toIntOrNull()
            }
            code?.takeIf { it in 0x20..0x10FFFF }?.let { String(Character.toChars(it)) } ?: match.value
        }
        return text
    }

    private val NUMERIC = Regex("""&#(x?[0-9a-fA-F]+);""")

    /** "Artist1, Artist2, Artist3" -> "Artist1, Artist2" (+n) for tight spaces. */
    fun summariseArtists(artists: String, max: Int = 2): String {
        val parts = artists.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        return when {
            parts.isEmpty() -> ""
            parts.size <= max -> parts.joinToString(", ")
            else -> parts.take(max).joinToString(", ") + " +" + (parts.size - max)
        }
    }
}

/** Convenience for the mapper layer. */
internal fun String?.cleaned(): String = TextSanitizer.clean(this)
