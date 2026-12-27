package io.github.aedev.flow.data.recognition

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class RecognitionTriesTest {
    private val match = RecognitionResult(trackId = "1", title = "Salt Line", artist = "Harbour Lights")
    private var secondsHeard = 0
    private var listeningDone = false
    private val clips = mutableListOf<Int>()

    /** One chunk of [BYTES_PER_SECOND] bytes each second, for [seconds] seconds. */
    private fun microphone(seconds: Int = 12): Flow<ByteArray> =
        flow {
            repeat(seconds) {
                delay(1_000)
                secondsHeard++
                emit(ByteArray(BYTES_PER_SECOND))
            }
        }

    private suspend fun listen(
        chunks: Flow<ByteArray> = microphone(),
        tryMatch: suspend (Int) -> TryOutcome,
    ): TryOutcome =
        recognizeWhileListening(chunks, BYTES_PER_SECOND, onListeningDone = { listeningDone = true }) { pcm ->
            val seconds = pcm.size / BYTES_PER_SECOND
            clips += seconds
            tryMatch(seconds)
        }

    @Test
    fun `a match on the first early try stops listening`() =
        runTest {
            val outcome = listen { TryOutcome.Match(match) }

            assertThat(outcome).isEqualTo(TryOutcome.Match(match))
            assertThat(clips).containsExactly(3)
            assertThat(secondsHeard).isLessThan(5)
            assertThat(listeningDone).isFalse()
        }

    @Test
    fun `a no-match keeps listening for the next try`() =
        runTest {
            val outcome = listen { seconds -> if (seconds < 6) TryOutcome.NoMatch else TryOutcome.Match(match) }

            assertThat(outcome).isEqualTo(TryOutcome.Match(match))
            assertThat(clips).containsExactly(3, 6).inOrder()
        }

    @Test
    fun `no match anywhere tries three times and ends after the full clip`() =
        runTest {
            val outcome = listen { TryOutcome.NoMatch }

            assertThat(outcome).isEqualTo(TryOutcome.NoMatch)
            assertThat(clips).containsExactly(3, 6, 12).inOrder()
            assertThat(listeningDone).isTrue()
        }

    @Test
    fun `a failure ends the recognition at the first try`() =
        runTest {
            val offline = IOException("Unable to resolve host")

            val outcome = listen { TryOutcome.Failed(offline) }

            assertThat(outcome).isEqualTo(TryOutcome.Failed(offline))
            assertThat(clips).containsExactly(3)
            assertThat(secondsHeard).isLessThan(5)
        }

    @Test
    fun `a slow try is followed by the newest clip, not every one it missed`() =
        runTest {
            val outcome =
                listen { seconds ->
                    if (seconds == 3) delay(10_000)
                    TryOutcome.NoMatch
                }

            assertThat(outcome).isEqualTo(TryOutcome.NoMatch)
            assertThat(clips).containsExactly(3, 12).inOrder()
        }

    @Test
    fun `a microphone that stops early still gets a last try with all it heard`() =
        runTest {
            listen(chunks = microphone(seconds = 5)) { TryOutcome.NoMatch }

            assertThat(clips).containsExactly(3, 5).inOrder()
            assertThat(listeningDone).isTrue()
        }

    @Test
    fun `nothing heard is an error, not a no-match`() {
        assertThrows(IllegalStateException::class.java) {
            runTest { listen(chunks = emptyFlow()) { TryOutcome.NoMatch } }
        }
    }

    private companion object {
        const val BYTES_PER_SECOND = 10
    }
}
