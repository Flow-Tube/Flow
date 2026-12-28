package io.github.aedev.flow.ui.screens.music

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.music.model.MusicPlaylist
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.recommendation.music.MusicArtistInsights
import io.github.aedev.flow.ui.components.music.header.MusicSectionAction
import io.github.aedev.flow.ui.components.music.item.MusicTrackItem
import io.github.aedev.flow.ui.components.music.item.MusicVideoCard
import io.github.aedev.flow.ui.components.music.section.MusicShelf
import io.github.aedev.flow.ui.components.music.section.MusicTrackShelf
import io.github.aedev.flow.ui.components.shared.FlowSegmentedGap
import io.github.aedev.flow.ui.components.shared.flowLaneItemWidth
import io.github.aedev.flow.ui.components.shared.flowSegmentShape
import io.github.aedev.flow.ui.theme.Dimensions
import io.github.aedev.flow.utils.formatViewCount

private val PopularRowMaxWidth = 400.dp
private val PopularRowPeek = 40.dp
private val PopularRowHeight = 72.dp
private const val POPULAR_ROWS = 4

internal fun LazyListScope.segmentedTracks(
    id: String,
    tracks: List<MusicTrack>,
    queue: List<MusicTrack>,
    downloadedTrackIds: Set<String>,
    onTrackClick: (MusicTrack, List<MusicTrack>) -> Unit,
    onTrackMenu: (MusicTrack) -> Unit,
) {
    itemsIndexed(tracks, key = { index, track -> "$id:$index:${track.videoId}" }) { index, track ->
        MusicTrackItem(
            track = track,
            index = index + 1,
            shape = flowSegmentShape(index = index, count = tracks.size),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            isDownloaded = downloadedTrackIds.contains(track.videoId),
            onClick = { onTrackClick(track, queue) },
            onLongClick = { onTrackMenu(track) },
            onMenuClick = { onTrackMenu(track) },
            modifier =
                Modifier
                    .padding(horizontal = Dimensions.ContentPaddingHorizontal)
                    .padding(bottom = FlowSegmentedGap),
        )
    }
}

/** Popular songs in columns of four that swipe sideways, so twenty take no more of the page than four. */
@Composable
internal fun ArtistPopularSongs(
    tracks: List<MusicTrack>,
    downloadedTrackIds: Set<String>,
    onTrackClick: (MusicTrack) -> Unit,
    onTrackMenu: (MusicTrack) -> Unit,
) {
    val rowWidth = flowLaneItemWidth(maxWidth = PopularRowMaxWidth, peek = PopularRowPeek)
    val numbered = remember(tracks) { tracks.withIndex().toList() }
    MusicTrackShelf(
        title = null,
        items = numbered,
        key = { (_, track) -> "popular:${track.videoId}" },
        rows = minOf(POPULAR_ROWS, tracks.size),
        rowHeight = PopularRowHeight,
        modifier = Modifier.padding(bottom = Dimensions.ContentPaddingVertical),
    ) { (index, track), shape ->
        MusicTrackItem(
            track = track,
            index = index + 1,
            showPlayCount = true,
            shape = shape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            isDownloaded = track.videoId in downloadedTrackIds,
            onClick = { onTrackClick(track) },
            onLongClick = { onTrackMenu(track) },
            onMenuClick = { onTrackMenu(track) },
            modifier = Modifier.width(rowWidth).fillMaxHeight(),
        )
    }
}

/** A row of 16:9 video cards with Play all; a card plays just that video. Nothing when [videos] is empty. */
internal fun LazyListScope.artistVideoShelf(
    key: String,
    @StringRes titleRes: Int,
    videos: List<MusicTrack>,
    onTrackClick: (MusicTrack, List<MusicTrack>) -> Unit,
) {
    if (videos.isEmpty()) return
    item(key = key) {
        MusicShelf(
            title = stringResource(titleRes),
            items = videos,
            key = { "$key:${it.videoId}" },
            action = MusicSectionAction.PlayAll { onTrackClick(videos.first(), videos) },
        ) { video ->
            MusicVideoCard(
                title = video.title,
                subtitle = video.videoSubtitle(),
                thumbnailUrl = video.thumbnailUrl,
                mediaId = video.videoId,
                onClick = { onTrackClick(video, listOf(video)) },
            )
        }
    }
}

internal fun seeAllAction(
    browseId: String?,
    params: String?,
    onSeeAllClick: (String, String?) -> Unit,
): MusicSectionAction? = browseId?.let { MusicSectionAction.SeeAll { onSeeAllClick(it, params) } }

@Composable
internal fun MusicArtistInsights.summaryLine(): String {
    val plays = stringResource(R.string.artist_insights_played_times, this.plays)
    return if (liked) {
        "$plays ${stringResource(R.string.metadata_separator)} ${stringResource(R.string.artist_insights_liked)}"
    } else {
        plays
    }
}

@Composable
internal fun MusicPlaylist.collectionSubtitle(showAuthor: Boolean): String =
    when {
        showAuthor -> stringResource(R.string.subtitle_playlist_template, author)
        trackCount > 0 -> stringResource(R.string.tracks_count_template, trackCount)
        else -> stringResource(R.string.album_label)
    }

@Composable
internal fun MusicPlaylist.playlistSubtitle(): String =
    if (trackCount > 0) stringResource(R.string.tracks_count_template, trackCount) else stringResource(R.string.playlist)

@Composable
internal fun MusicTrack.videoSubtitle(): String {
    val viewsText = if (views > 0) formatViewCount(views) else null
    return if (viewsText != null) stringResource(R.string.artist_views_template, artist, viewsText) else artist
}
