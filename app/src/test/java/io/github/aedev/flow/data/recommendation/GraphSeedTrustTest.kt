/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** A real watch outranks a save the viewer never opened, and saves still seed when nothing else can. */
class GraphSeedTrustTest {
    private val now = 1_800_000_000_000L
    private val day = 24L * 60L * 60L * 1000L

    private fun seed(
        id: String,
        source: GraphSeedSource,
        ageDays: Int = 0,
        percentWatched: Double = 0.0,
        durationSec: Int = 900,
        title: String = "subject $id",
    ) = GraphSeedInput(
        id = id,
        title = title,
        channelId = "channel-$id",
        source = source,
        engagementWeight = if (source == GraphSeedSource.WATCH_HISTORY) percentWatched / 100.0 else 1.0,
        timestamp = now - ageDays * day,
        durationSec = if (source == GraphSeedSource.WATCH_HISTORY) durationSec else 0,
        percentWatched = percentWatched,
    )

    @Test
    fun `a real watch outranks a save of the same age`() {
        val watched = seed("watched", GraphSeedSource.WATCH_HISTORY, percentWatched = 80.0)
        val saved = seed("saved", GraphSeedSource.PLAYLIST)
        assertThat(GraphSeedSelector.scoreSeed(watched, now)).isGreaterThan(GraphSeedSelector.scoreSeed(saved, now))
        assertThat(GraphSeedSelector.select(listOf(saved, watched), maxSeeds = 1, now = now)).containsExactly("watched")
    }

    @Test
    fun `a watch from last month still outranks a save from today`() {
        val watched = seed("watched", GraphSeedSource.WATCH_HISTORY, ageDays = 20, percentWatched = 90.0)
        val saved = seed("saved", GraphSeedSource.PLAYLIST)
        assertThat(GraphSeedSelector.scoreSeed(watched, now)).isGreaterThan(GraphSeedSelector.scoreSeed(saved, now))
    }

    @Test
    fun `a like still outranks a watch and a save`() {
        val liked = seed("liked", GraphSeedSource.LIKED)
        val watched = seed("watched", GraphSeedSource.WATCH_HISTORY, percentWatched = 100.0, durationSec = 3600)
        val saved = seed("saved", GraphSeedSource.PLAYLIST)
        assertThat(GraphSeedSelector.scoreSeed(liked, now)).isGreaterThan(GraphSeedSelector.scoreSeed(watched, now))
        assertThat(GraphSeedSelector.scoreSeed(saved, now)).isGreaterThan(0.0)
    }

    @Test
    fun `saves seed the lane when the viewer has no real watch`() {
        val sampled = seed("sampled", GraphSeedSource.WATCH_HISTORY, percentWatched = 10.0)
        val saves =
            listOf("pottery", "sailing", "chess").mapIndexed { index, subject ->
                seed("saved${index + 1}", GraphSeedSource.PLAYLIST, ageDays = (index + 1) * 40, title = "$subject basics")
            }
        assertThat(GraphSeedSelector.select(saves + sampled, maxSeeds = 3, now = now)).containsExactly("saved1", "saved2", "saved3")
    }

    @Test
    fun `a save still outranks a pick the engine made itself`() {
        val saved = seed("saved", GraphSeedSource.PLAYLIST, ageDays = 200)
        val fed = seed("fed", GraphSeedSource.FEED).copy(engagementWeight = 0.6)
        assertThat(GraphSeedSelector.scoreSeed(saved, now)).isGreaterThan(GraphSeedSelector.scoreSeed(fed, now))
    }
}
