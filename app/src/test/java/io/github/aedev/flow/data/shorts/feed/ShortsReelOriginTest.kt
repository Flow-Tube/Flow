package io.github.aedev.flow.data.shorts.feed

import io.github.aedev.flow.data.model.ShortVideo
import io.github.aedev.flow.data.recommendation.ShortsSeedSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Shorts log compares the lanes, so every reel must carry the lane it really came from and the lanes an even share. */
class ShortsReelOriginTest {
    private val bench = ShortsFeedBenchmark()
    private val origins = LinkedHashMap<String, ShortsReelOrigin>()

    private fun pager(evenLanes: Boolean = false): ShortsFeedPager {
        val context =
            object : ShortsFeedContext by bench.context {
                override suspend fun profile() = bench.context.profile().copy(evenLanes = evenLanes)
            }
        return ShortsFeedPager(bench.sources, bench.engine, context, onServed = origins::putAll)
    }

    @Test
    fun `every reel of a page is reported with its lane`() =
        runBlocking {
            val pager = pager()
            val served = pager.open(null) + pager.nextPage()

            assertEquals(served.map { it.id }.toSet(), origins.keys)
            served.forEach { reel ->
                val lane =
                    when (reel.id.substringBefore('-')) {
                        "r" -> ShortsFeedLane.RELATED
                        "x" -> ShortsFeedLane.EXPLORE
                        "d" -> ShortsFeedLane.DISCOVERY
                        else -> ShortsFeedLane.SUBSCRIPTIONS
                    }
                assertEquals(reel.id, lane, origins.getValue(reel.id).lane)
            }
            assertEquals(setOf(1, 2), origins.values.map { it.page }.toSet())
        }

    @Test
    fun `a related reel names its seed and a found one its search`() =
        runBlocking {
            pager().open(null)

            val related = origins.entries.first { it.value.lane == ShortsFeedLane.RELATED }
            assertTrue(related.key.startsWith("r-${related.value.seedId}-"))
            assertEquals(ShortsSeedSource.LIKED, related.value.seedKind)
            assertNull(related.value.query)

            val found = origins.entries.first { it.value.lane == ShortsFeedLane.DISCOVERY }
            assertTrue(found.key.startsWith("d-${found.value.query}-"))
            assertNull(found.value.seedId)
        }

    @Test
    fun `more like this is reported as its own kind of seed`() =
        runBlocking {
            val pager = pager()
            pager.open(null)

            val chain = pager.chainFrom(ShortVideo(id = "wanted", thumbnailUrl = ""))

            assertTrue(chain.isNotEmpty())
            chain.forEach { reel ->
                assertEquals("wanted", origins.getValue(reel.id).seedId)
                assertEquals(ShortsSeedSource.WANT_MORE, origins.getValue(reel.id).seedKind)
                assertEquals(0, origins.getValue(reel.id).page)
            }
        }

    @Test
    fun `while recording each lane gets a quarter of the page`() {
        val quotas = shortsFeedQuotas(16, ShortsFeedProfile(setOf("UCa"), isColdStart = false, evenLanes = true))
        assertTrue(quotas.values.all { it == 4 })

        val unsubscribed = shortsFeedQuotas(16, ShortsFeedProfile(emptySet(), isColdStart = false, evenLanes = true))
        assertEquals(0, unsubscribed[ShortsFeedLane.SUBSCRIPTIONS])
        assertEquals(16, unsubscribed.values.sum())
    }

    @Test
    fun `even shares hold over several pages`() =
        runBlocking {
            val pager = pager(evenLanes = true)
            pager.open(null)
            origins.clear()
            repeat(3) { pager.nextPage() }

            val lanes = origins.values.groupingBy { it.lane }.eachCount()
            assertEquals(ShortsFeedLane.entries.associateWith { 12 }, lanes)
            assertTrue(origins.values.all { it.evenLanes })
        }

    @Test
    fun `the mix is as before while nothing records`() =
        runBlocking {
            pager().open(null)

            assertFalse(origins.values.any { it.evenLanes })
            assertEquals(5, origins.values.count { it.lane == ShortsFeedLane.RELATED })
        }
}
