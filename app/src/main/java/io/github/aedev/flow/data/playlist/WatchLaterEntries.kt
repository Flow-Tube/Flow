package io.github.aedev.flow.data.playlist

import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.local.entity.PlaylistVideoCrossRef

/**
 * Watch Later rows for [videoIds] saved together at [savedAt], in that order. The list sorts by the
 * negated save time, so each row after the first counts as saved a moment earlier.
 */
internal fun watchLaterEntries(
    videoIds: List<String>,
    savedAt: Long,
): List<PlaylistVideoCrossRef> =
    videoIds.mapIndexed { index, id ->
        PlaylistVideoCrossRef(
            playlistId = PlaylistRepository.WATCH_LATER_ID,
            videoId = id,
            position = index - savedAt,
        )
    }
