package io.github.aedev.flow.data.local

/** Which history entries count as videos to continue: the home shelf and the Continue watching widget share it. */
object ContinueWatchingRule {
    fun isStarted(
        isShort: Boolean,
        positionMs: Long,
        durationMs: Long,
    ): Boolean = !isShort && percentage(positionMs, durationMs) >= MIN_PERCENT

    fun isUnfinished(
        positionMs: Long,
        durationMs: Long,
    ): Boolean = percentage(positionMs, durationMs) <= MAX_PERCENT

    fun canContinue(
        isShort: Boolean,
        positionMs: Long,
        durationMs: Long,
    ): Boolean = isStarted(isShort, positionMs, durationMs) && isUnfinished(positionMs, durationMs)

    private fun percentage(
        positionMs: Long,
        durationMs: Long,
    ): Float = if (durationMs > 0) positionMs.toFloat() / durationMs.toFloat() * 100f else 0f

    private const val MIN_PERCENT = 3f
    private const val MAX_PERCENT = 90f
}
