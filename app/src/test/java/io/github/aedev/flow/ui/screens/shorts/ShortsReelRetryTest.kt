package io.github.aedev.flow.ui.screens.shorts

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ShortsReelRetryTest {
    private val online = MutableStateFlow(true)
    private val lookups = mutableListOf<Long>()
    private var refused = false

    private fun TestScope.retry(answers: (attempt: Int) -> Boolean) =
        backgroundScope.async {
            retryReelLookup(online, isRefused = { refused }) {
                lookups += currentTime
                answers(lookups.size)
            }
        }

    @Test
    fun `a reel whose first lookup timed out is looked up again until it is found`() =
        runTest {
            val found = retry { attempt -> attempt == 2 }

            advanceTimeBy(HOUR_MS)

            assertThat(found.await()).isTrue()
            assertThat(lookups).containsExactly(1_000L, 3_000L).inOrder()
        }

    @Test
    fun `a reel YouTube refused is not asked for again`() =
        runTest {
            refused = true

            val found = retry { true }
            advanceTimeBy(HOUR_MS)

            assertThat(found.await()).isFalse()
            assertThat(lookups).isEmpty()
        }

    @Test
    fun `a refusal on a later try ends the tries`() =
        runTest {
            val found =
                retry {
                    refused = true
                    false
                }
            advanceTimeBy(HOUR_MS)

            assertThat(found.await()).isFalse()
            assertThat(lookups).hasSize(1)
        }

    @Test
    fun `the tries run out instead of asking for as long as the reel is on screen`() =
        runTest {
            val found = retry { false }

            advanceTimeBy(HOUR_MS)

            assertThat(lookups).containsExactly(1_000L, 3_000L, 7_000L, 15_000L).inOrder()
            assertThat(found.isCompleted).isFalse()
        }

    @Test
    fun `the tries start over when the connection comes back`() =
        runTest {
            var connected = false
            val found = retry { connected }
            advanceTimeBy(HOUR_MS)
            lookups.clear()

            online.value = false
            advanceTimeBy(HOUR_MS)
            assertThat(lookups).isEmpty()

            connected = true
            online.value = true
            advanceTimeBy(1_001L)

            assertThat(found.await()).isTrue()
            assertThat(lookups).hasSize(1)
        }

    @Test
    fun `a network Android calls offline still gets its tries`() =
        runTest {
            online.value = false

            val found = retry { true }
            advanceTimeBy(HOUR_MS)

            assertThat(found.await()).isTrue()
        }

    @Test
    fun `swiping on stops the tries`() =
        runTest {
            val found = retry { false }
            advanceTimeBy(1_001L)

            found.cancel()
            runCurrent()
            advanceTimeBy(HOUR_MS)

            assertThat(lookups).hasSize(1)
        }

    private companion object {
        const val HOUR_MS = 3_600_000L
    }
}
