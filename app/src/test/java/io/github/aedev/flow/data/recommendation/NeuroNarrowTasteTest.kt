package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.recommendation.eval.Issue907Scenarios
import io.github.aedev.flow.data.recommendation.eval.NeuroEval
import kotlinx.coroutines.runBlocking
import org.junit.Test

/**
 * Staying close to the viewer's interests is their own switch, off for everyone who does not turn
 * it on. On, a Home lane keeps a channel they do not know only for a video about one of their
 * stronger interests, and Home neither searches nor makes room for something new.
 */
class NeuroNarrowTasteTest {
    private val interests = mapOf("lantern" to 0.6, "harbor" to 0.5, "heron" to 0.09)
    private val user = NeuroVectorMath.PreparedVector(ContentVector(topics = interests))

    private fun candidate(
        id: String,
        channel: String,
        topics: Map<String, Double>,
    ) = SyntheticViewer.card(id, id, channel) to ContentVector(topics = topics)

    private val about = candidate("about", "UCnew1", mapOf("lantern" to 0.5, "paper" to 0.5, "workshop" to 0.5))
    private val touching = candidate("touching", "UCnew2", mapOf("heron" to 0.5, "colony" to 0.5, "count" to 0.5))
    private val mention = candidate("mention", "UCnew3", mapOf("lantern" to 0.1, "wedding" to 0.7, "venue" to 0.7))
    private val followed = candidate("followed", "UCfollowed", mapOf("heron" to 0.5, "colony" to 0.5, "count" to 0.5))
    private val takenTo = candidate("taken", "UCwatched", mapOf("heron" to 0.5, "colony" to 0.5, "count" to 0.5))
    private val all = listOf(about, touching, mention, followed, takenTo)

    private fun kept(narrow: Boolean) =
        NeuroScoring
            .keepRelevant(
                all,
                user,
                NeuroScoring.LANE_RELEVANCE_FLOOR,
                setOf("UCfollowed"),
                mapOf("UCwatched" to NeuroScoring.KNOWN_CHANNEL_SCORE),
                narrow = narrow,
            ).map { it.first.id }

    @Test
    fun `off, a lane keeps a new channel that shares a topic, as it always did`() {
        assertThat(kept(narrow = false)).containsExactly("about", "touching", "mention", "followed", "taken")
    }

    @Test
    fun `on, a new channel is kept only for a video about a stronger interest`() {
        assertThat(kept(narrow = true)).containsExactly("about", "followed", "taken")
    }

    @Test
    fun `the engine narrows Home lanes only, and only while the switch is on`() =
        runBlocking<Unit> {
            val brain = SyntheticViewer.brain().copy(globalVector = ContentVector(topics = interests))
            val viewer = SyntheticViewer(brain)
            val engine = viewer.started()
            val cards =
                listOf(
                    SyntheticViewer.card("aboutvideo1", "Paper Lantern Workshop", "UCnew1"),
                    SyntheticViewer.card("touchvideo1", "Night Heron Colony", "UCnew2"),
                )

            val before = engine.rank(cards, emptySet(), NeuroScoring.LANE_RELEVANCE_FLOOR).map { it.id }
            viewer.narrow = true
            val narrowed = engine.rank(cards, emptySet(), NeuroScoring.LANE_RELEVANCE_FLOOR).map { it.id }
            val withoutFloor = engine.rank(cards, emptySet()).map { it.id }
            viewer.narrow = false
            val after = engine.rank(cards, emptySet(), NeuroScoring.LANE_RELEVANCE_FLOOR).map { it.id }

            assertThat(before).containsExactly("aboutvideo1", "touchvideo1")
            assertThat(narrowed).containsExactly("aboutvideo1")
            assertThat(withoutFloor).containsExactly("aboutvideo1", "touchvideo1")
            assertThat(after).containsExactly("aboutvideo1", "touchvideo1")
            engine.shutdown()
        }

    @Test
    fun `on, Home makes no search to try something new`() {
        val discovery = NeuroDiscovery(NeuroTopicCatalog.TOPIC_CATEGORIES, NeuroTokenizer())
        val brain = Issue907Scenarios.techBrain

        fun strategies(explore: Boolean) =
            (0..5).flatMap { depth ->
                discovery.generateQueries(brain, NeuroEval.FIXED_NOW, depth, explore = explore) { FlowPersona.EXPLORER }.map { it.strategy }
            }

        assertThat(strategies(explore = true)).contains(QueryStrategy.ADJACENT_EXPLORATION)
        assertThat(strategies(explore = false)).doesNotContain(QueryStrategy.ADJACENT_EXPLORATION)
        assertThat(strategies(explore = false)).contains(QueryStrategy.DEEP_DIVE)
    }
}
