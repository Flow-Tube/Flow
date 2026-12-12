/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The subject "Mark as repetitive" rests is the one the title is about (#1388). Titles are invented. */
class NeuroCardSubjectTest {
    private val subjects = NeuroCardSubjects(NeuroTokenizer())

    private fun subject(title: String) = subjects.fromTitle(title)

    private fun rests(
        marked: String,
        other: String,
    ): Boolean = subjects.keysIn(other).containsAll(subject(marked)!!.key.split(' '))

    @Test
    fun `a product review is about the product, with its number`() {
        val subject = subject("OnePlus 14 review: worth upgrading")

        assertThat(subject?.label).isEqualTo("OnePlus 14")
        assertThat(subject?.key).isEqualTo("oneplus 14")
    }

    @Test
    fun `the same product in another video rests and its sibling does not`() {
        val marked = "OnePlus 14 review: worth upgrading"

        assertThat(rests(marked, "I used the OnePlus 14 for 30 days")).isTrue()
        assertThat(rests(marked, "OnePlus 14 vs Pixel 11: camera test")).isTrue()
        assertThat(rests(marked, "OnePlus 13 long term review")).isFalse()
        assertThat(rests(marked, "Is it worth upgrading your laptop?")).isFalse()
    }

    @Test
    fun `a name before a dash is the subject`() {
        assertThat(subject("Bill Burr - Full Special 2026")?.label).isEqualTo("Bill Burr")
        assertThat(subject("Taylor Swift - Anti-Hero (Official Music Video)")?.label).isEqualTo("Taylor Swift")
    }

    @Test
    fun `a game title is the subject whatever follows the colon`() {
        val marked = "Elden Ring: Shadow of the Erdtree - All Bosses Ranked"

        assertThat(subject(marked)?.label).isEqualTo("Elden Ring")
        assertThat(rests(marked, "Elden Ring speedrun world record 58:12")).isTrue()
        assertThat(rests(marked, "Ring doorbell review")).isFalse()
    }

    @Test
    fun `a frame around the subject comes off`() {
        assertThat(subject("The truth about intermittent fasting")?.key).isEqualTo("intermitt fast")
        assertThat(subject("Kotlin coroutines tutorial")?.label).isEqualTo("Kotlin coroutines")
        assertThat(subject("Tesla Model Y 2026 full review")?.label).isEqualTo("Tesla Model Y")
    }

    @Test
    fun `a single name that is not an everyday word is a subject`() {
        assertThat(subject("Minecraft but every block is random")?.key).isEqualTo("minecraft")
    }

    @Test
    fun `one everyday word takes the group it belongs to`() {
        assertThat(subject("Engines built by Rolls Royce for Fighter Jets")?.label).isEqualTo("Rolls Royce Engines")
        assertThat(subject("The History of Japan")?.key).isEqualTo("japan history")
        assertThat(rests("The History of Japan", "A brief history of France")).isFalse()
    }

    @Test
    fun `one everyday word with nothing beside it is no subject`() {
        assertThat(subject("Cars")).isNull()
        assertThat(subject("My life")).isNull()
    }

    @Test
    fun `a long subject keeps its first three words so other titles can match`() {
        val subject = subject("Elden Ring speedrun world record 58:12")

        assertThat(subject?.key).isEqualTo("elden ring speedrun")
        assertThat(subject?.label).isEqualTo("Elden Ring speedrun")
    }

    @Test
    fun `a name the tokenizer keeps whole is matched word by word`() {
        val marked = "Lofi hip hop radio - beats to relax/study to"

        assertThat(subject(marked)?.key).isEqualTo("lofi hip hop")
        assertThat(rests(marked, "1 hour of lofi hip hop for coding")).isTrue()
    }

    @Test
    fun `a card always matches its own subject`() {
        listOf(
            "OnePlus 14 review: worth upgrading",
            "Stand-up comedy special: Bill Burr on kids",
            "Cómo hacer pan en casa",
            "Formula 1 Monaco Grand Prix race highlights",
            "iPhone 18 Pro Max unboxing",
            "Day in my life as a software engineer in Tokyo",
        ).forEach { title -> assertThat(rests(title, title)).isTrue() }
    }

    @Test
    fun `a title the reader cannot read falls back to the strongest topic, with no name to show`() {
        val unread = "شرح درس الرياضيات"

        assertThat(subject(unread)).isNull()
        val fallback = subjects.of(unread) { "topic key" }
        assertThat(fallback?.key).isEqualTo("topic key")
        assertThat(fallback?.label).isNull()
    }

    @Test
    fun `the name is shown the way the title wrote it`() {
        assertThat(subject("DOMINATING THIS REGATTA")?.label).isEqualTo("REGATTA")
        assertThat(subject("iPhone 18 Pro Max unboxing")?.label).isEqualTo("iPhone 18 Pro")
    }

    @Test
    fun `a possessive in the title is shown without it and with its capital`() {
        val subject = subjects.fromTitle("Rome's Strangest Aqueduct Repairs | Full Documentary")

        assertThat(subject?.label).startsWith("Rome ")
    }
}
