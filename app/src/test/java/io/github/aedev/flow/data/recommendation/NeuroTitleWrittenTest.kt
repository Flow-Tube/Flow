/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import org.junit.Test

/** Only what a title wrote is learned as a phrase, and a name the rules left out can still count (#907). */
class NeuroTitleWrittenTest {
    private val tokenizer = NeuroTokenizer()
    private val keys = NeuroTitleKeys(tokenizer)
    private val idf = IdfSnapshot(emptyMap(), 0)

    private fun video(title: String) =
        Video(
            id = title,
            title = title,
            channelName = "",
            channelId = "",
            thumbnailUrl = "",
            duration = 600,
            viewCount = 0L,
            uploadDate = "",
        )

    private fun topics(
        title: String,
        elsewhere: Set<String> = emptySet(),
    ): Map<String, Double> {
        val reading = NeuroTokenizer()
        reading.titleKeys = NeuroTitleKeys(reading)
        reading.namedElsewhere = elsewhere::contains
        return reading.extractFeatures(video(title), idf).topics
    }

    @Test
    fun `a phrase the rules joined from two places is read and not written`() {
        val read = keys.of("The World's Best Sandwich")!!

        assertThat(read.phrases).contains("world sandwich")
        assertThat(read.written).isEmpty()
        assertThat(read.words).containsExactly("world", "sandwich")
    }

    @Test
    fun `a phrase the title wrote is written`() {
        assertThat(keys.of("Kimi Deck Review")!!.written).containsExactly("kimi deck")
        assertThat(keys.of("iPhone 17 Pro Max Review")!!.written).contains("iphon pro max")
        assertThat(keys.of("The Best Steak Sandwich in Texas")!!.written).containsExactly("steak sandwich")
    }

    @Test
    fun `keys built by hand count every phrase as written`() {
        assertThat(TitleKeys(setOf("kimi", "deck"), emptySet(), listOf("kimi deck")).written).containsExactly("kimi deck")
    }

    @Test
    fun `only a written phrase is learned`() {
        assertThat(topics("The World's Best Sandwich").keys).doesNotContain("world sandwich")
        assertThat(topics("The World's Best Sandwich").keys).containsAtLeast("world", "sandwich")
        assertThat(topics("Kimi Deck Review").keys).contains("kimi deck")
    }

    @Test
    fun `a watched row keeps only what the title wrote`() {
        assertThat(keys.stored("The World's Best Sandwich")).containsExactly("world", "sandwich").inOrder()
        assertThat(keys.stored("Kimi Deck Review")).containsExactly("kimi deck", "kimi", "deck").inOrder()
    }

    @Test
    fun `a word outside the noun groups that is no everyday word is kept aside`() {
        val read = keys.of("Open Source Tools You Should Try")!!

        assertThat(read.others).containsExactly("tool")
        assertThat(read.words).doesNotContain("tool")
    }

    @Test
    fun `an everyday word outside the groups is not kept aside`() {
        assertThat(keys.of("Kimi Just Changed Everything Again")!!.others).isEmpty()
        assertThat(keys.of("I Built a Home Server From an Old Laptop")!!.others).isEmpty()
    }

    @Test
    fun `a word kept aside is learned only when the viewer's other titles name it`() {
        assertThat(topics("Open Source Tools You Should Try").keys).doesNotContain("tool")
        assertThat(topics("Open Source Tools You Should Try", elsewhere = setOf("tool")).keys).contains("tool")
    }

    @Test
    fun `an everyday word outside the groups is never learned, whatever other titles hold`() {
        val learned = topics("I Built a Home Server From an Old Laptop", elsewhere = setOf("built", "home"))

        assertThat(learned.keys).doesNotContain("built")
        assertThat(learned.keys).contains("home server")
    }

    @Test
    fun `a title with doubled spaces is read`() {
        assertThat(keys.of("Building  a Home Server   From an Old Laptop")!!.written).containsExactly("home server", "old laptop")
    }
}
