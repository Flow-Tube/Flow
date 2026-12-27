package io.github.aedev.flow.data.local

/**
 * Which history entries count as videos to continue: the home shelf and the Continue watching widget
 * share it. Percentages compare `position * 100` with `duration * percent` in doubles, as SQLite
 * does, so History's query in [io.github.aedev.flow.data.local.dao.WatchHistoryDao] lists the same rows.
 */
object ContinueWatchingRule {
    fun isStarted(
        isShort: Boolean,
        positionMs: Long,
        durationMs: Long,
    ): Boolean = !isShort && durationMs > 0 && positionMs * 100.0 >= durationMs * MIN_PERCENT.toDouble()

    fun isUnfinished(
        positionMs: Long,
        durationMs: Long,
    ): Boolean = durationMs <= 0 || positionMs * 100.0 <= durationMs * MAX_PERCENT.toDouble()

    fun canContinue(
        isShort: Boolean,
        positionMs: Long,
        durationMs: Long,
    ): Boolean = isStarted(isShort, positionMs, durationMs) && isUnfinished(positionMs, durationMs)

    /**
     * What the Home shelf lists, and History's Unfinished chip with it (#2844). With [hideWatched] a
     * video is finished at the viewer's [threshold], since the feed then hides it as watched; without
     * it, past [MAX_PERCENT].
     */
    fun isListed(
        isShort: Boolean,
        positionMs: Long,
        durationMs: Long,
        hideWatched: Boolean,
        threshold: WatchedThreshold,
    ): Boolean =
        isStarted(isShort, positionMs, durationMs) &&
            if (hideWatched) !threshold.isWatched(positionMs, durationMs) else isUnfinished(positionMs, durationMs)

    /** [isListed] as bounds for the History query, which applies the same comparisons in SQL. */
    internal fun listedBounds(
        hideWatched: Boolean,
        threshold: WatchedThreshold,
    ): UnfinishedBounds =
        UnfinishedBounds(
            startedPercent = MIN_PERCENT,
            hideWatched = hideWatched,
            finishedPercent = if (hideWatched) threshold.minPercent else MAX_PERCENT,
            finishedRemainingMs = if (hideWatched) threshold.maxRemainingMs else Long.MAX_VALUE,
        )

    private const val MIN_PERCENT = 3f
    private const val MAX_PERCENT = 90f
}

/**
 * [ContinueWatchingRule.isListed] for one query: a row is listed when it is not a Short, has reached
 * [startedPercent], and is not finished. With [hideWatched] finished means at least [finishedPercent]
 * with at most [finishedRemainingMs] left; otherwise above [finishedPercent].
 */
internal data class UnfinishedBounds(
    val startedPercent: Float,
    val hideWatched: Boolean,
    val finishedPercent: Float,
    val finishedRemainingMs: Long,
)
