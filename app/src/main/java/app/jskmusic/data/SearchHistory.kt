package app.jskmusic.data

import android.content.Context

/** Recent search terms, newest first, capped so the list stays useful. */
class SearchHistory(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("jsk_search", Context.MODE_PRIVATE)

    fun recent(): List<String> =
        prefs.getString(KEY, null)
            ?.split("\n")
            ?.filter { it.isNotBlank() }
            .orEmpty()

    fun add(term: String) {
        val clean = term.trim()
        if (clean.length < 2) return
        val updated = (listOf(clean) + recent().filterNot { it.equals(clean, ignoreCase = true) })
            .take(MAX)
        prefs.edit().putString(KEY, updated.joinToString("\n")).apply()
    }

    fun clear() = prefs.edit().remove(KEY).apply()

    private companion object {
        const val KEY = "recent"
        const val MAX = 12
    }
}
