package io.github.aedev.flow.data.music.similarity

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

class MusicSimilarityTest {
    private class FakeSource(
        var available: Boolean = true,
        var tracks: Result<List<Pair<String, String>>> = Result.success(emptyList()),
        var facts: Result<ArtistFacts?> = Result.success(null),
        val gate: CompletableDeferred<Unit>? = null,
    ) : SimilaritySource {
        var calls = 0

        override suspend fun isAvailable() = available

        override suspend fun similarTracks(
            artist: String,
            title: String,
            limit: Int,
        ): Result<List<Pair<String, String>>> {
            calls++
            gate?.await()
            return tracks
        }

        override suspend fun similarArtists(
            artist: String,
            limit: Int,
        ): Result<List<String>> = tracks.map { list -> list.map { it.first } }

        override suspend fun artistFacts(artist: String): Result<ArtistFacts?> = facts
    }

    private var now = 0L

    private fun TestScope.similarity(vararg sources: SimilaritySource) = MusicSimilarity(sources.toList(), backgroundScope, clock = { now })

    @Test
    fun `last fm answers first when it works`() =
        runTest {
            val lastFm = FakeSource(tracks = Result.success(listOf("A" to "a")))
            val open = FakeSource(tracks = Result.success(listOf("B" to "b")))

            assertThat(similarity(lastFm, open).similarTracks("X", "x", 10)).containsExactly("A" to "a")
            assertThat(open.calls).isEqualTo(0)
        }

    @Test
    fun `open data answers when last fm is backing off, failing or empty`() =
        runTest {
            val open = FakeSource(tracks = Result.success(listOf("B" to "b")))

            val backingOff = FakeSource(available = false, tracks = Result.success(listOf("A" to "a")))
            assertThat(similarity(backingOff, open).similarTracks("X", "x", 10)).containsExactly("B" to "b")
            assertThat(backingOff.calls).isEqualTo(0)

            val failing = FakeSource(tracks = Result.failure(IOException("Pro Required")))
            assertThat(similarity(failing, open).similarTracks("X", "x", 10)).containsExactly("B" to "b")

            val empty = FakeSource()
            assertThat(similarity(empty, open).similarTracks("X", "x", 10)).containsExactly("B" to "b")
        }

    @Test
    fun `nothing is asked when open data is off and last fm is unavailable`() =
        runTest {
            val lastFm = FakeSource(available = false)
            val open = FakeSource(available = false, tracks = Result.success(listOf("B" to "b")))

            assertThat(similarity(lastFm, open).similarTracks("X", "x", 10)).isEmpty()
            assertThat(open.calls).isEqualTo(0)
        }

    @Test
    fun `answers are kept for six hours and failures are not`() =
        runTest {
            val source = FakeSource(tracks = Result.failure(IOException()))
            val similarity = similarity(source)

            assertThat(similarity.similarTracks("X", "x", 10)).isEmpty()
            source.tracks = Result.success(listOf("A" to "a"))
            assertThat(similarity.similarTracks("X", "x", 10)).containsExactly("A" to "a")
            assertThat(similarity.similarTracks(" x ", "X", 10)).containsExactly("A" to "a")
            assertThat(source.calls).isEqualTo(2)

            now += 6 * 60 * 60 * 1000L
            similarity.similarTracks("X", "x", 10)
            assertThat(source.calls).isEqualTo(3)
        }

    @Test
    fun `a lookup already in flight is shared`() =
        runTest(StandardTestDispatcher()) {
            val gate = CompletableDeferred<Unit>()
            val source = FakeSource(tracks = Result.success(listOf("A" to "a")), gate = gate)
            val similarity = similarity(source)

            val first = async { similarity.similarTracks("X", "x", 10) }
            val second = async { similarity.similarTracks("X", "x", 10) }
            advanceUntilIdle()
            gate.complete(Unit)

            assertThat(first.await()).containsExactly("A" to "a")
            assertThat(second.await()).containsExactly("A" to "a")
            assertThat(source.calls).isEqualTo(1)
        }

    @Test
    fun `facts are merged, the earlier source winning where both have a value`() =
        runTest {
            val lastFm = FakeSource(facts = Result.success(ArtistFacts(listeners = 5, genres = listOf("seen live"))))
            val open = FakeSource(facts = Result.success(ArtistFacts(area = "Canada", genres = listOf("pop"), listeners = 1)))

            val facts = similarity(lastFm, open).artistFacts("X")

            assertThat(facts).isEqualTo(ArtistFacts(area = "Canada", genres = listOf("seen live"), listeners = 5))
        }

    @Test
    fun `no facts is null`() =
        runTest {
            assertThat(similarity(FakeSource()).artistFacts("X")).isNull()
        }
}
