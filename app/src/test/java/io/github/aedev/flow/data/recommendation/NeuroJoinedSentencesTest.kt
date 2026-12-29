/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** A title that starts its next sentence with no space must not lend both words to one name ("Recipe!🍰Splendid"). */
class NeuroJoinedSentencesTest {
    private val tokenizer = NeuroTokenizer()

    private fun spelling(
        title: String,
        word: String,
    ): String {
        val key = tokenizer.keyOf(word)
        return NeuroDisplayForms.label(NeuroDisplayForms.record(emptyMap(), spellings(title, key)) { true }, key)
    }

    private fun spellings(
        title: String,
        key: String,
    ) = NeuroDisplayForms.spellingsIn(title, listOf(key), tokenizer)

    @Test
    fun `a sentence mark inside a word ends the name`() {
        assertThat(spelling("The best Pumpkin!Splendid dessert", "pumpkin")).isEqualTo("Pumpkin")
        assertThat(spelling("The best Pumpkin!Splendid dessert", "splendid")).isEqualTo("Splendid")
        assertThat(spelling("Is it a Laptop?Honest answer", "laptop")).isEqualTo("Laptop")
        assertThat(spelling("Is it a Laptop?!Honest answer", "laptop")).isEqualTo("Laptop")
        assertThat(spelling("New Laptop！Honest answer", "laptop")).isEqualTo("Laptop")
    }

    @Test
    fun `an emoji inside a word ends the name`() {
        assertThat(spelling("My Pumpkin🍰Splendid dessert", "pumpkin")).isEqualTo("Pumpkin")
        assertThat(spelling("My Pumpkin!🍰Splendid dessert", "pumpkin")).isEqualTo("Pumpkin")
        assertThat(spelling("My Pumpkin👍🏽Splendid dessert", "pumpkin")).isEqualTo("Pumpkin")
        assertThat(spelling("My Pumpkin👨‍🍳Splendid dessert", "splendid")).isEqualTo("Splendid")
        assertThat(spelling("My Pumpkin❤️Splendid dessert", "splendid")).isEqualTo("Splendid")
    }

    @Test
    fun `a spelling kept with both words is written as one`() {
        val key = tokenizer.keyOf("pumpkin")
        val kept = mapOf(key to DisplayForm("Pumpkin!🍰Splendid", votes = 3))

        assertThat(NeuroDisplayForms.label(NeuroDisplayForms.repaired(kept, tokenizer), key)).isEqualTo("Pumpkin")
    }

    @Test
    fun `no topic of such a title holds both words`() {
        val title = "My Pumpkin!🍰Splendid dessert"
        val topics = tokenizer.tokenize(title) + tokenizer.chunk(title).chunks.map { it.joinToString(" ") }

        assertThat(topics.filter { "pumpkin" in it && "splendid" in it }).isEmpty()
    }

    @Test
    fun `marks that belong to a name stay in it`() {
        assertThat(spelling("Learn Node.js today", "node.js")).isEqualTo("Node.js")
        assertThat(spelling("Learn C++ today", "c++")).isEqualTo("C++")
        assertThat(spelling("A Spider-Man story", "spider")).isEqualTo("Spider-Man")
    }
}
