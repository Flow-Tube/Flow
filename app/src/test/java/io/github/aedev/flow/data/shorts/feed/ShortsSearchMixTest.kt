package io.github.aedev.flow.data.shorts.feed

import io.github.aedev.flow.data.model.ShortVideo
import org.junit.Assert.assertEquals
import org.junit.Test

class ShortsSearchMixTest {
    private fun search(
        name: String,
        count: Int,
    ) = List(count) { ShortVideo(id = "$name$it", thumbnailUrl = "") }

    private fun mixed(vararg searches: List<ShortVideo>) = mixShortsSearches(searches.toList(), perSearch = 3).map { it.id }

    @Test
    fun `the searches take turns and each gives its first few`() {
        assertEquals(listOf("a0", "b0", "a1", "b1", "a2", "b2"), mixed(search("a", 40), search("b", 40)))
    }

    @Test
    fun `a search with little gives what it has`() {
        assertEquals(listOf("a0", "b0", "a1", "a2"), mixed(search("a", 40), search("b", 1), emptyList()))
    }

    @Test
    fun `no search gives nothing`() {
        assertEquals(emptyList<String>(), mixed())
    }
}
