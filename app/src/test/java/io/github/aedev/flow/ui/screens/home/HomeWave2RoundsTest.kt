package io.github.aedev.flow.ui.screens.home

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeWave2RoundsTest {
    private val queries = List(9) { "query $it" }

    private class Recorder(
        private val answer: suspend (String) -> List<Video> = { listOf(mockk(relaxed = true)) },
    ) {
        val asked = mutableListOf<String>()
        var running = 0
        var peak = 0

        suspend fun ask(query: String): List<Video> {
            asked += query
            running++
            peak = maxOf(peak, running)
            try {
                delay(100)
                return answer(query)
            } finally {
                running--
            }
        }
    }

    @Test
    fun `a round never runs more queries than its size`() =
        runTest {
            val recorder = Recorder()

            askInRounds(queries, roundSize = 4, ask = recorder::ask)

            assertThat(recorder.peak).isEqualTo(4)
        }

    @Test
    fun `a small heap asks two at a time`() =
        runTest {
            val recorder = Recorder()

            askInRounds(queries, roundSize = HomeFirstRound.forHeap(isSmallHeap = true).discoveryRound, ask = recorder::ask)

            assertThat(recorder.peak).isEqualTo(2)
        }

    @Test
    fun `every query is asked exactly once and answered in order`() =
        runTest {
            val recorder = Recorder()

            val results = askInRounds(queries, roundSize = 4, ask = recorder::ask)

            assertThat(recorder.asked).containsExactlyElementsIn(queries)
            assertThat(results.map { it.first }).containsExactlyElementsIn(queries).inOrder()
            assertThat(results.all { it.second.size == 1 }).isTrue()
        }

    @Test
    fun `the next round starts only after the last one ends`() =
        runTest {
            askInRounds(queries, roundSize = 4, ask = Recorder()::ask)

            assertThat(currentTime).isEqualTo(300)
        }

    @Test
    fun `a slow or failing query yields nothing and is not asked again`() =
        runTest {
            val recorder =
                Recorder { query ->
                    when (query) {
                        "query 1" -> delay(60_000).let { emptyList() }
                        "query 2" -> error("bad page")
                        else -> listOf(mockk(relaxed = true))
                    }
                }

            val results = askInRounds(queries, roundSize = 4, ask = recorder::ask).toMap()

            assertThat(results.getValue("query 1")).isEmpty()
            assertThat(results.getValue("query 2")).isEmpty()
            assertThat(results.getValue("query 3")).hasSize(1)
            assertThat(recorder.asked.count { it == "query 1" }).isEqualTo(1)
            assertThat(recorder.asked).hasSize(queries.size)
        }
}
