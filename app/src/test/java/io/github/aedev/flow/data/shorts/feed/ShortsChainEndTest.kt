package io.github.aedev.flow.data.shorts.feed

import io.github.aedev.flow.data.model.ShortVideo
import io.github.aedev.flow.data.recommendation.ShortsSeedInput
import io.github.aedev.flow.data.recommendation.ShortsSeedSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A related chain the viewer keeps skipping has to end, and not come back from its own seed. */
class ShortsChainEndTest {
    private val bench = ShortsFeedBenchmark()
    private val origins = LinkedHashMap<String, ShortsReelOrigin>()
    private val offered = mutableListOf<List<ShortsSeedInput>>()

    /** Takes the first candidate every time, as the real selector does once every seed has been used lately. */
    private val engine =
        object : ShortsFeedEngine by bench.engine {
            override suspend fun selectSeeds(
                candidates: List<ShortsSeedInput>,
                maxSeeds: Int,
            ): List<String> {
                offered += candidates
                return candidates.take(maxSeeds).map { it.id }
            }
        }

    private fun pager() = ShortsFeedPager(bench.sources, engine, bench.context, onServed = origins::putAll)

    private fun reelsOf(
        seed: String,
        page: List<ShortVideo>,
    ) = page.map { it.id }.filter { origins.getValue(it).seedId == seed }

    private suspend fun ShortsFeedPager.pages(count: Int) = (1..count).flatMap { nextPage() }

    @Test
    fun `three skips in a row end the chain and another seed takes over`() =
        runBlocking {
            val pager = pager()
            val chain = reelsOf("seed-1", pager.open(null) + pager.pages(1))
            assertTrue("$chain", chain.size >= 3)

            assertEquals(emptySet<String>(), pager.noteLeft(chain[0], skipped = true))
            assertEquals(emptySet<String>(), pager.noteLeft(chain[1], skipped = true))
            assertEquals(chain.toSet(), pager.noteLeft(chain[2], skipped = true))

            val later = pager.pages(8)
            assertEquals(emptyList<String>(), reelsOf("seed-1", later))
            assertTrue(later.any { origins.getValue(it.id).lane == ShortsFeedLane.RELATED })
            assertTrue(offered.last().isNotEmpty())
            assertFalse(offered.last().any { it.id == "seed-1" })
        }

    @Test
    fun `a chain nobody skips goes on`() =
        runBlocking {
            val pager = pager()
            pager.open(null)

            assertTrue(reelsOf("seed-1", pager.pages(4)).isNotEmpty())
        }

    @Test
    fun `a reel that was not skipped starts the count again and one reel counts once`() =
        runBlocking {
            val pager = pager()
            val chain = reelsOf("seed-1", pager.open(null) + pager.pages(2))

            listOf(chain[0] to true, chain[1] to true, chain[2] to false, chain[3] to true, chain[3] to true, chain[4] to true)
                .forEach { (reel, skipped) -> assertEquals(emptySet<String>(), pager.noteLeft(reel, skipped)) }
            assertTrue(pager.noteLeft(chain[5], skipped = true).isNotEmpty())
        }

    @Test
    fun `skipping reels of the other lanes ends nothing`() =
        runBlocking {
            val pager = pager()
            val others = pager.open(null).filter { origins.getValue(it.id).lane != ShortsFeedLane.RELATED }
            assertTrue(others.size > 3)

            others.forEach { assertEquals(emptySet<String>(), pager.noteLeft(it.id, skipped = true)) }
        }

    @Test
    fun `asking for more like a reel opens its chain again`() =
        runBlocking {
            val pager = pager()
            val chain = reelsOf("seed-1", pager.open(null) + pager.pages(1))
            chain.take(3).forEach { pager.noteLeft(it, skipped = true) }

            pager.chainFrom(ShortVideo(id = "seed-1", thumbnailUrl = ""))

            assertTrue(reelsOf("seed-1", pager.pages(4)).isNotEmpty())
        }

    @Test
    fun `a reel looked at and then skipped is no seed, unless more of it was asked for`() =
        runBlocking {
            val pager = pager()
            pager.open(null)
            val looked = ShortVideo(id = "looked", thumbnailUrl = "")
            val stayed = ShortVideo(id = "stayed", thumbnailUrl = "")
            listOf(looked, stayed).forEach(pager::noteDwell)
            pager.chainFrom(ShortVideo(id = "wanted", thumbnailUrl = ""))
            listOf("looked", "wanted").forEach { pager.noteLeft(it, skipped = true) }
            pager.noteLeft("stayed", skipped = false)

            // Far enough for the opening chains and the one asked for to run out.
            pager.pages(40)

            val session = offered.last().filter { it.source != ShortsSeedSource.LIKED }.map { it.id }
            assertEquals(listOf("stayed", "wanted"), session)
        }
}
