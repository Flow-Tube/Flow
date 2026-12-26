/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.recommendation.eval.NeuroBenchmark
import io.github.aedev.flow.data.recommendation.eval.NeuroEval
import io.github.aedev.flow.data.recommendation.eval.NeuroLearningBenchmark.watch
import io.github.aedev.flow.data.recommendation.snapshot.HomeSnapshot
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Test

/** Searching by watched titles, off unless switched on in Diagnostics (#907). */
class NeuroTitleSearchesTest {
    private val tokenizer = NeuroTokenizer()
    private val phrases = listOf("galaxy s26 ultra review", "sourdough starter guide", "steam deck oled")
    private val joinedStrategies = setOf(QueryStrategy.DEEP_DIVE, QueryStrategy.CROSS_TOPIC, QueryStrategy.CHANNEL_DISCOVERY)

    private val opened =
        Video(
            id = "opened",
            title = "Galaxy S26 Ultra review: the camera king",
            channelName = "Phone Desk",
            channelId = "c-phone-desk",
            thumbnailUrl = "",
            duration = 600,
            viewCount = 1_000,
            uploadDate = "2 days ago",
            tags = listOf("smartphone", "samsung", "camera test"),
        )

    private fun store(titles: List<NeuroContentStore.StoredTitle> = emptyList()): NeuroContentStore =
        mockk(relaxed = true) {
            every { topicsFor(any()) } returns null
            every { titles() } returns titles
            every { revision } returns 1
        }

    private fun engine(
        store: NeuroContentStore,
        searching: Boolean,
        brain: UserBrain = UserBrain(schemaVersion = NeuroMaintenance.TARGET_SCHEMA_VERSION, languageProfile = "en"),
    ): FlowNeuroEngine {
        val storage: NeuroStorage = mockk(relaxed = true) { coEvery { load() } returns brain }
        return FlowNeuroEngine(mockk(relaxed = true), storage, store, learningPaused = { false }, titleSearching = { searching })
    }

    private fun stored(vararg titles: String): List<NeuroContentStore.StoredTitle> {
        val searches = NeuroTitleSearches(tokenizer, store())
        return titles.mapNotNull(searches::stored)
    }

    private fun queries(
        cursor: TitlePhraseCursor?,
        depth: Int = 1,
    ): List<DiscoveryQuery> {
        val brain = NeuroBenchmark.brainFor(NeuroBenchmark.multiInterestUniverse())
        return NeuroDiscovery(NeuroTopicCatalog.TOPIC_CATEGORIES, tokenizer)
            .generateQueries(brain, NeuroEval.FIXED_NOW, depth, phrases = cursor) { FlowPersona.EXPLORER }
    }

    @Test
    fun `with the switch off an opened video is stored without its title`() =
        runBlocking<Unit> {
            val store = store()
            val engine = engine(store, searching = false)

            engine.watch(opened)
            engine.shutdown()

            verify { store.put("opened", any(), any(), isNull()) }
        }

    @Test
    fun `with the switch on an opened video is stored with its title read`() =
        runBlocking<Unit> {
            val store = store()
            val titles = mutableListOf<NeuroContentStore.StoredTitle>()
            val engine = engine(store, searching = true)

            engine.watch(opened)
            engine.shutdown()

            verify { store.put("opened", any(), any(), capture(titles)) }
            assertThat(titles.last().parts).contains(NeuroContentStore.StoredPart("subject", "galaxy s26 ultra"))
            assertThat(titles.last().formats).containsExactly("review")
        }

    @Test
    fun `a stored video without a title is written as it was before`() {
        val index =
            NeuroContentStore.ContentIndex(
                mapOf("a" to NeuroContentStore.StoredVector(mapOf("x" to 1.0), 5L)),
                NeuroKeySpec.VERSION,
            )

        assertThat(
            Json.encodeToString(index),
        ).isEqualTo("""{"vectors":{"a":{"topics":{"x":1.0},"at":5}},"keySpec":${NeuroKeySpec.VERSION}}""")
    }

