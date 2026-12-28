package io.github.aedev.flow.data.subscriptions

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.transformWhile

/**
 * Lets one subscription refresh run at a time. The screen, the startup pass and the worker can all
 * ask within the same second: a later one follows the refresh already running, then fetches only
 * the channels that one did not cover (#3022).
 */
internal class SubscriptionRefreshQueue {
    private class Running(
        val channelIds: Set<String>,
    ) {
        val progress = MutableStateFlow<SubscriptionFeedRefreshProgress?>(null)
    }

    private val running = MutableStateFlow<Running?>(null)

    val isRunning: Boolean get() = running.value != null

    /**
     * Runs [work] for the channels of [plan] no other refresh covers, passing every step to [emit].
     * Returns what [work] ended with, or null when another refresh covered the whole plan.
     */
    suspend fun run(
        plan: SubscriptionRefreshPlan,
        emit: suspend (SubscriptionFeedRefreshProgress) -> Unit,
        work: suspend (
            plan: SubscriptionRefreshPlan,
            publish: suspend (SubscriptionFeedRefreshProgress) -> Unit,
        ) -> SubscriptionFeedRefreshProgress,
    ): SubscriptionFeedRefreshProgress? {
        var left = plan
        var failures = emptyMap<String, String?>()
        while (!left.isEmpty) {
            val mine = Running(left.channelIds.toHashSet())
            if (running.compareAndSet(null, mine)) {
                return try {
                    work(left) { progress ->
                        mine.progress.value = progress
                        emit(progress.withFailures(failures))
                    }.withFailures(failures)
                } finally {
                    running.value = null
                }
            }
            val other = running.value ?: continue
            val uncovered = left.without(other.channelIds)
            follow(other, untilReleased = !uncovered.isEmpty) { progress ->
                emit(if (uncovered.isEmpty) progress else progress.copy(finished = false))
            }
            val end = other.progress.value
            // A refresh that was cancelled or failed covered nothing for certain, so nothing is taken off.
            if (end?.finished == true) {
                val asked = left.channelIds.toHashSet()
                failures = failures + end.failedChannelIds.filter { it in asked }.associateWith { end.failedChannelReasons[it] }
                left = uncovered
            }
        }
        return null
    }

    private suspend fun follow(
        other: Running,
        untilReleased: Boolean,
        emit: suspend (SubscriptionFeedRefreshProgress) -> Unit,
    ) {
        combine(running, other.progress) { current, progress -> (current === other) to progress }
            .transformWhile<_, SubscriptionFeedRefreshProgress> { (active, progress) ->
                if (progress != null) emit(progress)
                active && (untilReleased || progress?.finished != true)
            }.distinctUntilChanged()
            .collect { emit(it) }
    }
}

private fun SubscriptionFeedRefreshProgress.withFailures(earlier: Map<String, String?>): SubscriptionFeedRefreshProgress =
    if (earlier.isEmpty()) {
        this
    } else {
        copy(
            failedChannelIds = earlier.keys + failedChannelIds,
            failedChannelReasons = earlier.mapNotNull { (id, reason) -> reason?.let { id to it } }.toMap() + failedChannelReasons,
        )
    }
