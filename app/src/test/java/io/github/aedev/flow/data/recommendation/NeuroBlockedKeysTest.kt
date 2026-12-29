/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test

/**
 * A blocked topic stays out of the interests: blocking removed it once, and the next watched
 * title that held the word used to teach it again, so it came back as an interest and a group.
 */
class NeuroBlockedKeysTest {
    private val tokenizer = NeuroTokenizer()

    private suspend fun FlowNeuroEngine.watch(
        id: String,
        title: String,
    ) {
        val video = SyntheticViewer.card(id, title, "UCsynthetic", "Synthetic")
        onVideoInteraction(video, InteractionType.CLICK)
        onVideoInteraction(video, InteractionType.WATCHED, 0.95f)
    }

    private fun Map<String, *>.holding(word: String) = keys.filter { word in it.split(' ') }

    @Test
    fun `a blocked word is not learned again from a watched video, alone or in a phrase`() =
        runBlocking<Unit> {
            val engine = SyntheticViewer(SyntheticViewer.brain(blocked = setOf("zoo"))).started()

            engine.watch("zoovideo001", "City Zoo Lantern Walk")
            engine.watch("zoovideo002", "City Zoo Lantern Night")

            val brain = engine.getBrainSnapshot()
            assertThat(brain.globalVector.topics.holding("zoo")).isEmpty()
            assertThat(brain.recentVector.topics.holding("zoo")).isEmpty()
            assertThat(brain.topicEvidence.holding("zoo")).isEmpty()
            assertThat(brain.channelTopicProfiles.getValue("UCsynthetic").holding("zoo")).isEmpty()
            assertThat(brain.topicAffinities.keys.filter { pair -> pair.split('|').any { "zoo" in it.split(' ') } }).isEmpty()
            assertThat(brain.globalVector.topics.holding("lantern")).isNotEmpty()
            engine.shutdown()
        }

    @Test
    fun `a word that only holds the blocked letters is learned`() =
        runBlocking<Unit> {
            val engine = SyntheticViewer(SyntheticViewer.brain(blocked = setOf("cab", "car"))).started()

            engine.watch("cabinvideo1", "Tiny Cabin Tour")
            engine.watch("scarfvideo1", "Scarf Pattern Review")

            val topics = engine.getBrainSnapshot().globalVector.topics
            assertThat(topics.holding("cabin")).isNotEmpty()
            assertThat(topics.holding("scarf")).isNotEmpty()
            engine.shutdown()
        }

    @Test
    fun `a blocked phrase leaves its words to other subjects`() =
        runBlocking<Unit> {
            val phrase = tokenizer.tokenize("lantern walk").joinToString(" ")
            val engine = SyntheticViewer(SyntheticViewer.brain(blocked = setOf("lantern walk"))).started()

            engine.watch("lanternwalk", "Lantern Walk Highlights")
            engine.watch("lanternshop", "Paper Lantern Workshop")

            val topics = engine.getBrainSnapshot().globalVector.topics
            assertThat(topics.keys.filter { phrase in it }).isEmpty()
            assertThat(topics.holding("lantern")).isNotEmpty()
            engine.shutdown()
        }

    @Test
    fun `a topic the viewer both blocked and picked is blocked, and stays in both lists`() =
        runBlocking<Unit> {
            val engine = SyntheticViewer(SyntheticViewer.brain(picks = setOf("Pottery"), blocked = setOf("pottery"))).started()

            engine.watch("potteryvid1", "Pottery Wheel Basics")

            val brain = engine.getBrainSnapshot()
            assertThat(brain.globalVector.topics).doesNotContainKey("pottery")
            assertThat(brain.preferredTopics).contains("Pottery")
            assertThat(brain.blockedTopics).contains("pottery")
            engine.shutdown()
        }

    @Test
    fun `a brain that learned a blocked word loses it when it is loaded`() =
        runBlocking<Unit> {
            val learned =
                ContentVector(
                    topics =
                        mapOf(
                            "zoo" to 0.07,
                            "citi zoo" to 0.06,
                            "zoo:travel" to 0.05,
                            "cabin" to 0.2,
                            "kimi deck" to 0.4,
                        ),
                )
            val held =
                SyntheticViewer.brain(blocked = setOf("zoo", "cab")).copy(
                    globalVector = learned,
                    recentVector = learned,
                    timeVectors = mapOf(TimeBucket.WEEKDAY_EVENING to learned),
                )

            val engine = SyntheticViewer(held).started()

            val brain = engine.getBrainSnapshot()
            listOf(brain.globalVector, brain.recentVector, brain.timeVectors.getValue(TimeBucket.WEEKDAY_EVENING)).forEach { vector ->
                assertThat(vector.topics.keys).containsExactly("cabin", "kimi deck")
            }
            assertThat(brain.blockedTopics).containsExactly("zoo", "cab")
            engine.shutdown()
        }

