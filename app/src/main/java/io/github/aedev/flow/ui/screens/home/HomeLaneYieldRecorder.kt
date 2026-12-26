package io.github.aedev.flow.ui.screens.home

import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.recommendation.LiveStrength
import io.github.aedev.flow.data.recommendation.LiveTier
import io.github.aedev.flow.data.recommendation.NeuroNeighbourStore
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Counts each Home card once when it is first seen and once when it is opened, per lane, so the
 * first page can lean toward the lanes the viewer opens ([HomeLaneYield]). Subscription and search
 * cards are counted per live-interest tier as well ([HomeLiveYield]). Nothing is counted while
 * Deep Flow has learning paused. One for the whole app, so a rebuilt screen does not count its cards again.
 */
@Singleton
class HomeLaneYieldRecorder
    @Inject
    constructor(
        private val store: NeuroNeighbourStore,
        private val playerPreferences: PlayerPreferences,
    ) {
        private val cards = HomeSeenCards()

        internal suspend fun mix(): HomeLaneMix = store.homeLanes().toYield().mix()

        internal suspend fun liveStrength(): LiveStrength = store.homeTiers().toLiveYield().strength()

        internal suspend fun noteShown(
            ids: Collection<String>,
            origins: Map<String, HomeCardOrigin>,
            tiersOf: suspend (List<String>) -> Map<String, LiveTier>,
        ) {
            val fresh = cards.firstSeen(ids) { origins[it]?.lane() }
            if (fresh.isEmpty() || playerPreferences.isDeepFlowCurrentlyActive()) return
            val counts = fresh.groupingBy { it.second }.eachCount()
            store.updateHomeLanes { it.toYield().plusShown(counts).toCounts() }
            val judged = fresh.filter { it.second != FeedSource.RELATED }.map { it.first }
            val tiers = if (judged.isEmpty()) emptyMap() else tiersOf(judged)
            if (tiers.isEmpty()) return
            cards.keepTiers(tiers)
            store.updateHomeTiers { it.toLiveYield().plusShown(tiers.values.groupingBy { tier -> tier }.eachCount()).toCounts() }
        }

        internal suspend fun noteOpened(
            id: String,
            origin: HomeCardOrigin?,
        ) {
            val lane = origin?.lane() ?: return
            if (!cards.firstOpen(id) || playerPreferences.isDeepFlowCurrentlyActive()) return
            store.updateHomeLanes { it.toYield().plusOpened(lane).toCounts() }
            val tier = cards.tierOf(id) ?: return
            store.updateHomeTiers { it.toLiveYield().plusOpened(tier).toCounts() }
        }
    }

internal fun HomeCardOrigin.lane(): FeedSource? =
    when (kind) {
        HomeCardOrigin.Kind.SUBSCRIPTION -> FeedSource.SUBS
        HomeCardOrigin.Kind.RELATED -> FeedSource.RELATED
        HomeCardOrigin.Kind.SEARCH -> FeedSource.DISCOVERY
        HomeCardOrigin.Kind.CHANNEL_MEMORY, HomeCardOrigin.Kind.NEIGHBOUR -> null
    }

private fun NeuroNeighbourStore.LaneCounts.toYield() =
    HomeLaneYield(
        shown = HomeLaneYield.LANES.associateWith { shown[it.name] ?: 0.0 },
        opened = HomeLaneYield.LANES.associateWith { opened[it.name] ?: 0.0 },
    )

private fun HomeLaneYield.toCounts() =
    NeuroNeighbourStore.LaneCounts(
        shown = shown.mapKeys { it.key.name },
        opened = opened.mapKeys { it.key.name },
    )

private fun NeuroNeighbourStore.LaneCounts.toLiveYield() =
    HomeLiveYield(
        shown = LiveTier.entries.associateWith { shown[it.name] ?: 0.0 },
        opened = LiveTier.entries.associateWith { opened[it.name] ?: 0.0 },
    )

private fun HomeLiveYield.toCounts() =
    NeuroNeighbourStore.LaneCounts(
        shown = shown.mapKeys { it.key.name },
        opened = opened.mapKeys { it.key.name },
    )
