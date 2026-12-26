/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.screens.home

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.recommendation.FeedExclusions
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** The first page leans toward the lanes the viewer opens, and never drops a lane. */
class HomeLaneMixTest {
    private val defaults = homeFeedQuotas(remaining = 38, subCount = 20, totalInteractions = 200)

    private fun yieldOf(
        subs: Pair<Int, Int>,
        related: Pair<Int, Int>,
        discovery: Pair<Int, Int>,
    ) = HomeLaneYield(
        shown =
            mapOf(
                FeedSource.SUBS to subs.first.toDouble(),
                FeedSource.RELATED to related.first.toDouble(),
                FeedSource.DISCOVERY to discovery.first.toDouble(),
            ),
        opened =
            mapOf(
                FeedSource.SUBS to subs.second.toDouble(),
                FeedSource.RELATED to related.second.toDouble(),
                FeedSource.DISCOVERY to discovery.second.toDouble(),
            ),
    )

    private fun Map<FeedSource, Int>.tradable() = HomeLaneYield.LANES.sumOf { this[it] ?: 0 }

    @Test
    fun `no counts leave the page as it is`() {
        assertThat(HomeLaneYield().mix()).isEqualTo(HomeLaneMix.NEUTRAL)
        assertThat(HomeLaneMix.NEUTRAL.quotas(defaults)).isEqualTo(defaults)
        assertThat(HomeLaneMix.NEUTRAL.limit(FeedSource.RELATED, 12)).isEqualTo(12)
    }

    @Test
    fun `too few cards or opens leave the page as it is`() {
        assertThat(yieldOf(40 to 8, 60 to 30, 40 to 0).mix()).isEqualTo(HomeLaneMix.NEUTRAL)
        assertThat(yieldOf(300 to 2, 300 to 6, 300 to 1).mix()).isEqualTo(HomeLaneMix.NEUTRAL)
    }

    @Test
    fun `lanes opened alike keep their slots`() {
        val quotas = yieldOf(300 to 30, 300 to 30, 300 to 30).mix().quotas(defaults)
        assertThat(quotas).isEqualTo(defaults)
    }

    @Test
    fun `the lane opened most gains slots and the one opened least gives them`() {
        val mix = yieldOf(300 to 30, 500 to 90, 300 to 12).mix()
        val quotas = mix.quotas(defaults)
        assertThat(quotas.getValue(FeedSource.RELATED)).isGreaterThan(defaults.getValue(FeedSource.RELATED))
        assertThat(quotas.getValue(FeedSource.DISCOVERY)).isLessThan(defaults.getValue(FeedSource.DISCOVERY))
        assertThat(quotas.tradable()).isEqualTo(defaults.tradable())
        assertThat(quotas[FeedSource.CHANNEL_MEMORY]).isEqualTo(defaults[FeedSource.CHANNEL_MEMORY])
        assertThat(quotas[FeedSource.NEIGHBOURS]).isEqualTo(defaults[FeedSource.NEIGHBOURS])
        assertThat(mix.limit(FeedSource.RELATED, 12)).isEqualTo(24)
        assertThat(mix.limit(FeedSource.DISCOVERY, 15)).isEqualTo(15)
        assertThat(
            mix.fillOrder(DEFAULT_SCARCITY_ORDER),
        ).containsExactly(FeedSource.RELATED, FeedSource.SUBS, FeedSource.DISCOVERY).inOrder()
        assertThat(HomeLaneMix.NEUTRAL.fillOrder(DEFAULT_SCARCITY_ORDER)).isEqualTo(DEFAULT_SCARCITY_ORDER)
    }

    @Test
    fun `a lane never opened keeps at least half its slots`() {
        val quotas = yieldOf(600 to 0, 600 to 200, 600 to 0).mix().quotas(defaults)
        HomeLaneYield.LANES.forEach { lane ->
            assertThat(quotas.getValue(lane) * 2).isAtLeast(defaults.getValue(lane))
        }
        assertThat(quotas.getValue(FeedSource.RELATED)).isGreaterThan(defaults.getValue(FeedSource.RELATED))
        assertThat(quotas.tradable()).isEqualTo(defaults.tradable())
    }

    @Test
    fun `a viewer without subscriptions trades between the two lanes they have`() {
        val noSubs = homeFeedQuotas(remaining = 40, subCount = 0, totalInteractions = 200)
        val quotas = yieldOf(0 to 0, 400 to 80, 400 to 20).mix().quotas(noSubs)
        assertThat(quotas.getValue(FeedSource.SUBS)).isEqualTo(0)
        assertThat(quotas.getValue(FeedSource.RELATED)).isGreaterThan(noSubs.getValue(FeedSource.RELATED))
        assertThat(quotas.tradable()).isEqualTo(noSubs.tradable())
    }

