/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 *
 * This recommendation algorithm (FlowNeuroEngine) is the intellectual property
 * of the Flow project. Any use of this code in other projects must
 * explicitly credit "Flow Android Client" and link back to the original repository.
 */

package io.github.aedev.flow.data.recommendation

import kotlin.math.exp

/** How a viewer's evidence about a subject, as [NeuroVectorMath.learn] counts it, becomes and stops being weight. */
internal object NeuroEvidence {
    /** An abandoned view takes back this share of what a full watch of the same video would add. */
    const val SKIP_SHARE = 0.3

    /** A subject this many different videos brought is a recurring one. */
    const val RECURRING_VIDEOS = 3

    /** How much of the weight its evidence stands for a recurring subject is raised back to. */
    const val FLOOR_SHARE = 0.5

    /** How many of a video's strongest topics its evidence is booked under. */
    const val TOP_TOPICS = 5

    private const val MAX_WEIGHT = 0.999999

    /**
     * How much of a skip an abandoned view counts as. One the viewer picked is a whole one. One the player
     * started by itself was nobody's choice, so it grows with the share played up to where a watch begins.
     */
    fun skipShare(
        percentWatched: Float,
        viewerChose: Boolean,
    ): Double = if (viewerChose) 1.0 else (percentWatched / NeuroSubjects.WATCHED_SHARE).toDouble().coerceIn(0.0, 1.0)

    /** The weight [evidence] (1 = a full watch of a video on that topic alone) stands for on [horizon]. */
    fun weightOf(
        evidence: Double,
        horizon: NeuroVectorMath.Horizon,
    ): Double = 1.0 - exp(-evidence.coerceAtLeast(0.0) / horizon.saturation)

    /**
     * What an abandoned view takes back, in the same evidence [NeuroVectorMath.learn] adds: [strength]
     * of a full watch off each topic of the video the vector already holds. A view given up early says
     * more about that video than about its subject, so it must cost less than a watch gives: taking a
     * fixed amount off every topic instead let one sampled video undo several watched ones.
     */
    fun unlearn(
        current: ContentVector,
        video: ContentVector,
        strength: Double,
        horizon: NeuroVectorMath.Horizon,
    ): ContentVector {
        if (strength <= 0.0) return current
        val topics = HashMap(current.topics)
        video.topics.forEach { (key, share) ->
            val weight = topics[key] ?: return@forEach
            val left = 1.0 - (1.0 - weight.coerceAtMost(MAX_WEIGHT)) * exp(strength * share / horizon.saturation)
            if (left >= NeuroVectorMath.EVIDENCE_PRUNE_THRESHOLD) topics[key] = left else topics.remove(key)
        }
        return current.copy(topics = topics)
    }

    /**
     * A subject several different videos brought keeps at least a share of the weight its evidence
     * stands for, each time the viewer opens another video on it. Opens and sampled views add too
     * little to last on their own, and abandoned views take weight back, so a subject chosen fifty
     * times could sit at zero while one video replayed a few times outweighed it. One video played
     * again and again is no such subject, and one the viewer blocked ([blocked]) stays out.
     * A vector nothing was taken from already sits above the floor.
     */
    fun raiseToEvidence(
        vector: ContentVector,
        video: ContentVector,
        evidence: Map<String, TopicEvidence>,
        blocked: Set<String> = emptySet(),
    ): ContentVector {
        var raised: MutableMap<String, Double>? = null
        video.topics.entries
            .sortedByDescending { it.value }
            .take(TOP_TOPICS)
            .forEach { (key, share) ->
                val topic = NeuroScoring.stripDomainTag(key)
                if (topic in blocked) return@forEach
                val seen = evidence[topic] ?: return@forEach
                if (seen.videoIds.size < RECURRING_VIDEOS) return@forEach
                val own = vector.topics[key] ?: 0.0
                val floor = weightOf(seen.positiveScore * share * FLOOR_SHARE, NeuroVectorMath.LONG_TERM)
                if (floor < NeuroVectorMath.TOPIC_PRUNE_THRESHOLD || floor <= own) return@forEach
                // Evidence is booked per word, whatever sense the title gave it: only the word's main sense is raised.
                if (vector.topics.any { (other, weight) -> other != key && weight > own && NeuroScoring.stripDomainTag(other) == topic }) {
                    return@forEach
                }
                (raised ?: vector.topics.toMutableMap().also { raised = it })[key] = floor
            }
        return raised?.let { vector.copy(topics = it) } ?: vector
    }
}
