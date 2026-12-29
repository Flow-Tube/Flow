/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.recommendation.eval.NeuroLearningBenchmark
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Test

/**
 * A viewer who watches one category got a single chip named after it ("Science & tech") and none
 * of their own interests: every cluster with a real share sat in that category and became one
 * theme, and the many small interests of a long history kept the others under the bar.
 */
class InterestChipsWholeTasteTest {
    private val now = 1_800_000_000_000L

    private fun cluster(
        rep: String,
        mass: Double,
    ) = NeuroClusters.TopicCluster(rep, listOf(rep, "$rep extra"), mass)

    private val tail = List(20) { cluster("small$it", 0.1) }
    private val models = cluster("language models", 2.2)
    private val editors = cluster("code editors", 0.9)
    private val laptops = cluster("laptops", 0.6)
    private val phones = cluster("phones", 0.3)
    private val viewer = listOf(models, editors, laptops, phones) + tail
    private val science = listOf(models, editors, laptops, phones).associate { it.representative to "science" }

    private fun chosen(
        clusters: List<NeuroClusters.TopicCluster>,
        categories: Map<String, String>,
        wholeTaste: String?,
    ): List<String> {
        val groups = InterestChips.groups(clusters, { true }, wholeTaste) { categories[it.representative] }
        return InterestChips
            .stable(InterestChipSet(), groups, now)
            .masses.keys
            .toList()
    }

    @Test
    fun `a viewer of one category gets their own clusters as chips`() {
        assertThat(chosen(viewer, science, wholeTaste = "science")).containsExactly("language models", "code editors", "laptops").inOrder()
    }

    @Test
    fun `the same clusters stay one theme for a viewer with a mixed taste`() {
        assertThat(chosen(viewer, science, wholeTaste = null)).contains("theme:science")
    }

    @Test
    fun `another category still reads as a theme beside the viewer's whole taste`() {
        val games = listOf(cluster("block worlds", 1.0), cluster("kart racing", 0.9))
        val categories = science + games.associate { it.representative to "gaming" }

        assertThat(
            chosen(viewer + games, categories, wholeTaste = "science"),
        ).containsExactly("language models", "theme:gaming", "code editors").inOrder()
    }

    @Test
    fun `a short row is filled with the next heaviest clusters, and no further than three`() {
        val oneBig =
            listOf(cluster("language models", 4.0), cluster("code editors", 0.4), cluster("laptops", 0.3), cluster("phones", 0.25)) + tail

        assertThat(chosen(oneBig, emptyMap(), wholeTaste = null)).containsExactly("language models", "code editors", "laptops").inOrder()
    }

    @Test
    fun `a cluster under three percent of the mass fills no place`() {
        val oneBig = listOf(cluster("language models", 4.0), cluster("code editors", 0.1)) + tail

        assertThat(chosen(oneBig, emptyMap(), wholeTaste = null)).containsExactly("language models")
    }

    @Test
    fun `a category is a viewer's whole taste from seven in ten of their trusted watching`() {
        assertThat(NeuroCategories.wholeTaste(mapOf("science" to 22.0, "education" to 3.0, "gaming" to 1.0))).isEqualTo("science")
        assertThat(NeuroCategories.wholeTaste(mapOf("science" to 12.0, "music" to 9.0))).isNull()
        assertThat(NeuroCategories.wholeTaste(mapOf("science" to 9.0))).isNull()
        assertThat(NeuroCategories.wholeTaste(emptyMap())).isNull()
    }

    @Test
    fun `the engine names the chips of a one-category viewer after what they watch`() =
        runBlocking<Unit> {
            val store = NeuroCategoryStore(mockk(relaxed = true))
            val channels = mapOf("ch-models" to "language models", "ch-editors" to "code editors", "ch-laptops" to "laptop reviews")
            channels.keys.forEach { channel -> repeat(3) { store.record(channel, "science") } }
            val evidence = TopicEvidence(watchSignals = 3, positiveSignals = 3, positiveScore = 2.0)
            val topics = mapOf("language models" to 0.6, "code editors" to 0.55, "laptop reviews" to 0.5)
            val brain =
                UserBrain(
                    globalVector = ContentVector(topics = topics),
                    channelTopicProfiles = channels.mapValues { (_, topic) -> mapOf(topic to 0.6) },
                    topicEvidence = topics.mapValues { evidence },
                    totalInteractions = 100,
                )

            val mixed = NeuroLearningBenchmark.engine(brain, categoryStore = store)
            val themed = mixed.interestChips(now)
            mixed.shutdown()
            val oneCategory =
                NeuroLearningBenchmark.engine(
                    brain.copy(categoryAffinity = mapOf("science" to 28.0, "music" to 2.0)),
                    categoryStore = store,
                )
            val own = oneCategory.interestChips(now)
            oneCategory.shutdown()

            assertThat(themed.map { it.category }).containsExactly("science")
            assertThat(own.map { it.category }).containsExactly(null, null, null)
            assertThat(own.map { it.label }).containsExactly("Language Models", "Code Editors", "Laptop Reviews").inOrder()
        }
}
