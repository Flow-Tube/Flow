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

/**
 * Files a related seed under the interest group its title belongs to, once the interests were learned
 * again from watched titles. The first word of a title is no interest: filed by it, every odd video was
 * a group of its own and took a seed's place from the viewer's real subjects (#907).
 */
internal object NeuroSeedGroups {
    /** The one lot of the seeds no interest group holds. */
    const val UNFILED = "seed:unfiled"

    /** A title word outside the subject files a seed only under an interest this strong, as the word rule always asked. */
    private const val MIN_WORD_WEIGHT = 0.05

    /**
     * The group of the strongest of [subjectKeys] that an interest group holds, else of the strongest of
     * the title's other [words], else [UNFILED].
     */
    fun groupOf(
        subjectKeys: List<String>,
        words: List<String>,
        groupOfKey: (String) -> String?,
        weightOf: (String) -> Double,
    ): String {
        fun strongest(
            keys: List<String>,
            floor: Double,
        ) = keys.filter { groupOfKey(it) != null && weightOf(it) >= floor }.maxByOrNull(weightOf)?.let(groupOfKey)
        return strongest(subjectKeys, 0.0) ?: strongest(words, MIN_WORD_WEIGHT) ?: UNFILED
    }
}
