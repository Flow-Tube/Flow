/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.screens.home

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.recommendation.FeedExclusions
import io.github.aedev.flow.data.recommendation.LiveSplit
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** Passed subjects leave the first page's subscription and search lanes, stay reachable below, and never empty Home. */
class HomeLiveLanesTest {
    private val now = 1_000_000_000L

    private fun videos(
        prefix: String,
        count: Int,
        ageDays: Long = 10,
    ) = (1..count).map { index ->
        Video(
            id = "$prefix$index",
            title = "$prefix $index",
            channelName = "$prefix-channel-$index",
            channelId = "$prefix-channel-$index",
            thumbnailUrl = "",
            duration = 600,
            viewCount = 100,
            uploadDate = "$ageDays days ago",
            timestamp = now - ageDays * 24L * 60L * 60L * 1000L,
        )
    }

    /** Every video whose number is even is on a passed subject. */
    private val evenPassed: suspend (List<Video>) -> LiveSplit<Video> = { pool ->
        val (passed, live) = pool.partition { it.id.filter(Char::isDigit).toInt() % 2 == 0 }
        LiveSplit(live, passed)
    }

    private suspend fun lanes(
        live: (suspend (List<Video>) -> LiveSplit<Video>)?,
        subs: List<Video> = videos("subs", 40),
        search: List<Video> = videos("search", 40),
        related: List<Video> = videos("related", 40),
        rss: List<Video> = emptyList(),
    ): HomeFeedLanes {
        val relatedCandidates = related.mapIndexed { index, video -> GraphCandidate(video, "seed", 1.0, index, "cluster", 40, 1) }
        val taste = FeedTasteProfile(DURATION_COMFORT_DEFAULT_SEC, emptySet())
        return if (live == null) {
            buildHomeFeedLanes(
                rawSubs = subs,
                rawDiscovery = search,
                rawMemory = emptyList(),
                rawRelated = relatedCandidates,
                rssFeed = rss,
                watched = emptySet(),
                exclusions = FeedExclusions.NONE,
                isRecentlyShown = { false },
                taste = taste,
                now = now,
                freshSlotTarget = 3,
                subAvatarMap = emptyMap(),
                rank = { it },
            )
        } else {
            buildHomeFeedLanes(
                rawSubs = subs,
                rawDiscovery = search,
                rawMemory = emptyList(),
                rawRelated = relatedCandidates,
                rssFeed = rss,
                watched = emptySet(),
                exclusions = FeedExclusions.NONE,
                isRecentlyShown = { false },
                taste = taste,
                now = now,
                freshSlotTarget = 3,
                subAvatarMap = emptyMap(),
                rank = { it },
                live = live,
            )
        }
    }

    private fun page(lanes: HomeFeedLanes) = assembleHomeFeed(lanes, emptySet(), subCount = 20, totalInteractions = 200)

    private fun isEven(video: Video) = video.id.filter(Char::isDigit).toInt() % 2 == 0

    @Test
    fun `without the live test the lanes and the page are what they were`() =
        runTest {
            val plain = lanes(live = null)
            val allLive = lanes(live = { LiveSplit.allLive(it) })
            assertThat(allLive).isEqualTo(plain)
            assertThat(plain.passed).isEmpty()
            assertThat(page(allLive).videos).isEqualTo(page(plain).videos)
        }

    @Test
    fun `passed search results and subscription uploads leave the first page`() =
        runTest {
            val lanes = lanes(evenPassed)
            assertThat(lanes.bestDiscovery).isNotEmpty()
            assertThat(lanes.bestDiscovery.none(::isEven)).isTrue()
            assertThat(lanes.bestSubs).isNotEmpty()
            assertThat(lanes.bestSubs.none(::isEven)).isTrue()
            val shown = page(lanes).videos
            assertThat(shown.filter { it.id.startsWith("search") || it.id.startsWith("subs") }.none(::isEven)).isTrue()
            assertThat(shown.size).isAtLeast(HOME_TARGET_SIZE / 2)
        }

    @Test
    fun `related videos are never held back`() =
        runTest {
            val plain = lanes(live = null)
            val split = lanes(evenPassed)
            assertThat(split.bestRelated).isEqualTo(plain.bestRelated)
            assertThat(split.bestRelated.any(::isEven)).isTrue()
            assertThat(page(split).videos.any { it.id.startsWith("related") && isEven(it) }).isTrue()
        }

    @Test
    fun `a passed upload stays in the backlog later pages draw on`() =
        runTest {
            val lanes = lanes(evenPassed)
            assertThat(lanes.subsByRecency).hasSize(40)
            assertThat(lanes.subsByRecency.any(::isEven)).isTrue()
            assertThat(page(lanes).subsBacklog.any(::isEven)).isTrue()
        }

    @Test
    fun `a fresh upload on a passed subject is not pinned to the top`() =
        runTest {
            val fresh = videos("fresh", 6, ageDays = 0)
            val lanes = lanes(evenPassed, subs = fresh + videos("subs", 20), rss = fresh)
            val top = lanes.pinnedFresh + lanes.overflowFresh
            assertThat(top).isNotEmpty()
            assertThat(top.none(::isEven)).isTrue()
            assertThat(lanes(live = null, subs = fresh + videos("subs", 20), rss = fresh).pinnedFresh.any(::isEven)).isTrue()
        }