    @Test
    fun `a title is stored with every noun group and its formats`() {
        val title = stored("Coffee addicts, you need this grinder").single()

        assertThat(title.parts)
            .containsExactly(
                NeuroContentStore.StoredPart(NeuroTitleReader.ALSO, "coffee addicts"),
                NeuroContentStore.StoredPart("subject", "grinder"),
            ).inOrder()
        assertThat(stored("!!!", "Обзор нового смартфона")).isEmpty()
    }

    @Test
    fun `phrases take the place of the searches made of two keys`() {
        val served = queries(TitlePhraseCursor(phrases)).filter { it.query in phrases }

        assertThat(served).isNotEmpty()
        assertThat(served.map { it.strategy }.toSet() - joinedStrategies).isEmpty()
        // A phrase is searched as titles write it: "guide" is a word the engine's own searches drop.
        assertThat(queries(TitlePhraseCursor(listOf("sourdough starter guide"))).map { it.query }).contains("sourdough starter guide")
    }

    @Test
    fun `without phrases every search is the engine's own`() {
        assertThat(queries(null).map { it.query }.filter { it in phrases }).isEmpty()
        assertThat(queries(TitlePhraseCursor(emptyList())).map { it.query }.filter { it in phrases }).isEmpty()
    }

    @Test
    fun `the engine searches the phrases its stored titles share only with the switch on`() =
        runBlocking<Unit> {
            val brain = NeuroBenchmark.brainFor(NeuroBenchmark.multiInterestUniverse())
            val watched =
                stored(
                    "Galaxy S26 Ultra review: the camera king",
                    "Samsung Galaxy S26 Ultra review after one month",
                    "Galaxy S26 Ultra review - is it worth the upgrade?",
                    "Steam Deck OLED long-term review",
                    "Steam Deck OLED vs ROG Ally X",
                )

            suspend fun searched(searching: Boolean): List<String> {
                val engine = engine(store(watched), searching, brain)
                return (engine.generateDiscoveryQueries(resetDepth = true) + engine.generateDiscoveryQueries()).also { engine.shutdown() }
            }

            assertThat(searched(searching = true)).contains("galaxy s26 ultra review")
            assertThat(searched(searching = false)).containsNoneOf("galaxy s26 ultra review", "steam deck oled")
        }

    @Test
    fun `a refresh starts with the phrases no recent search resembles`() {
        val searches =
            NeuroTitleSearches(
                tokenizer,
                store(
                    stored(
                        "Galaxy S26 Ultra review: the camera king",
                        "Samsung Galaxy S26 Ultra review after one month",
                        "Steam Deck OLED long-term review",
                        "Steam Deck OLED vs ROG Ally X",
                    ),
                ),
            )
        val first = searches.cursor(refresh = true, recentQueryTokens = emptyList())
        val recent = listOf(tokenizer.tokenize(first.phrases[0]).toSet())

        assertThat(first.phrases).hasSize(2)
        assertThat(searches.cursor(refresh = false, recentQueryTokens = recent)).isSameInstanceAs(first)
        assertThat(
            searches.cursor(refresh = true, recentQueryTokens = recent).phrases,
        ).containsExactly(first.phrases[1], first.phrases[0]).inOrder()
    }

    @Test
    fun `a snapshot recorded before the switch existed reads as the engine's own searches`() {
        val old =
            """{"appVersion":"3.0.1","keySpec":3,"createdAt":1,"brain":{},"categories":{},"coWatch":{},"subscriptions":[],"watched":[],""" +
                """"discovery":[],"seeds":[],"related":[],"subscriptionFeed":[],"memory":[],"page":[]}"""

        assertThat(Json.decodeFromString<HomeSnapshot>(old).variant).isEqualTo(HomeSnapshot.VARIANT_CURRENT)
        assertThat(HomeSnapshot.VARIANT_PHRASES).isNotEqualTo(HomeSnapshot.VARIANT_CURRENT)
    }
}
