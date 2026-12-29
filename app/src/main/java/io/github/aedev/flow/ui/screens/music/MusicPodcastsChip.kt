package io.github.aedev.flow.ui.screens.music

import io.github.aedev.flow.innertube.models.BrowseEndpoint
import io.github.aedev.flow.innertube.pages.HomePage

/**
 * YouTube Music leaves its Podcasts chip out of a signed-out home, yet serves the page behind it. A chip
 * YouTube did send is kept in its place.
 */
internal fun List<HomePage.Chip>.withPodcastsChip(title: String): List<HomePage.Chip> {
    val sent = any { it.isPodcasts || it.title.equals(title, ignoreCase = true) }
    return if (sent) this else listOf(podcastsChip(title)) + this
}

internal val HomePage.Chip.isPodcasts: Boolean
    get() = endpoint?.params == PODCASTS_CHIP_PARAMS

private fun podcastsChip(title: String) =
    HomePage.Chip(title = title, endpoint = BrowseEndpoint(MUSIC_HOME_BROWSE_ID, PODCASTS_CHIP_PARAMS), deselectEndPoint = null)

private const val MUSIC_HOME_BROWSE_ID = "FEmusic_home"
internal const val PODCASTS_CHIP_PARAMS =
    "ggNCSgQICRABSgQICBABSgQIBBABSgQIBxABSgQIDhABSgQIDRABSgQIAxABSgQIBhABSgQIChABSgQIBRABSgQIDBAD"
