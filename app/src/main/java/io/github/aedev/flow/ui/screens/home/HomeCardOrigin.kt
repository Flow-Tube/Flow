package io.github.aedev.flow.ui.screens.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.CachedHomeVideo
import io.github.aedev.flow.data.local.HomeFeedCacheRepository
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.recommendation.NeighbourChannel

/**
 * Why a card is on Home, named on its Details page. [detail] is the seed video's title, the search,
 * or the viewer's channels a neighbour channel sits next to. [entry] is when the card joined Home.
 */
data class HomeCardOrigin(
    val kind: Kind,
    val detail: String? = null,
    val entry: Entry? = null,
) {
    enum class Kind { SUBSCRIPTION, RELATED, SEARCH, CHANNEL_MEMORY, NEIGHBOUR }

    enum class Entry { FIRST_PAGE, LATER, KEPT }

    companion object {
        val subscription = HomeCardOrigin(Kind.SUBSCRIPTION)
        val channelMemory = HomeCardOrigin(Kind.CHANNEL_MEMORY)

        fun related(seedTitle: String?) = HomeCardOrigin(Kind.RELATED, seedTitle)

        fun search(query: String?) = HomeCardOrigin(Kind.SEARCH, query)

        fun neighbour(pointers: String?) = HomeCardOrigin(Kind.NEIGHBOUR, pointers)
    }
}

@Composable
internal fun HomeCardOrigin.label(): String =
    when (kind) {
        HomeCardOrigin.Kind.SUBSCRIPTION -> {
            stringResource(R.string.home_origin_subscription)
        }

        HomeCardOrigin.Kind.RELATED -> {
            detail?.let { stringResource(R.string.home_origin_related, it) }
                ?: stringResource(R.string.home_origin_related_watched)
        }

        HomeCardOrigin.Kind.SEARCH -> {
            detail?.let { stringResource(R.string.home_origin_search, it) }
                ?: stringResource(R.string.home_origin_search_unnamed)
        }

        HomeCardOrigin.Kind.CHANNEL_MEMORY -> {
            stringResource(R.string.home_origin_channel_memory)
        }

        HomeCardOrigin.Kind.NEIGHBOUR -> {
            detail?.let { stringResource(R.string.home_origin_neighbour, it) }
                ?: stringResource(R.string.home_origin_neighbour_unnamed)
        }
    }

/**
 * What the card's Details page says and copies (#2736): why it is on Home, when it joined, and
 * that searches came from watched titles when that switch is on.
 */
@Composable
internal fun HomeCardOrigin.explanation(readsTitles: Boolean): String =
    explanationLines(
        reason = label(),
        joined =
            when (entry) {
                HomeCardOrigin.Entry.FIRST_PAGE -> stringResource(R.string.home_origin_entry_first_page)
                HomeCardOrigin.Entry.LATER -> stringResource(R.string.home_origin_entry_later)
                HomeCardOrigin.Entry.KEPT -> stringResource(R.string.home_origin_entry_kept)
                null -> null
            },
        titleReading = stringResource(R.string.home_origin_titles_on).takeIf { readsTitles && kind == HomeCardOrigin.Kind.SEARCH },
    )

internal fun explanationLines(
    reason: String,
    joined: String?,
    titleReading: String?,
): String = listOfNotNull(reason, joined, titleReading).joinToString("\n")

internal fun Map<String, HomeCardOrigin>.entered(entry: HomeCardOrigin.Entry): Map<String, HomeCardOrigin> =
    mapValues { it.value.copy(entry = entry) }

/** Saves [videos] as the last feed with the lane of each card and what found it. */
internal suspend fun HomeFeedCacheRepository.saveLastFeed(
    videos: List<Video>,
    origins: Map<String, HomeCardOrigin>,
) = saveLastFeed(videos, origins.savedSources(), origins.foundBy())

/** What the saved feed keeps as each card's source: its lane, or its kind where no lane counts it. */
internal fun Map<String, HomeCardOrigin>.savedSources(): (String) -> String? = { id -> this[id]?.let { it.lane()?.name ?: it.kind.name } }

/** The lane name of each card that has one, as the saved feed keeps it. */
internal fun Map<String, HomeCardOrigin>.laneNames(): (String) -> String? = { id -> this[id]?.lane()?.name }