    @Test
    fun `when nearly everything has passed Home still fills half a page from the passed cards`() =
        runTest {
            val allPassed: suspend (List<Video>) -> LiveSplit<Video> = { LiveSplit(emptyList(), it) }
            val lanes = lanes(allPassed, related = videos("related", 4))
            assertThat(lanes.bestSubs).isEmpty()
            assertThat(lanes.bestDiscovery).isEmpty()
            assertThat(lanes.passed).hasSize(80)
            val shown = page(lanes).videos
            assertThat(shown).hasSize(HOME_TARGET_SIZE / 2)
            assertThat(shown.take(4).all { it.id.startsWith("related") }).isTrue()
            assertThat(shown.map { it.id }).containsNoDuplicates()
        }

    @Test
    fun `a card near a recent play moves up its lane, weighed with the engine's order`() =
        runTest {
            val lastNearest: suspend (List<Video>) -> LiveSplit<Video> = { pool ->
                val (last, rest) = pool.partition { it.id.endsWith("13") }
                LiveSplit(pool, emptyList(), last + rest)
            }
            val subs = videos("subs", 13)
            val search = videos("search", 13)
            val lanes = lanes(lastNearest, subs = subs, search = search)
            val order = lanes.bestSubs.map { it.id }
            assertThat(order).hasSize(13)
            assertThat(order.indexOf("subs13")).isEqualTo(8)
            assertThat(order.filterNot { it == "subs13" }).isEqualTo(subs.dropLast(1).map { it.id })
            assertThat(lanes.bestDiscovery.map { it.id }.indexOf("search13")).isLessThan(12)
            assertThat(lanes.bestRelated).isEqualTo(lanes(live = null, subs = subs, search = search).bestRelated)
        }

    /** Every video whose number divides by three is on a fading subject, the highest number nearest. */
    private val thirdsFading: suspend (List<Video>) -> LiveSplit<Video> = { pool ->
        val weak = pool.filter { it.id.filter(Char::isDigit).toInt() % 3 == 0 }.reversed()
        LiveSplit(pool, emptyList(), pool - weak.toSet() + weak, weak)
    }

    @Test
    fun `a fading subject stays out of the lanes while they can fill the page`() =
        runTest {
            val lanes = lanes(thirdsFading)
            val weakIds = lanes.weak.mapTo(HashSet()) { it.video.id }
            assertThat(weakIds).isNotEmpty()
            assertThat(lanes.bestSubs.none { it.id in weakIds }).isTrue()
            assertThat(lanes.bestDiscovery.none { it.id in weakIds }).isTrue()
            assertThat(lanes.weak.map { it.source }.toSet()).containsExactly(FeedSource.SUBS, FeedSource.DISCOVERY)
            val page = page(lanes)
            assertThat(page.videos).hasSize(HOME_TARGET_SIZE)
            assertThat(page.videos.none { it.id in weakIds }).isTrue()
        }

    @Test
    fun `fading subjects fill the room the lanes leave, nearest first, and keep their lane`() =
        runTest {
            val lanes = lanes(thirdsFading, subs = videos("subs", 12), search = videos("search", 12), related = videos("related", 4))
            val page = page(lanes)
            val weakIds = lanes.weak.map { it.video.id }
            assertThat(weakIds.take(2)).containsExactly("search12", "search9").inOrder()
            val strong = page.videos.filterNot { it.id in weakIds }
            assertThat(strong).hasSize(20)
            assertThat(page.videos.take(20)).isEqualTo(strong)
            assertThat(page.videos.drop(20).map { it.id }).isEqualTo(weakIds)
            val sources = page.sourceMix.items.associate { it.video.id to it.source }
            assertThat(sources.getValue("subs12")).isEqualTo(FeedSource.SUBS)
            assertThat(sources.getValue("search12")).isEqualTo(FeedSource.DISCOVERY)
            assertThat(
                page.sourceMix.sourceCounts.values
                    .sum(),
            ).isEqualTo(page.videos.size)
        }

    @Test
    fun `a fresh upload on a fading subject is not pinned to the top`() =
        runTest {
            val fresh = videos("fresh", 6, ageDays = 0)
            val lanes = lanes(thirdsFading, subs = fresh + videos("subs", 20), rss = fresh)
            val top = (lanes.pinnedFresh + lanes.overflowFresh).map { it.id }
            assertThat(top).isNotEmpty()
            assertThat(top).containsNoneOf("fresh3", "fresh6")
        }

    @Test
    fun `a full page of live cards takes none of the passed ones`() =
        runTest {
            val lanes = lanes(evenPassed)
            val passedIds = lanes.passed.mapTo(HashSet()) { it.video.id }
            assertThat(passedIds).isNotEmpty()
            assertThat(page(lanes).videos.none { it.id in passedIds }).isTrue()
        }
}
