package app.jskmusic.playback

/**
 * Turns a burst of playback failures into a single, honest decision.
 *
 * Playback can fail for reasons the user cannot see: a dead CDN, an expired
 * signed URL, an unsupported codec. When several songs in a row fail, offering
 * "retry" is a lie — something structural is wrong. The watchdog reports that
 * once, so the app can turn off an optional effect that might be responsible
 * instead of leaving the user with silent, broken playback.
 *
 * Pure logic, no Android types: this is the part worth testing.
 */
class PlaybackWatchdog(private val threshold: Int = 3) {
    private val failures = ArrayDeque<Long>()

    /** Records a failure at [nowMs] and says whether the kill switch should trip. */
    fun recordFailure(nowMs: Long): Boolean {
        failures.addLast(nowMs)
        // Only failures close together count; a failure an hour ago is irrelevant.
        while (failures.isNotEmpty() && nowMs - failures.first() > SPAN_MS) {
            failures.removeFirst()
        }
        return failures.size >= threshold
    }

    /** A track that plays for a while clears the slate. */
    fun recordSuccess() = failures.clear()

    fun reset() = failures.clear()

    val failureCount: Int get() = failures.size

    private companion object {
        const val SPAN_MS = 60_000L
    }
}