    @Test
    fun `learning the interests again leaves the blocked word out`() =
        runBlocking<Unit> {
            val zoo = listOf("City Zoo Lantern Walk", "City Zoo Lantern Night", "City Zoo Feeding Time", "City Zoo Keeper Diary")
            val rows =
                NeuroTitleRebuild.rows(
                    List(56) {
                        SyntheticViewer.entry("v$it", SyntheticViewer.OTHERS[it % SyntheticViewer.OTHERS.size], "Workbench", 100 - it)
                    } +
                        List(12) { SyntheticViewer.entry("z$it", zoo[it % zoo.size], "Zookeeper", 30 - it) },
                )

            val engine = SyntheticViewer(SyntheticViewer.brain(blocked = setOf("zoo"))).rebuilt(rows)

            val topics = engine.getBrainSnapshot().globalVector.topics
            assertThat(topics.holding("zoo")).isEmpty()
            assertThat(topics).containsKey("kimi deck")
            engine.shutdown()
        }

    @Test
    fun `an imported history does not teach the blocked word`() =
        runBlocking<Unit> {
            val engine = SyntheticViewer(SyntheticViewer.brain(blocked = setOf("zoo"))).started()

            engine.bootstrapFromWatchHistory(
                listOf(
                    SyntheticViewer.card("zoovideo001", "City Zoo Lantern Walk", "UCsynthetic"),
                    SyntheticViewer.card("zoovideo002", "City Zoo Lantern Night", "UCsynthetic"),
                ),
            )

            val topics = engine.getBrainSnapshot().globalVector.topics
            assertThat(topics.holding("zoo")).isEmpty()
            assertThat(topics.holding("lantern")).isNotEmpty()
            engine.shutdown()
        }

    @Test
    fun `a key is read whole`() {
        val keys = NeuroBlockedKeys.of(SyntheticViewer.brain(blocked = setOf("art", "street food")), tokenizer)

        assertThat(keys.holds("art")).isTrue()
        assertThat(keys.holds("street art")).isTrue()
        assertThat(keys.holds("art:hobby")).isTrue()
        assertThat(keys.holds("startup")).isFalse()
        assertThat(keys.holds("street food tour")).isTrue()
        assertThat(keys.holds("street")).isFalse()
        assertThat(keys.holds("food")).isFalse()
    }

    @Test
    fun `a blocked phrase with an everyday word or a number in it blocks that phrase only`() {
        val keys =
            NeuroBlockedKeys.of(
                SyntheticViewer.brain(blocked = setOf("ultra tutorial", "starfall 3000", "the harbour", "blockcraft")),
                tokenizer,
            )

        assertThat(keys.holds("ultra wide")).isFalse()
        assertThat(keys.holds("ultra")).isFalse()
        assertThat(keys.holds("starfal")).isFalse()
        assertThat(keys.holds("harbour")).isFalse()
        assertThat(keys.holds("blockcraft pack")).isTrue()
        assertThat(
            keys.strip(ContentVector(topics = mapOf("ultra wide" to 0.3, "blockcraft" to 0.3))).topics.keys,
        ).containsExactly("ultra wide")
    }

    @Test
    fun `a blocked phrase with an everyday word leaves the viewer's other interests in the brain`() =
        runBlocking<Unit> {
            val learned =
                ContentVector(
                    topics =
                        mapOf(
                            "ultra wide" to 0.08,
                            "ultra delay" to 0.04,
                            "starfal" to 0.04,
                            "blockcraft pack" to 0.04,
                        ),
                )
            val held = SyntheticViewer.brain(blocked = setOf("ultra tutorial", "starfall 3000", "blockcraft")).copy(globalVector = learned)

            val engine = SyntheticViewer(held).started()

            val topics = engine.getBrainSnapshot().globalVector.topics
            assertThat(topics.keys).containsExactly("ultra wide", "ultra delay", "starfal")
            engine.shutdown()
        }

    @Test
    fun `a brain that holds no blocked key is the same brain after the check`() {
        val brain = SyntheticViewer.brain(blocked = setOf("zoo")).copy(globalVector = ContentVector(topics = mapOf("kimi deck" to 0.4)))

        assertThat(NeuroBlockedKeys.scrub(brain, tokenizer)).isSameInstanceAs(brain)
        assertThat(NeuroBlockedKeys.of(SyntheticViewer.brain(), tokenizer).isEmpty).isTrue()
    }
}
