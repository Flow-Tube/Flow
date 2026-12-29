package io.github.aedev.flow.data.shorts.feed

import io.github.aedev.flow.data.model.ShortVideo
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.model.toShortVideo
import io.github.aedev.flow.data.recommendation.FlowNeuroEngine
import io.github.aedev.flow.data.recommendation.NeuroContentStore
import io.github.aedev.flow.data.recommendation.NeuroMaintenance
import io.github.aedev.flow.data.recommendation.NeuroStorage
import io.github.aedev.flow.data.recommendation.UserBrain
import io.github.aedev.flow.innertube.pages.reel.toReelLockups
import io.github.aedev.flow.utils.protobuf.ProtobufWriter
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLEncoder
import java.util.Base64

/**
 * The search lane from YouTube's answer to the page, ranked by the real engine. The benchmark's engine
 * returns everything and its reels have channels, so it could not see that two of forty were left.
 */
class ShortsSearchLaneTest {
    private val bench = ShortsFeedBenchmark()
    private val origins = LinkedHashMap<String, ShortsReelOrigin>()
    private var filters = ShortsFeedFilters()
    private var searchesSent = 0

    private val brain = UserBrain(schemaVersion = NeuroMaintenance.TARGET_SCHEMA_VERSION, languageProfile = "en")
    private val storage: NeuroStorage = mockk(relaxed = true) { coEvery { load() } returns brain }
    private val neuro =
        FlowNeuroEngine(
            mockk(relaxed = true),
            storage,
            NeuroContentStore(mockk(relaxed = true)),
            learningPaused = { false },
            titleSearching = { false },
            liveInterests = { false },
        )

    @After
    fun tearDown() = neuro.shutdown()

    private val words =
        listOf("Sourdough", "Lighthouse", "Origami", "Glacier", "Violin", "Beekeeping", "Pottery", "Falcon", "Telescope", "Bonsai")

    private fun channel(
        query: String,
        index: Int,
    ) = "UC" + "$query$index".filter(Char::isLetterOrDigit).padEnd(22, 'x')

    /** Forty reels of forty channels as the Shorts search lists them: a title and views, the channel only in the params. */
    private fun answer(query: String): List<ShortVideo> {
        val items =
            (0 until 40).joinToString(",") { i ->
                val token = ProtobufWriter.encode { writeString(23, channel(query, i)) }
                val params = URLEncoder.encode(Base64.getEncoder().encodeToString(token), "UTF-8")
                """
                { "shortsLockupViewModel": {
                  "onTap": { "innertubeCommand": { "reelWatchEndpoint": { "videoId": "${reelId(query, i)}", "params": "$params" } } },
                  "overlayMetadata": {
                    "primaryText": { "content": "${words[i % 10]} ${words[(i / 10 + i + 3) % 10]} number $i" },
                    "secondaryText": { "content": "1.2K views" }
                  }
                } }
                """
            }
        return Json
            .parseToJsonElement("""{ "items": [ $items ] }""")
            .jsonObject
            .toReelLockups()
            .map { it.toShortVideo() }
    }

    private fun reelId(
        query: String,
        index: Int,
    ) = "d-$query-$index"

    private fun pager(ranked: Boolean = true): ShortsFeedPager {
        val sources =
            object : ShortsFeedSources by bench.sources {
                override suspend fun discovery(query: String): List<ShortVideo> {
                    searchesSent++
                    return answer(query)
                }
            }
        val engine =
            object : ShortsFeedEngine by bench.engine {
                override suspend fun rank(
                    videos: List<Video>,
                    subscribedChannelIds: Set<String>,
                ): List<Video> = if (ranked) neuro.rank(videos, subscribedChannelIds) else videos
            }
        val context =
            object : ShortsFeedContext by bench.context {
                override suspend fun filters() = filters
            }
        return ShortsFeedPager(sources, engine, context, onServed = origins::putAll)
    }

    private fun found() = origins.values.filter { it.lane == ShortsFeedLane.DISCOVERY }

    @Test
    fun `every page gets its full share of found reels`() =
        runBlocking {
            val pager = pager()
            pager.open(null)
            repeat(5) { pager.nextPage() }

            assertEquals(
                (1..6).associateWith { 3 },
                found().groupingBy { it.page }.eachCount(),
            )
        }

    @Test
    fun `a page holds more than one search and no search holds the lane`() =
        runBlocking {
            val pager = pager()
            pager.open(null)
            repeat(5) { pager.nextPage() }

            found().groupBy { it.page }.forEach { (page, reels) ->
                assertTrue("page $page", reels.map { it.query }.distinct().size >= 2)
            }
            assertTrue(
                found()
                    .groupingBy { it.query }
                    .eachCount()
                    .values
                    .all { it <= 4 },
            )
        }

    @Test
    fun `keeping more needs no more searches`() =
        runBlocking {
            val pager = pager()
            pager.open(null)
            repeat(5) { pager.nextPage() }

            assertTrue("$searchesSent searches for six pages", searchesSent <= 3 + 5 * 2)
        }

    @Test
    fun `watched reels and hidden channels do not use up a search's places`() =
        runBlocking {
            val searches = (1..3).map { "q0-$it" }
            filters =
                ShortsFeedFilters(
                    watchedIds = searches.flatMap { q -> (0 until 15).map { reelId(q, it) } }.toSet(),
                    seenIds = searches.flatMap { q -> (15 until 25).map { reelId(q, it) } }.toSet(),
                    excludedChannelIds = searches.flatMap { q -> (25 until 32).map { channel(q, it) } }.toSet(),
                )

            // As listed, so that what may not be shown comes first.
            pager(ranked = false).open(null)

            val shown = origins.filterValues { it.lane == ShortsFeedLane.DISCOVERY }.keys
            assertEquals(3, shown.size)
            assertTrue("$shown", shown.all { it.substringAfterLast('-').toInt() >= 32 })
        }
}
