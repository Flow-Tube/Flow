/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

/**
 * Interests the viewer removed on Your taste. Removing is not blocking: videos on the topic are
 * still shown, and watching one afterwards teaches it again. Until then the topic stays out,
 * whatever would bring it back: learning the interests again from the watch history, an imported
 * history, or the brain of another linked device.
 */
internal object NeuroForgotten {
    /** The removals kept, newest first: the list a viewer cleans for years stays small. */
    const val MAX_KEPT = 500

    /** A watched video's topics as they may be learned, with the removed ones it teaches again. */
    class Learned(
        val topics: Map<String, Double>,
        val relearned: Set<String>,
    )

    /** [brain] without what it learned under [keys], each kept as removed at [now]. */
    fun forget(
        brain: UserBrain,
        keys: Set<String>,
        now: Long,
    ): UserBrain {
        if (keys.isEmpty()) return brain
        val all = brain.forgottenTopics + keys.associateWith { now }
        val kept =
            if (all.size <= MAX_KEPT) {
                all
            } else {
                all.entries
                    .sortedByDescending { it.value }
                    .take(MAX_KEPT)
                    .associate { it.key to it.value }
            }
        return without(brain, keys).copy(forgottenTopics = kept)
    }

    /** [brain] without the removed topics something brought back; [brain] itself when it holds none. */
    fun scrub(brain: UserBrain): UserBrain {
        val keys = brain.forgottenTopics.keys
        if (keys.isEmpty()) return brain
        val learned = sequenceOf(brain.globalVector, brain.recentVector).plus(brain.timeVectors.values).flatMap { it.topics.keys }
        return if ((learned + brain.topicEvidence.keys).any { it.isOf(keys) }) without(brain, keys) else brain
    }

    /**
     * [topics] of a video watched at [at]. A topic removed after that watch is left out; one
     * removed by then is learned again when the watch [counts], and is left out when it does not:
     * a tap or a few seconds are no sign the viewer wants it back.
     */
    fun learning(
        topics: Map<String, Double>,
        forgotten: Map<String, Long>,
        at: Long,
        counts: Boolean,
    ): Learned {
        if (forgotten.isEmpty() || topics.keys.none { it.isOf(forgotten.keys) }) return Learned(topics, emptySet())
        val relearned = HashSet<String>()
        val kept =
            topics.filterKeys { key ->
                val removedAt = forgotten[NeuroScoring.stripDomainTag(key)] ?: return@filterKeys true
                (counts && at >= removedAt).also { again -> if (again) relearned += NeuroScoring.stripDomainTag(key) }
            }
        return Learned(kept, relearned)
    }

    private fun String.isOf(keys: Set<String>): Boolean = NeuroScoring.stripDomainTag(this) in keys

    private fun without(
        brain: UserBrain,
        keys: Set<String>,
    ): UserBrain {
        fun ContentVector.cleaned() = if (topics.keys.none { it.isOf(keys) }) this else copy(topics = topics.filterKeys { !it.isOf(keys) })
        return brain.copy(
            globalVector = brain.globalVector.cleaned(),
            recentVector = brain.recentVector.cleaned(),
            timeVectors = brain.timeVectors.mapValues { (_, vector) -> vector.cleaned() },
            topicEvidence = brain.topicEvidence.filterKeys { !it.isOf(keys) },
            topicAffinities = brain.topicAffinities.filterKeys { pair -> pair.split('|').none { it.isOf(keys) } },
            channelTopicProfiles =
                brain.channelTopicProfiles.mapValues { (_, profile) ->
                    if (profile.keys.none { it.isOf(keys) }) profile else profile.filterKeys { !it.isOf(keys) }
                },
        )
    }
}