    @Test
    fun `the first round fetches more of what the viewer opens, never more in all`() {
        val mix = yieldOf(300 to 30, 500 to 90, 300 to 12).mix()
        assertThat(mix.fetches(searches = 3, seeds = 4)).isEqualTo(2 to 5)
        assertThat(mix.fetches(searches = 2, seeds = 2)).isEqualTo(1 to 3)
        assertThat(HomeLaneMix.NEUTRAL.fetches(searches = 3, seeds = 4)).isEqualTo(3 to 4)
        val searcher = yieldOf(300 to 30, 300 to 12, 500 to 90).mix()
        assertThat(searcher.fetches(searches = 3, seeds = 4)).isEqualTo(5 to 2)
    }

    @Test
    fun `one lucky open in a thin lane does not swing the page`() {
        val quotas = yieldOf(4 to 2, 400 to 40, 400 to 40).mix().quotas(defaults)
        assertThat(quotas).isEqualTo(defaults)
    }

    @Test
    fun `old counts fade as new cards are shown`() {
        var counts = yieldOf(300 to 30, 300 to 90, 300 to 30)
        assertThat(counts.mix().quotas(defaults).getValue(FeedSource.RELATED)).isGreaterThan(defaults.getValue(FeedSource.RELATED))
        repeat(60) { round ->
            counts = counts.plusShown(mapOf(FeedSource.RELATED to 50, FeedSource.SUBS to 50, FeedSource.DISCOVERY to 50))
            repeat(5) { counts = counts.plusOpened(HomeLaneYield.LANES[(round + it) % 3]) }
        }
        assertThat(counts.shown.getValue(FeedSource.RELATED)).isAtMost(HomeLaneYield.MEMORY_CARDS)
        assertThat(counts.mix().quotas(defaults)).isEqualTo(defaults)
    }

    @Test
    fun `cards of the other lanes are not counted`() {
        val counts =
            HomeLaneYield()
                .plusShown(
                    mapOf(FeedSource.CHANNEL_MEMORY to 9, FeedSource.NEIGHBOURS to 4),
                ).plusOpened(FeedSource.NEIGHBOURS)
        assertThat(counts).isEqualTo(HomeLaneYield())
        assertThat(HomeCardOrigin.channelMemory.lane()).isNull()
        assertThat(HomeCardOrigin.search("pottery").lane()).isEqualTo(FeedSource.DISCOVERY)
        assertThat(HomeCardOrigin.related(null).lane()).isEqualTo(FeedSource.RELATED)
        assertThat(HomeCardOrigin.subscription.lane()).isEqualTo(FeedSource.SUBS)
    }

    private fun videos(
        prefix: String,
        count: Int,
    ) = (1..count).map { index ->
        Video(
            id = "$prefix$index",
            title = "$prefix $index",
            channelName = "$prefix-channel-$index",
            channelId = "$prefix-channel-$index",
            thumbnailUrl = "",
            duration = 600,
            viewCount = 100,
            uploadDate = "10 days ago",
            timestamp = 1_000_000_000L - 10L * 24L * 60L * 60L * 1000L,
        )
    }

    private suspend fun page(mix: HomeLaneMix): HomeFeedMix {
        val lanes =
            buildHomeFeedLanes(
                rawSubs = videos("subs", 40),
                rawDiscovery = videos("search", 40),
                rawMemory = emptyList(),
                rawRelated =
                    videos("related", 40).mapIndexed {
                        index,
                        video,
                        ->
                        GraphCandidate(video, "seed", 1.0, index, "cluster", 40, 1)
                    },
                rssFeed = emptyList(),
                watched = emptySet(),
                exclusions = FeedExclusions.NONE,
                isRecentlyShown = { false },
                taste = FeedTasteProfile(DURATION_COMFORT_DEFAULT_SEC, emptySet()),
                now = 1_000_000_000L,
                freshSlotTarget = 3,
                subAvatarMap = emptyMap(),
                rank = { it },
                laneMix = mix,
            )
        return assembleHomeFeed(lanes, emptySet(), subCount = 20, totalInteractions = 200, laneMix = mix)
    }

    @Test
    fun `the assembled page follows the mix and keeps every lane`() =
        runTest {
            val plain = page(HomeLaneMix.NEUTRAL)
            val leaning = page(yieldOf(300 to 30, 500 to 90, 300 to 12).mix())
            assertThat(leaning.videos).hasSize(plain.videos.size)
            assertThat(leaning.selectedSourceCounts.getValue(FeedSource.RELATED))
                .isGreaterThan(plain.selectedSourceCounts.getValue(FeedSource.RELATED))
            assertThat(leaning.selectedSourceCounts.getValue(FeedSource.DISCOVERY)).isAtLeast(4)
            assertThat(leaning.selectedSourceCounts.getValue(FeedSource.SUBS)).isAtLeast(7)
        }
}
