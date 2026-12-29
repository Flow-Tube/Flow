package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Test

/**
 * A cold start reaches the engine while it is still reading what it kept. Home's first load must not
 * take that for an engine that kept nothing, and fill the plays from the watch history again.
 */
class NeuroEngineStartWaitTest {
    private val brain = UserBrain(totalInteractions = 7)

    private fun storeKeeping(plays: Int): NeuroContentStore {
        var read = false
        val kept = List(plays) { NeuroContentStore.StoredPlay(at = it.toLong()) }
        return mockk(relaxed = true) {
            coEvery { load() } answers { read = true }
            every { plays() } answers { if (read) kept else emptyList() }
        }
    }

    private fun engine(store: NeuroContentStore): FlowNeuroEngine {
        val storage: NeuroStorage = mockk(relaxed = true) { coEvery { load() } returns brain }
        return FlowNeuroEngine(
            mockk(relaxed = true),
            storage,
            store,
            learningPaused = { false },
            titleSearching = { false },
            liveInterests = { true },
        )
    }

    @Test
    fun `plays kept from earlier are read before the watch history is asked for them`() =
        runBlocking<Unit> {
            val store = storeKeeping(NeuroLiveInterests.MIN_PLAYS)
            val engine = engine(store)
            var reads = 0

            engine.backfillLivePlays {
                reads++
                emptyList()
            }

            assertThat(reads).isEqualTo(0)
            coVerify(exactly = 1) { store.load() }
            engine.shutdown()
        }

    @Test
    fun `too few plays kept still takes them from the watch history, once the kept ones are read`() =
        runBlocking<Unit> {
            val store = storeKeeping(NeuroLiveInterests.MIN_PLAYS - 1)
            val engine = engine(store)
            var keptWhenRead = -1

            engine.backfillLivePlays {
                keptWhenRead = store.plays().size
                emptyList()
            }

            assertThat(keptWhenRead).isEqualTo(NeuroLiveInterests.MIN_PLAYS - 1)
            engine.shutdown()
        }
}
