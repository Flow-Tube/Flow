/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** When a topic has earned a search of its own (#2735). */
class NeuroQueryEvidenceTest {
    private val oneFullWatch =
        TopicEvidence(positiveSignals = 2, watchSignals = 1, positiveScore = 1.7, videoIds = setOf("a"), channelIds = setOf("c"))
    private val twoVideos = oneFullWatch.copy(positiveSignals = 4, watchSignals = 2, positiveScore = 3.4, videoIds = setOf("a", "b"))

    @Test
    fun `one watched video does not make a bare word a search for a viewer with history`() {
        assertThat(NeuroQueryEvidence.earnsSearch("regatta", oneFullWatch, matureBrain = true)).isFalse()
    }

    @Test
    fun `a second video with the word makes it a search`() {
        assertThat(NeuroQueryEvidence.earnsSearch("regatta", twoVideos, matureBrain = true)).isTrue()
    }

    @Test
    fun `watching the same video twice is still one video`() {
        val rewatched = oneFullWatch.copy(positiveSignals = 4, watchSignals = 2, positiveScore = 3.4)

        assertThat(NeuroQueryEvidence.earnsSearch("regatta", rewatched, matureBrain = true)).isFalse()
    }

    @Test
    fun `a phrase from one video keeps today's rule`() {
        assertThat(NeuroQueryEvidence.earnsSearch("sailing regatta", oneFullWatch, matureBrain = true)).isTrue()
    }

    @Test
    fun `a new viewer keeps today's rule, so the first watches still give searches`() {
        assertThat(NeuroQueryEvidence.earnsSearch("regatta", oneFullWatch, matureBrain = false)).isTrue()
    }

    @Test
    fun `a like, a save or a typed search is enough for one word`() {
        val liked = oneFullWatch.copy(explicitSignals = 1)
        val typed = TopicEvidence(positiveSignals = 1, explicitSignals = 1, positiveScore = 1.0)

        assertThat(NeuroQueryEvidence.earnsSearch("regatta", liked, matureBrain = true)).isTrue()
        assertThat(NeuroQueryEvidence.earnsSearch("regatta", typed, matureBrain = true)).isTrue()
    }

    @Test
    fun `a topic turned down as often as chosen is not searched`() {
        val turnedDown = twoVideos.copy(negativeSignals = 4)

        assertThat(NeuroQueryEvidence.isTurnedDown(turnedDown)).isTrue()
        assertThat(NeuroQueryEvidence.earnsSearch("regatta", turnedDown, matureBrain = true)).isFalse()
        assertThat(NeuroQueryEvidence.earnsSearch("sailing regatta", turnedDown, matureBrain = false)).isFalse()
        assertThat(NeuroQueryEvidence.earnsSearch("regatta", turnedDown.copy(explicitSignals = 1), matureBrain = true)).isFalse()
    }

    @Test
    fun `a topic chosen more often than turned down is still searched`() {
        val mostlyWanted = twoVideos.copy(negativeSignals = 3)

        assertThat(NeuroQueryEvidence.isTurnedDown(mostlyWanted)).isFalse()
        assertThat(NeuroQueryEvidence.earnsSearch("regatta", mostlyWanted, matureBrain = true)).isTrue()
    }

    @Test
    fun `no rejection is not a turn down`() {
        assertThat(NeuroQueryEvidence.isTurnedDown(TopicEvidence())).isFalse()
    }

    @Test
    fun `thin evidence earns nothing, as before`() {
        val oneClick = TopicEvidence(positiveSignals = 1, positiveScore = 0.2, videoIds = setOf("a"))

        assertThat(NeuroQueryEvidence.earnsSearch("sailing regatta", oneClick, matureBrain = true)).isFalse()
        assertThat(NeuroQueryEvidence.earnsSearch("sailing regatta", oneClick, matureBrain = false)).isFalse()
    }

    @Test
    fun `exploration skips a passing word and a turned-down topic for a viewer with history`() {
        assertThat(NeuroQueryEvidence.earnsExploration("regatta", oneFullWatch, matureBrain = true)).isFalse()
        assertThat(NeuroQueryEvidence.earnsExploration("regatta", twoVideos, matureBrain = true)).isTrue()
        assertThat(NeuroQueryEvidence.earnsExploration("sailing regatta", null, matureBrain = true)).isTrue()
        assertThat(
            NeuroQueryEvidence.earnsExploration("sailing regatta", twoVideos.copy(negativeSignals = 4), matureBrain = true),
        ).isFalse()
    }

    @Test
    fun `exploration still guesses at a topic nothing is recorded about`() {
        assertThat(NeuroQueryEvidence.earnsExploration("regatta", null, matureBrain = true)).isTrue()
        assertThat(NeuroQueryEvidence.earnsExploration("sailing regatta", null, matureBrain = true)).isTrue()
    }

    @Test
    fun `exploration is unchanged for a new viewer`() {
        assertThat(NeuroQueryEvidence.earnsExploration("regatta", null, matureBrain = false)).isTrue()
        assertThat(NeuroQueryEvidence.earnsExploration("regatta", oneFullWatch, matureBrain = false)).isTrue()
    }

    @Test
    fun `a viewer has history past fifty interactions`() {
        assertThat(NeuroQueryEvidence.isMature(UserBrain(totalInteractions = 50))).isFalse()
        assertThat(NeuroQueryEvidence.isMature(UserBrain(totalInteractions = 51))).isTrue()
    }
}