/** The origins the saved feed can give back: the lane of each card, without the seed or search that found it. */
internal fun originsOfLanes(lanes: Map<String, String>): Map<String, HomeCardOrigin> =
    lanes
        .mapNotNull { (id, lane) ->
            when (lane) {
                FeedSource.SUBS.name -> HomeCardOrigin.subscription
                FeedSource.RELATED.name -> HomeCardOrigin.related(null)
                FeedSource.DISCOVERY.name -> HomeCardOrigin.search(null)
                else -> null
            }?.let { id to it }
        }.toMap()

/** The seed title or search of each card with a lane, as the saved feed keeps it next to the lane. */
internal fun Map<String, HomeCardOrigin>.foundBy(): (String) -> String? =
    { id -> this[id]?.takeIf { it.lane() != null }?.detail?.take(SAVED_DETAIL_MAX) }

private const val SAVED_DETAIL_MAX = 120

/** The origins of the cards Home kept from the last visit: their lane and what found them. */
internal fun originsOfSaved(cards: List<CachedHomeVideo>): Map<String, HomeCardOrigin> {
    val foundBy = cards.associate { it.video.id to it.relatedSeedId }
    val sources = cards.associate { it.video.id to it.source }
    return (originsOfLanes(sources) + originsOfKinds(sources))
        .mapValues { (id, origin) -> origin.copy(detail = foundBy[id], entry = HomeCardOrigin.Entry.KEPT) }
}

/** The origins of saved cards no lane counts, which the saved feed keeps by their kind. */
private fun originsOfKinds(sources: Map<String, String>): Map<String, HomeCardOrigin> =
    sources
        .mapNotNull { (id, source) ->
            when (source) {
                HomeCardOrigin.Kind.CHANNEL_MEMORY.name -> HomeCardOrigin.channelMemory
                HomeCardOrigin.Kind.NEIGHBOUR.name -> HomeCardOrigin.neighbour(null)
                else -> null
            }?.let { id to it }
        }.toMap()

/** The lane of a load-more card, by the list that put it on its page. */
internal fun loadMoreLane(
    id: String,
    relatedPicks: Set<String>,
    searchLane: Set<String>,
    backlog: Set<String>,
    channelMemory: Set<String>,
): FeedSource? =
    when (id) {
        in relatedPicks -> FeedSource.RELATED
        in searchLane -> FeedSource.DISCOVERY
        in backlog -> FeedSource.SUBS
        in channelMemory -> FeedSource.CHANNEL_MEMORY
        else -> null
    }

/** The search each video came from; a video several searches returned keeps the first. */
internal fun queriesById(searches: List<Pair<String, List<Video>>>): Map<String, String> =
    buildMap { searches.forEach { (query, videos) -> videos.forEach { putIfAbsent(it.id, query) } } }

/**
 * The origin of each of [videos]: the lane [sourceOf] names, or, for a card no lane claims, the
 * seed or search that found it, or a followed channel.
 */
internal fun pageOrigins(
    videos: List<Video>,
    sourceOf: (String) -> FeedSource?,
    seedTitles: Map<String, String>,
    queries: Map<String, String>,
    followed: Set<String>,
    neighbourPointers: Map<String, String> = emptyMap(),
): Map<String, HomeCardOrigin> =
    videos
        .mapNotNull { video ->
            val origin =
                when (sourceOf(video.id)) {
                    FeedSource.RELATED -> {
                        HomeCardOrigin.related(seedTitles[video.id])
                    }

                    FeedSource.DISCOVERY -> {
                        HomeCardOrigin.search(queries[video.id])
                    }

                    FeedSource.CHANNEL_MEMORY -> {
                        HomeCardOrigin.channelMemory
                    }

                    FeedSource.SUBS -> {
                        HomeCardOrigin.subscription
                    }

                    FeedSource.NEIGHBOURS -> {
                        HomeCardOrigin.neighbour(neighbourPointers[video.channelId])
                    }

                    null -> {
                        when {
                            video.id in seedTitles -> HomeCardOrigin.related(seedTitles[video.id])
                            video.id in queries -> HomeCardOrigin.search(queries.getValue(video.id))
                            video.channelId in followed -> HomeCardOrigin.subscription
                            else -> null
                        }
                    }
                }
            origin?.let { video.id to it }
        }.toMap()

/** What each neighbour's card says it is like: one or two of the viewer's channels pointing to it. */
internal fun neighbourPointerTexts(
    neighbours: List<NeighbourChannel>,
    pair: (String, String) -> String,
): Map<String, String> =
    neighbours
        .mapNotNull { neighbour ->
            val names = neighbour.pointerNames
            when {
                names.isEmpty() -> null
                names.size == 1 -> neighbour.channelId to names[0]
                else -> neighbour.channelId to pair(names[0], names[1])
            }
        }.toMap()
