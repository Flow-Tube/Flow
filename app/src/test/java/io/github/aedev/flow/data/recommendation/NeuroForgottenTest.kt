package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test

/**
 * An interest the viewer removed on Your taste stays out until they watch it again. It used to be
 * that only a block removed one, and learning the interests again from the watch history brought
 * every other topic straight back.
 */
class NeuroForgottenTest {
    private suspend fun FlowNeuroEngine.watch(
        id: String,
        title: String,
        share: Float = 0.95f,
    ) {
        val video = SyntheticViewer.card(id, title, "UCsynthetic", "Synthetic")
        onVideoInteraction(video, InteractionType.CLICK)
        onVideoInteraction(video, InteractionType.WATCHED, share)
    }

    private fun UserBrain.holds(word: String): Boolean {
        fun Collection<String>.has() = any { word in NeuroScoring.stripDomainTag(it).split(' ') }
        return globalVector.topics.keys.has() || recentVector.topics.keys.has() || topicEvidence.keys.has() ||
            timeVectors.values.any { it.topics.keys.has() } || channelTopicProfiles.values.any { it.keys.has() } ||
            topicAffinities.keys.any { pair -> pair.split('|').has() }
    }

    private fun UserBrain.keysWith(word: String) = globalVector.topics.keys.filter { word in it.split(' ') }

    @Test
    fun `a removed interest is gone from everything learned, and the rest stays`() =
        runBlocking<Unit> {
            val engine = SyntheticViewer(SyntheticViewer.brain()).started()
            engine.watch("lantern0001", "Harbor Lantern Walk")
            engine.watch("lantern0002", "Harbor Lantern Night")
            val before = engine.getBrainSnapshot()
            assertThat(before.holds("lantern")).isTrue()

            engine.forgetTopics(before.keysWith("lantern"))

            val after = engine.getBrainSnapshot()
            assertThat(after.holds("lantern")).isFalse()
            assertThat(after.holds("harbor")).isTrue()
            assertThat(after.blockedTopics).isEmpty()
            assertThat(after.forgottenTopics.keys).containsExactlyElementsIn(before.keysWith("lantern"))
            engine.shutdown()
        }

    @Test
    fun `a tap or a few seconds do not teach it again, a watch does`() =
        runBlocking<Unit> {
            val engine = SyntheticViewer(SyntheticViewer.brain()).started()
            engine.watch("lantern0001", "Harbor Lantern Walk")
            engine.forgetTopics(engine.getBrainSnapshot().keysWith("lantern"))

            engine.watch("lantern0003", "Paper Lantern Workshop", share = 0.05f)
            assertThat(engine.getBrainSnapshot().holds("lantern")).isFalse()
            assertThat(engine.getBrainSnapshot().holds("workshop")).isTrue()

            engine.watch("lantern0004", "Paper Lantern Festival")
            val brain = engine.getBrainSnapshot()
            assertThat(brain.holds("lantern")).isTrue()
            assertThat(brain.forgottenTopics.keys.filter { "lantern" in it.split(' ') }).isEmpty()
            engine.shutdown()
        }

    @Test
    fun `a search for it or picking it brings it back`() =
        runBlocking<Unit> {
            val engine = SyntheticViewer(SyntheticViewer.brain()).started()
            engine.watch("lantern0001", "Harbor Lantern Walk")
            engine.watch("heron000001", "Night Heron Colony")
            val learned = engine.getBrainSnapshot()
            engine.forgetTopics(learned.keysWith("lantern") + learned.keysWith("heron"))

            engine.onSearchQuery("lantern")
            engine.addPreferredTopic("Heron")

            val brain = engine.getBrainSnapshot()
            assertThat(brain.globalVector.topics.keys).containsAtLeast("lantern", "heron")
            assertThat(brain.forgottenTopics.keys).containsNoneOf("lantern", "heron")
            engine.shutdown()
        }

