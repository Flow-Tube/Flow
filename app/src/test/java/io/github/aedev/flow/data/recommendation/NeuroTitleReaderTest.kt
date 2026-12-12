/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Test
import java.io.File

/**
 * The title reader against src/test/resources/neuro/title_reader_golden.json: the titles of
 * [io.github.aedev.flow.data.recommendation.eval.RealTitleCorpus] and written examples, each with what
 * the rules of the title-reading test make of it (#907). The reader must match every line.
 */
class NeuroTitleReaderTest {
    @Serializable
    private data class Case(
        val title: String,
        val phrase: String,
        val parts: List<List<String>>,
        val also: List<String>,
        val groups: List<String>,
        val format: List<String>,
        val year: List<String>,
        val intent: List<String>,
        val action: List<String>,
    )

    @Serializable
    private data class History(
        val titles: List<String>,
        val limit: Int,
        val queries: List<String>,
    )

    @Serializable
    private data class Golden(
        val cases: List<Case>,
        val history: History,
    )

    private val tokenizer = NeuroTokenizer()
    private val reader = NeuroTitleReader(tokenizer)
    private val golden: Golden by lazy {
        Json { ignoreUnknownKeys = true }.decodeFromString(File("src/test/resources/neuro/title_reader_golden.json").readText())
    }

    private fun case(title: String): Case {
        val reading = reader.read(title)
        return Case(
            title = title,
            phrase = reading.phrase,
            parts = reading.parts.map { listOf(it.role, it.text) },
            also = reading.also,
            groups = reading.groups.map { it.text },
            format = reading.facets.format.sorted(),
            year = reading.facets.year.sorted(),
            intent = reading.facets.intent.sorted(),
            action = reading.facets.action.sorted(),
        )
    }

    private fun stored(title: String): NeuroContentStore.StoredTitle =
        reader.read(title).let { reading ->
            NeuroContentStore.StoredTitle(
                reading.groups.map { NeuroContentStore.StoredPart(it.role, it.text) },
                reading.facets.format.toList(),
            )
        }

    @Test
    fun `every golden title reads as the rules read it`() {
        assertThat(golden.cases.size).isAtLeast(300)
        val differing = golden.cases.filter { case(it.title) != it }

        assertWithMessage(differing.take(5).joinToString("\n") { "want $it\n got ${case(it.title)}" }).that(differing).isEmpty()
    }

    @Test
    fun `the parts of a title go back together in reading order`() {
        val reading = reader.read("Engines built by Rolls Royce for Fighter Jets")

        assertThat(reading.phrase).isEqualTo("rolls royce fighter jet engines")
        assertThat(reading.parts)
            .containsExactly(TitlePart("subject", "engines"), TitlePart("maker", "rolls royce"), TitlePart("purpose", "fighter jets"))
            .inOrder()
    }

    @Test
    fun `the frame a title opens with comes off`() {
        assertThat(reader.read("Why I can't wait for the Pixel 11 Pro").phrase).isEqualTo("pixel 11 pro")
        assertThat(reader.read("I tested every foldable phone for a month").phrase).isEqualTo("foldable phone")
        assertThat(reader.read("Can Windows XP run Stardew Valley?").phrase).isEqualTo("windows xp stardew valley")
    }

    @Test
    fun `what a title says besides its subject is set aside`() {
        val reading = reader.read("The best budget laptops you can buy in 2026")

        assertThat(reading.facets.year).containsExactly("2026")
        assertThat(reading.facets.intent).containsExactly("best")
        assertThat(reader.read("Pixel 10 Pro review: battery life").facets.format).containsExactly("review")
    }

    @Test
    fun `a title with no subject or in another language reads as nothing`() {
        listOf("!!!", "Обзор нового смартфона", "Der neue Kombi im Test: Ist er das Geld wert oder nicht?").forEach {
            val reading = reader.read(it)

            assertWithMessage(it).that(reading.phrase).isEmpty()
            assertWithMessage(it).that(reading.groups).isEmpty()
        }
    }

    @Test
    fun `groups outside the subject's stretch are kept apart`() {
        val reading = reader.read("Coffee addicts, you need this grinder")

        assertThat(reading.phrase).isEqualTo("grinder")
        assertThat(reading.also).containsExactly("coffee addicts")
        assertThat(
            reading.groups,
        ).containsExactly(TitlePart(NeuroTitleReader.ALSO, "coffee addicts"), TitlePart("subject", "grinder")).inOrder()
    }

    @Test
    fun `phrases that watched titles share become the searches`() {
        val history = golden.history

        val queries = NeuroTitlePhrases(tokenizer).queries(history.titles.map(::stored), history.limit)

        assertThat(history.queries).isNotEmpty()
        assertThat(queries).containsExactlyElementsIn(history.queries).inOrder()
    }

    @Test
    fun `a title counts for one phrase and a phrase needs two titles`() {
        val watched =
            listOf(
                "Galaxy S26 Ultra review",
                "Galaxy S26 Ultra camera test",
                "Galaxy S26 Ultra battery life",
                "Steam Deck OLED review",
            ).map(::stored)

        assertThat(NeuroTitlePhrases(tokenizer).queries(watched, 10)).containsExactly("galaxy s26 ultra")
    }

    @Test
    fun `phrases are handed out once each in order`() {
        val cursor = TitlePhraseCursor(listOf("first phrase", "second phrase"))

        assertThat(listOf(cursor.take(), cursor.take(), cursor.take())).containsExactly("first phrase", "second phrase", null).inOrder()
    }
}
