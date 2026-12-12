/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

/**
 * "Seen enough for now" (#1388): a subject the viewer asked to see less of for a while. It rests
 * for the first half of [WINDOW_MS], comes back one card a page for the second half, and is then
 * forgotten. The taste vectors never change, so the interest is as strong as before afterwards.
 */
internal object NeuroCooldown {
    const val WINDOW_MS = 7L * 24L * 60L * 60L * 1000L
    private const val MAX_SUBJECTS = 40
    private const val RESTING_STRENGTH = 0.5

    /** 1 when just cooled, falling to 0 at the end of the window. */
    fun strength(
        cooledAt: Long,
        now: Long,
    ): Double = (1.0 - (now - cooledAt).toDouble() / WINDOW_MS).coerceIn(0.0, 1.0)

    /** What a video is about, as the key its strongest topic has. */
    fun subjectOf(vector: ContentVector): String? =
        vector.topics
            .maxByOrNull { it.value }
            ?.key
            ?.let(NeuroScoring::stripDomainTag)
            ?.takeIf(NeuroText::isTopicSized)

    fun cool(
        current: Map<String, Long>,
        subject: String,
        now: Long,
    ): Map<String, Long> {
        val kept = current.filterValues { strength(it, now) > 0.0 } + (subject to now)
        if (kept.size <= MAX_SUBJECTS) return kept
        return kept.entries
            .sortedByDescending { it.value }
            .take(MAX_SUBJECTS)
            .associate { it.key to it.value }
    }

    fun active(
        cooled: Map<String, Long>,
        now: Long,
    ): Map<String, Double> = cooled.mapValues { strength(it.value, now) }.filterValues { it > 0.0 }

    /** How many cards on the subject one page of Home takes. */
    fun pageLimit(strength: Double): Int = if (strength >= RESTING_STRENGTH) 0 else 1
}

/** The subjects cooling down at one moment, found in a title or a search by its words. */
class CooledSubjects internal constructor(
    private val strengths: Map<String, Double>,
    private val wordKeys: (String) -> Set<String>,
) {
    private val words = strengths.keys.associateWith { it.split(' ') }

    val isEmpty: Boolean get() = strengths.isEmpty()

    /** The cooled subject [text] is about, the most recently cooled when it names several. */
    fun subjectOf(text: String): String? {
        if (isEmpty) return null
        val keys = wordKeys(text)
        return words.entries
            .filter { (_, subject) -> keys.containsAll(subject) }
            .maxByOrNull { strengths.getValue(it.key) }
            ?.key
    }

    fun pageLimit(subject: String): Int = NeuroCooldown.pageLimit(strengths[subject] ?: 0.0)

    fun isResting(text: String): Boolean = subjectOf(text)?.let { pageLimit(it) == 0 } ?: false

    companion object {
        val NONE = CooledSubjects(emptyMap()) { emptySet() }
    }
}