    @Test
    fun `learning the interests again from the history does not bring a removed one back`() =
        runBlocking<Unit> {
            val first = SyntheticViewer(SyntheticViewer.brain()).rebuilt()
            val bread =
                first.getBrainSnapshot().globalVector.topics.keys.filter {
                    "sourdough" in
                        it.split(
                            ' ',
                        ) || "bread" in it.split(' ')
                }
            first.shutdown()
            assertThat(bread).isNotEmpty()

            val viewer = SyntheticViewer(SyntheticViewer.brain())
            viewer.started().forgetTopics(bread)
            val engine = viewer.rebuilt()

            val brain = engine.getBrainSnapshot()
            assertThat(brain.holds("sourdough")).isFalse()
            assertThat(brain.holds("trail")).isTrue()
            assertThat(brain.forgottenTopics.keys).containsExactlyElementsIn(bread)
            engine.shutdown()
        }

    @Test
    fun `a removed subject is not searched for, and is again once it is watched`() =
        runBlocking<Unit> {
            val engine = SyntheticViewer(SyntheticViewer.brain()).rebuilt()
            val learned = engine.getBrainSnapshot()
            engine.forgetTopics(
                learned.globalVector.topics.keys
                    .filter { "sourdough" in it.split(' ') || "bread" in it.split(' ') },
            )

            val searches = List(8) { engine.generateDiscoveryQueries(resetDepth = true) }.flatten().map { it.lowercase() }
            assertThat(searches).isNotEmpty()
            assertThat(searches.filter { "sourdough" in it }).isEmpty()

            engine.watch("sourdough01", "Sourdough Bread Shaping Guide")
            assertThat(engine.getBrainSnapshot().holds("sourdough")).isTrue()
            engine.shutdown()
        }

    @Test
    fun `what another device or an import brings back is cleaned when the brain is read`() {
        val removed = SyntheticViewer.brain().copy(forgottenTopics = mapOf("lantern" to 1_000L))
        val returned =
            removed.copy(
                globalVector = ContentVector(topics = mapOf("lantern" to 0.6, "lantern:craft" to 0.2, "harbor" to 0.4)),
                topicEvidence = mapOf("lantern" to SyntheticViewer.seen(3), "harbor" to SyntheticViewer.seen(3)),
                topicAffinities = mapOf(NeuroScoring.makeAffinityKey("lantern", "harbor") to 0.3),
                channelTopicProfiles = mapOf("UCsynthetic" to mapOf("lantern" to 0.5, "harbor" to 0.5)),
            )

        val cleaned = NeuroForgotten.scrub(returned)

        assertThat(cleaned.globalVector.topics.keys).containsExactly("harbor")
        assertThat(cleaned.topicEvidence.keys).containsExactly("harbor")
        assertThat(cleaned.topicAffinities).isEmpty()
        assertThat(cleaned.channelTopicProfiles.getValue("UCsynthetic").keys).containsExactly("harbor")
        assertThat(NeuroForgotten.scrub(cleaned)).isSameInstanceAs(cleaned)
        assertThat(NeuroForgotten.scrub(SyntheticViewer.brain())).isEqualTo(SyntheticViewer.brain())
    }

    @Test
    fun `a watch from before the removal teaches nothing of it, one from after does`() {
        val topics = mapOf("lantern" to 0.5, "harbor" to 0.4)
        val forgotten = mapOf("lantern" to 5_000L)

        val older = NeuroForgotten.learning(topics, forgotten, at = 4_000L, counts = true)
        assertThat(older.topics.keys).containsExactly("harbor")
        assertThat(older.relearned).isEmpty()

        val newer = NeuroForgotten.learning(topics, forgotten, at = 6_000L, counts = true)
        assertThat(newer.topics).isEqualTo(topics)
        assertThat(newer.relearned).containsExactly("lantern")

        val glance = NeuroForgotten.learning(topics, forgotten, at = 6_000L, counts = false)
        assertThat(glance.topics.keys).containsExactly("harbor")
        assertThat(glance.relearned).isEmpty()
    }

    @Test
    fun `the record keeps the newest removals only`() {
        val many = (0 until NeuroForgotten.MAX_KEPT).associate { "old$it" to it.toLong() }
        val brain = SyntheticViewer.brain().copy(forgottenTopics = many)

        val next = NeuroForgotten.forget(brain, setOf("lantern", "heron"), now = 1_000_000L)

        assertThat(next.forgottenTopics).hasSize(NeuroForgotten.MAX_KEPT)
        assertThat(next.forgottenTopics.keys).containsAtLeast("lantern", "heron")
        assertThat(next.forgottenTopics.keys).containsNoneOf("old0", "old1")
    }
}
