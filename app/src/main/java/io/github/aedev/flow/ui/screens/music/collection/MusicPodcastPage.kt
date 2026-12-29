package io.github.aedev.flow.ui.screens.music.collection

import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.music.model.PlaylistDetails

/** A playlist whose songs are mostly podcast episodes is a show; a playlist with a stray episode is not. */
internal fun PlaylistDetails.isPodcast(): Boolean = tracks.count { it.isPodcastEpisode } * 2 > tracks.size

/** The rows of a show, as its episodes: a saved copy and a search list know only their names. */
internal fun List<MusicTrack>.asEpisodesOf(showId: String): List<MusicTrack> = map { it.copy(isPodcastEpisode = true, podcastId = showId) }
