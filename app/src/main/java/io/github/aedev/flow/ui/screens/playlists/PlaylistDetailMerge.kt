package io.github.aedev.flow.ui.screens.playlists

import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.model.Video

internal suspend fun mergeVideosIntoPlaylist(
    repository: PlaylistRepository,
    videos: List<Video>,
    targetPlaylistId: String,
): PlaylistUiMessage =
    try {
        val added = repository.addVideosToPlaylist(targetPlaylistId, videos)
        val name = repository.getPlaylistInfo(targetPlaylistId)?.name.orEmpty()
        if (added == 0) {
            PlaylistUiMessage(stringRes = R.string.merge_playlist_nothing_new, args = listOf(name))
        } else {
            PlaylistUiMessage(pluralRes = R.plurals.merge_playlist_videos_success, count = added, args = listOf(added, name))
        }
    } catch (_: Exception) {
        PlaylistUiMessage(stringRes = R.string.toast_failed_to_merge_playlist)
    }

internal suspend fun createVideoPlaylistAndMerge(
    repository: PlaylistRepository,
    videos: List<Video>,
    name: String,
    description: String,
): PlaylistUiMessage =
    try {
        val playlistId = System.currentTimeMillis().toString()
        repository.createPlaylist(playlistId, name, description, isPrivate = true)
        mergeVideosIntoPlaylist(repository, videos, playlistId)
    } catch (_: Exception) {
        PlaylistUiMessage(stringRes = R.string.toast_failed_to_merge_playlist)
    }
