package io.github.aedev.flow.data.contentfilter.aislist

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class AiHideTallyTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file by lazy { File(folder.root, "ai_hidden_tally.json") }
    private var now = 1_000L

    private fun TestScope.tally() =
        AiHideTally(
            file = { file },
            scope = backgroundScope,
            io = StandardTestDispatcher(testScheduler),
            clock = { now },
        )

    @Test
    fun `a known id is counted once and the first hide sets since`() =
        runTest {
            val tally = tally()

            repeat(3) { tally.recordChannel("UCa", "A") }
            now = 2_000L
            tally.recordChannel("UCb", "B")
            tally.recordArtist("UCa", "A")
            runCurrent()

            assertThat(tally.counts.first()).isEqualTo(AiHideCounts(channels = 2, artists = 1, sinceMs = 1_000L))
        }

    @Test
    fun `blank ids are ignored`() =
        runTest {
            val tally = tally()

            tally.recordChannel("", "Nobody")
            runCurrent()

            assertThat(tally.counts.first()).isEqualTo(AiHideCounts.EMPTY)
        }

    @Test
    fun `growth saves once after the debounce and repeats do not save`() =
        runTest {
            val tally = tally()

            tally.recordChannel("UCa", "A")
            tally.recordChannel("UCb", "B")
            advanceTimeBy(4_999)
            runCurrent()
            assertThat(file.exists()).isFalse()

            advanceTimeBy(2)
            runCurrent()
            assertThat(file.exists()).isTrue()
            val saved = file.readText()

            tally.recordChannel("UCa", "A")
            advanceTimeBy(10_000)
            runCurrent()
            assertThat(file.readText()).isEqualTo(saved)
        }

    @Test
    fun `a saved tally loads back with its first-hidden times`() =
        runTest {
            val first = tally()
            first.recordChannel("UCa", "A")
            now = 5_000L
            first.recordArtist("UCx", "X")
            advanceTimeBy(6_000)
            runCurrent()

            now = 9_000L
            val second = tally()
            second.recordChannel("UCa", "A")
            runCurrent()

            assertThat(second.counts.first()).isEqualTo(AiHideCounts(channels = 1, artists = 1, sinceMs = 1_000L))
            val stored = aiListJson.decodeFromString(StoredAiHideTally.serializer(), file.readText())
            assertThat(stored.channels).containsExactly(AiHiddenEntry("UCa", "A", 1_000L))
            assertThat(stored.artists).containsExactly(AiHiddenEntry("UCx", "X", 5_000L))
        }

    @Test
    fun `reset clears the counts and the file, and since restarts at the next hide`() =
        runTest {
            val tally = tally()
            tally.recordChannel("UCa", "A")
            advanceTimeBy(6_000)
            runCurrent()

            tally.reset()
            assertThat(tally.counts.first()).isEqualTo(AiHideCounts.EMPTY)
            assertThat(aiListJson.decodeFromString(StoredAiHideTally.serializer(), file.readText())).isEqualTo(StoredAiHideTally())

            now = 50_000L
            tally.recordChannel("UCa", "A")
            runCurrent()
            assertThat(tally.counts.first()).isEqualTo(AiHideCounts(channels = 1, artists = 0, sinceMs = 50_000L))
        }

    @Test
    fun `a nameless entry takes the first name it is given`() =
        runTest {
            val tally = tally()
            tally.recordArtist("UCx", "")
            tally.recordArtist("UCx", "X")
            tally.recordArtist("UCx", "Other")
            advanceTimeBy(6_000)
            runCurrent()

            val stored = aiListJson.decodeFromString(StoredAiHideTally.serializer(), file.readText())
            assertThat(stored.artists).containsExactly(AiHiddenEntry("UCx", "X", 1_000L))
        }

    @Test
    fun `entries list newest first and leave out what was shown again`() =
        runTest {
            val tally = tally()
            tally.recordChannel("UCa", "A")
            now = 2_000L
            tally.recordChannel("UCb", "B")
            now = 3_000L
            tally.recordArtist("UCx", "X")
            runCurrent()

            val entries = tally.entries.first()
            assertThat(entries.channels.map { it.id }).containsExactly("UCb", "UCa").inOrder()
            assertThat(entries.artists.map { it.id }).containsExactly("UCx")

            val shown = entries.without(setOf("UCb", "UCx"))
            assertThat(shown.channels.map { it.id }).containsExactly("UCa")
            assertThat(shown.artists).isEmpty()
            assertThat(tally.counts.first()).isEqualTo(AiHideCounts(channels = 2, artists = 1, sinceMs = 1_000L))
        }
}
