/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import org.junit.Test

/** A title word is a topic only where it names something, and it is learned as what it was watched as (#907). */
class NeuroTitleKeysTest {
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
        alone: (String) -> Boolean = { false },
    ): Map<String, Double> {
        val reading = NeuroTokenizer()
        reading.titleKeys = NeuroTitleKeys(reading)
        reading.standsAlone = alone
        return reading.extractFeatures(video(title), idf).topics
    }

    @Test
    fun `a verb between two things is no key of the title`() {
        val read = keys.of("I Built a Home Server From an Old Laptop")!!

        assertThat(read.words).containsAtLeast("home", "server", "laptop")
        assertThat(read.words).doesNotContain("built")
        assertThat(read.keeps("built") { true }).isFalse()
        assertThat(read.keeps("server") { false }).isTrue()
    }

    @Test
    fun `a group of two words is also the phrase it was watched as`() {
        assertThat(keys.of("I Built a Home Server From an Old Laptop")!!.phrases).contains("home server")
        assertThat(keys.of("My Sourdough Bread Failed Again")!!.phrases).containsExactly("sourdough bread")
    }

    @Test
    fun `the same word is a different phrase in a different title`() {
        val steak = keys.of("The Best Steak Sandwich in Texas")!!.phrases
        val scotia = keys.of("Nova Scotia's Biggest Sandwich")!!.phrases

        assertThat(steak).contains("steak sandwich")
        assertThat(scotia).containsExactly("nova scotia sandwich")
    }

    @Test
    fun `an everyday word that is a group alone is plain, a name is not`() {
        assertThat(keys.of("Life is Better Now")!!.plain).containsExactly("life")
        assertThat(keys.of("Kimi is Ready")!!.plain).isEmpty()
        assertThat(keys.of("Kimi is Ready")!!.words).containsExactly("kimi")
    }

    @Test
    fun `a plain word stays only when the viewer made it theirs`() {
        val read = keys.of("Life is Better Now")!!

        assertThat(read.keeps("life") { false }).isFalse()
        assertThat(read.keeps("life") { it == "life" }).isTrue()
    }

    @Test
    fun `an everyday word inside a phrase is not plain`() {
        assertThat(keys.of("I Built a Home Server From an Old Laptop")!!.plain).isEmpty()
    }

    @Test
    fun `a key of two words is held by its words`() {
        assertThat(keys.of("I Built a Home Server From an Old Laptop")!!.keeps("home server") { false }).isTrue()
        assertThat(keys.of("I Built a Home Server From an Old Laptop")!!.keeps("home cinema") { false }).isFalse()
    }

    @Test
    fun `a title the rules cannot read keeps every word`() {
        assertThat(keys.of("東京の朝ごはん")).isNull()
        assertThat(keys.of("!!!")).isNull()
        assertThat(keys.stored("東京の朝ごはん")).isEqualTo(tokenizer.tokenize("東京の朝ごはん"))
    }

    @Test
    fun `a watched row keeps the phrases before the words`() {
        assertThat(keys.stored("Sourdough Bread for Beginners")).containsExactly("sourdough bread", "sourdough", "bread").inOrder()
    }

    @Test
    fun `a title is read once`() {
        assertThat(keys.of("Sourdough Bread for Beginners")).isSameInstanceAs(keys.of("Sourdough Bread for Beginners"))
    }

    @Test
    fun `with title reading a title teaches its things and not the words around them`() {
        val learned = topics("I Built a Log Cabin in the Woods")

        assertThat(learned.keys).containsAtLeast("log", "cabin", "log cabin")
        assertThat(learned.keys).doesNotContain("built")
    }

    @Test
    fun `without title reading every word is learned as before`() {
        val learned = tokenizer.extractFeatures(video("I Built a Log Cabin in the Woods"), idf).topics

        assertThat(learned.keys).containsAtLeast("built", "log", "cabin")
        assertThat(learned.keys).doesNotContain("log cabin")
    }

    @Test
    fun `a phrase from one title weighs what a word does`() {
        val learned = topics("My Sourdough Bread Failed Again")

        assertThat(learned.getValue("sourdough bread")).isWithin(1e-9).of(learned.getValue("sourdough"))
    }

    @Test
    fun `an everyday word alone is learned only as a pick or a word the viewer keeps watching`() {
        assertThat(topics("Life is Better Now").keys).doesNotContain("life")
        assertThat(topics("Life is Better Now") { it == "life" }.keys).contains("life")
    }

    @Test
    fun `an everyday word that is a topic of the catalogue is learned alone`() {
        assertThat(topics("Cooking").keys).contains("cook")
    }

    @Test
    fun `a name alone is learned`() {
        assertThat(topics("Kimi is Ready").keys).containsExactly("kimi")
    }

    @Test
    fun `a title in another script is learned as before`() {
        val title = "東京の朝ごはん"

        assertThat(topics(title)).isEqualTo(tokenizer.extractFeatures(video(title), idf).topics)
    }
}
