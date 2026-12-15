package io.github.aedev.flow.data.playlist

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test

class LookUpInChunksTest {
    private class UnknownId : RuntimeException()

    private val requests = mutableListOf<List<String>>()

    private fun answering(unknown: Set<String> = emptySet()): suspend (List<String>) -> Result<List<String>> =
        { chunk ->
            requests += chunk
            if (chunk.any(unknown::contains)) Result.failure(UnknownId()) else Result.success(chunk.map { "named:$it" })
        }

    private val ids = (1..12).map { "id$it" }

    @Test
    fun `ids go out in chunks of the given size`() =
        runTest {
            val named = lookUpInChunks(ids, chunkSize = 5, splitOn = { it is UnknownId }, fetch = answering())

            assertThat(named).hasSize(12)
            assertThat(requests.map { it.size }).containsExactly(5, 5, 2).inOrder()
        }

    @Test
    fun `an unknown id is split away and the rest of its chunk is still named`() =
        runTest {
            val named = lookUpInChunks(ids, chunkSize = 4, splitOn = { it is UnknownId }, fetch = answering(setOf("id3")))

            assertThat(named).containsExactlyElementsIn((ids - "id3").map { "named:$it" })
            assertThat(requests.filter { "id3" in it }.last()).containsExactly("id3")
        }

    @Test
    fun `any other failure leaves its chunk unnamed without splitting`() =
        runTest {
            val named =
                lookUpInChunks(ids, chunkSize = 6, splitOn = { it is UnknownId }) { chunk ->
                    requests += chunk
                    if ("id1" in chunk) Result.failure(IllegalStateException()) else Result.success(chunk)
                }

            assertThat(named).containsExactlyElementsIn(ids.drop(6))
            assertThat(requests).hasSize(2)
        }
}
