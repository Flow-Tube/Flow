package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.recommendation.eval.NeuroLearningBenchmark
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.lang.reflect.Modifier

/** #2599: Undo on Not interested and the other feedback takes back what it taught, and only that. */
class NeuroFeedbackUndoTest {
    @Test
    fun `undoing not interested right away leaves the brain as it was`() =
        runTest {
            val engine = NeuroLearningBenchmark.engine()
            engine.onVideoInteraction(NeuroLearningBenchmark.comedy(0), InteractionType.WATCHED, 0.9f)
            val before = engine.getBrainSnapshot()

            engine.revert(engine.markNotInterested(NeuroLearningBenchmark.phonk(0)))

            assertThat(engine.getBrainSnapshot()).isEqualTo(before)
            engine.shutdown()
        }

    @Test
    fun `an undo keeps what was learned after the feedback`() =
        runTest {
            val engine = NeuroLearningBenchmark.engine()
            val hidden = NeuroLearningBenchmark.phonk(0)
            val revision = engine.markNotInterested(hidden)
            engine.onVideoInteraction(NeuroLearningBenchmark.comedy(1), InteractionType.WATCHED, 0.9f)
            val learned = engine.getBrainSnapshot()

            engine.revert(revision)

            val after = engine.getBrainSnapshot()
            assertThat(after.suppressedVideoIds).doesNotContainKey(hidden.id)
            assertThat(after.rejectionPatterns).isEqualTo(revision.before.rejectionPatterns)
            assertThat(after.watchHistoryMap).isEqualTo(learned.watchHistoryMap)
            assertThat(after.totalInteractions).isEqualTo(learned.totalInteractions)
            engine.shutdown()
        }

    @Test
    fun `undoing I like this takes back the taste it added`() =
        runTest {
            val engine = NeuroLearningBenchmark.engine()
            val before = engine.getBrainSnapshot()

            val revision = engine.onVideoInteraction(NeuroLearningBenchmark.comedy(2), InteractionType.LIKED)
            engine.revert(checkNotNull(revision))

            val after = engine.getBrainSnapshot()
            assertThat(after.globalVector).isEqualTo(before.globalVector)
            assertThat(after.recentVector).isEqualTo(before.recentVector)
            assertThat(after.totalInteractions).isEqualTo(before.totalInteractions)
            engine.shutdown()
        }

    @Test
    fun `a map keeps keys written after the feedback and loses the ones it wrote`() {
        val before = UserBrain(suppressedVideoIds = mapOf("old" to 1L))
        val after = before.copy(suppressedVideoIds = mapOf("old" to 1L, "hidden" to 2L), totalInteractions = 1)
        val current = after.copy(suppressedVideoIds = after.suppressedVideoIds + ("later" to 3L), totalInteractions = 2)

        val undone = undo(BrainRevision(before, after), current)

        assertThat(undone.suppressedVideoIds).containsExactly("old", 1L, "later", 3L)
        assertThat(undone.totalInteractions).isEqualTo(2)
    }

    @Test
    fun `undo carries every brain field`() {
        val fields =
            UserBrain::class.java.declaredFields.count { !Modifier.isStatic(it.modifiers) && !it.name.endsWith("\$delegate") }

        assertThat(fields).isEqualTo(UNDONE_BRAIN_FIELDS)
    }
}
