/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import kotlin.math.sqrt

/**
 * A second way past a lane's relevance floor (#907). The overlap score is divided by everything the viewer is
 * into, so a video about one of their stronger interests can still fall under the floor, and a joined
 * phrase ("anime recap") shares nothing with the word it is built on ("anime").
 */
internal object NeuroStrongInterest {
    /** The weight an interest needs: about the strongest tenth of a full set of interests. */
    const val INTEREST = 0.1

    /** The part of the video the key has to carry, so a passing mention does not count. */
    const val SHARE = 0.2

    /** Loose words ("world", "science") stay with the overlap score, which already counts them for little. */
    const val SPECIFICITY = 0.7

    fun carries(
        user: NeuroVectorMath.PreparedVector,
        content: ContentVector,
        specificity: ((String) -> Double)? = null,
    ): Boolean {
        val topics = content.topics
        val length = sqrt(topics.values.sumOf { it * it })
        if (length <= 0.0) return false
        val needed = SHARE * length
        return topics.any { (key, value) ->
            value >= needed && isStrong(user.vector.topics, key) && (specificity?.invoke(key) ?: 1.0) >= SPECIFICITY
        }
    }

    private fun isStrong(
        interests: Map<String, Double>,
        key: String,
    ): Boolean =
        (interests[key] ?: 0.0) >= INTEREST ||
            (' ' in key && key.split(' ').any { word -> (interests[word] ?: 0.0) >= INTEREST })
}
