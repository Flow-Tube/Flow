/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

/** Whether what the viewer did with a topic is enough to search YouTube for it (#2735). */
internal object NeuroQueryEvidence {
    private const val MATURE_INTERACTIONS = 50
    private const val SEARCH_SCORE = 1.2
    private const val REPEATED_SCORE = 0.5

    fun isMature(brain: UserBrain): Boolean = brain.totalInteractions > MATURE_INTERACTIONS

    fun earnsSearch(
        topic: String,
        evidence: TopicEvidence,
        matureBrain: Boolean,
    ): Boolean {
        if (isTurnedDown(evidence)) return false
        if (evidence.explicitSignals > 0) return true
        if (matureBrain && isOneVideoWord(topic, evidence)) return false
        return evidence.watchSignals >= 2 ||
            evidence.videoIds.size >= 2 ||
            evidence.positiveScore >= SEARCH_SCORE ||
            // Modest but repeated engagement: enough to earn scheduled rotation
            // slots for weak-tail interests (probation still damps their scores).
            (evidence.positiveSignals >= 2 && evidence.positiveScore >= REPEATED_SCORE)
    }

    /**
     * Exploration guesses at topics the viewer barely knows, so it asks less: a topic with no record
     * stays a fair guess, and one whose record shows a passing word or a turn down does not.
     */
    fun earnsExploration(
        topic: String,
        evidence: TopicEvidence?,
        matureBrain: Boolean,
    ): Boolean {
        if (evidence == null) return true
        if (isTurnedDown(evidence)) return false
        if (evidence.explicitSignals > 0) return true
        return !(matureBrain && isOneVideoWord(topic, evidence))
    }

    /** The viewer turned the topic down at least as often as they chose it. */
    fun isTurnedDown(evidence: TopicEvidence): Boolean =
        evidence.negativeSignals > 0 && evidence.negativeSignals >= evidence.positiveSignals

    /**
     * A single word only one video carried. One title can use a word in passing, and a full watch of
     * that video used to be enough to send the bare word to YouTube; a phrase names its subject.
     */
    fun isOneVideoWord(
        topic: String,
        evidence: TopicEvidence,
    ): Boolean = ' ' !in topic && evidence.videoIds.size < 2
}
