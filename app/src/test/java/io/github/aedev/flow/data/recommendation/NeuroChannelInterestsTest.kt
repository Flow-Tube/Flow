/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** A channel's name is no interest; what the channel makes is (#907). */
class NeuroChannelInterestsTest {
    private fun watch(
        by: String,
        vararg words: String,
        share: Float = 0.9f,
        tags: List<String> = emptyList(),
    ) = NeuroContentStore.StoredWatch(emptyList(), share, 1L, words.toList(), tags, by)

    private val others = List(15) { watch("boardroom", "chess", "open") } + watch("boardroom", "chess", "challenge")
    private val grill =
        listOf(
            watch("grillhous", "grillhous", "rib", "challenge"),
            watch("grillhous", "grillhous", "brisket", "challenge"),
            watch("grillhous", "grillhous", "wing", "challenge"),
            watch("grillhous", "grillhous", "tour"),
        )

    @Test
    fun `a key that is the channel's own name in its titles is that channel's name`() {
        val channels = NeuroChannelInterests.of(grill + others)

        assertThat(channels.names).containsExactly("grillhous", "grillhous")
    }

    @Test
    fun `what most of the channel's videos share and the history rarely holds is what it makes`() {
        val channels = NeuroChannelInterests.of(grill + others)

        assertThat(channels.makes).containsExactly("grillhous", listOf("challenge"))
        assertThat(channels.inPlaceOf("grillhous")).containsExactly("challenge")
        assertThat(channels.inPlaceOf("chess")).isEmpty()
    }

    @Test
    fun `a word the whole history holds is not what the channel makes`() {
        val everywhere = (grill + others).map { it.copy(words = it.words + "video") }

        assertThat(NeuroChannelInterests.of(everywhere).inPlaceOf("grillhous")).containsExactly("challenge")
    }

    @Test
    fun `a phrase the channel makes stands for the words in it`() {
        val platters =
            List(3) { watch("grillhous", "grillhous", "platter challenge", "platter", "challenge") } +
                watch("grillhous", "grillhous", "tour")

        assertThat(NeuroChannelInterests.of(platters + others).inPlaceOf("grillhous")).containsExactly("platter challenge")
    }

    @Test
    fun `no more than two things stand for a channel`() {
        val three = List(3) { watch("grillhous", "grillhous", "rib", "smoke", "pit") }

        assertThat(NeuroChannelInterests.of(three + others).inPlaceOf("grillhous")).containsExactly("pit", "rib").inOrder()
    }

    @Test
    fun `a run of a longer channel name is its name, one word of it is not`() {
        val peak =
            listOf(
                watch("north peak outdoor", "north peak", "outdoor", "tent"),
                watch("north peak outdoor", "north peak", "outdoor", "stove"),
            )

        assertThat(NeuroChannelInterests.of(peak + others).names).containsExactly("north peak", "north peak outdoor")
    }

    @Test
    fun `a name other channels' titles hold as often is the topic`() {
        val kettle =
            listOf(
                watch("kettl", "kettl", "review"),
                watch("kettl", "kettl", "repair"),
                watch("boardroom", "kettl", "chess"),
                watch("boardroom", "kettl", "open"),
            )

        assertThat(NeuroChannelInterests.of(kettle).names).isEmpty()
    }

    @Test
    fun `one title does not name a channel`() {
        assertThat(NeuroChannelInterests.of(grill.take(1) + others).names).isEmpty()
    }

    @Test
    fun `a channel with few watched videos is named and makes nothing`() {
        val channels = NeuroChannelInterests.of(grill.take(2) + others)

        assertThat(channels.names).containsKey("grillhous")
        assertThat(channels.makes).isEmpty()
    }

    @Test
    fun `videos sampled and left name the channel and say nothing of what it makes`() {
        val channels = NeuroChannelInterests.of(grill.map { it.copy(share = 0.05f) } + others)

        assertThat(channels.names).containsKey("grillhous")
        assertThat(channels.makes).isEmpty()
    }

    @Test
    fun `the creator's tags say what the channel makes`() {
        val tagged = List(3) { watch("grillhous", "grillhous", "night $it", tags = listOf("Food Challenge")) }

        val channels = NeuroChannelInterests.of(tagged + others) { tag -> listOf(tag.lowercase()) }

        assertThat(channels.inPlaceOf("grillhous")).containsExactly("food challenge")
    }

    @Test
    fun `rows that do not say who made them name nothing`() {
        assertThat(NeuroChannelInterests.of(grill.map { it.copy(by = "") } + others).names).isEmpty()
    }

    @Test
    fun `a key the viewer picked is never taken for a name`() {
        val channels = NeuroChannelInterests.of(grill + others)

        assertThat(channels.without(setOf("grillhous")).names).isEmpty()
        assertThat(channels.without(setOf("chess"))).isSameInstanceAs(channels)
    }
}
