package io.github.aedev.flow.ui.components.music.section

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.ui.components.music.item.MusicItemDensity
import io.github.aedev.flow.ui.components.music.item.MusicTrackItem
import io.github.aedev.flow.ui.components.shared.flowLaneItemWidth

private val EpisodeMaxWidth = 360.dp
private val EpisodePeek = 48.dp
private const val EPISODE_ROWS = 4

/** The viewer's own part of the Podcasts chip: unfinished episodes, then the shows they saved. */
internal fun LazyListScope.podcastShelves(
    library: MusicHomeLibrary,
    onSongClick: (MusicTrack, List<MusicTrack>, String?) -> Unit,
    onTrackMenu: (MusicTrack) -> Unit,
) {
    if (library.continueEpisodes.isNotEmpty()) {
        item(key = "podcasts_continue", contentType = MusicShelfContentType.QuickPicks) {
            val title = stringResource(R.string.podcast_continue_listening)
            val queue = library.continueEpisodes.map { it.track }
            val rowWidth = flowLaneItemWidth(maxWidth = EpisodeMaxWidth, peek = EpisodePeek)
            MusicTrackShelf(
                title = title,
                items = library.continueEpisodes,
                key = { "podcasts_continue:${it.track.videoId}" },
                rows = library.continueEpisodes.size.coerceAtMost(EPISODE_ROWS),
            ) { episode, shape ->
                val left = pluralStringResource(R.plurals.widget_minutes_left, episode.minutesLeft, episode.minutesLeft)
                MusicTrackItem(
                    track = episode.track,
                    density = MusicItemDensity.Compact,
                    supportingText =
                        if (episode.track.artist.isBlank()) {
                            left
                        } else {
                            stringResource(R.string.year_artist_template, episode.track.artist, left)
                        },
                    showMenu = false,
                    shape = shape,
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    onClick = { onSongClick(episode.track, queue, title) },
                    onLongClick = { onTrackMenu(episode.track) },
                    modifier = Modifier.width(rowWidth),
                )
            }
        }
    }
    if (library.podcasts.isNotEmpty()) {
        item(key = "podcasts_yours", contentType = MusicShelfContentType.Collections) {
            MusicCollectionShelf(
                title = stringResource(R.string.podcast_your_podcasts),
                collections = library.podcasts,
                keyNamespace = "podcasts_yours",
                onCollectionClick = { library.onPlaylistClick(it.id) },
                onCollectionMenu = { library.onPlaylistClick(it.id) },
                collectionSubtitle = { null },
            )
        }
    }
}
