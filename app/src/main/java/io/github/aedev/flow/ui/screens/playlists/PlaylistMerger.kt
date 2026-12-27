package io.github.aedev.flow.ui.screens.playlists

import android.util.Log
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.music.YouTubeMusicService
import io.github.aedev.flow.data.repository.YouTubePlaylistRepository
import io.github.aedev.flow.ui.components.shared.quickactions.QuickActionUndo
import io.github.aedev.flow.ui.screens.music.collection.toStoredVideo
import io.github.aedev.flow.ui.screens.music.collection.withEveryPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import javax.inject.Inject

private const val TAG = "PlaylistMerger"

/** What to make out of [playlistIds], in the order they were picked. */
data class PlaylistMergeRequest(
    val playlistIds: List<String>,
    val name: String,
    val description: String,
    val isMusic: Boolean,
    val deleteOriginals: Boolean,
)

/** Every video of [playlists] in order; one that is in several of them keeps its first place. */
internal fun mergedVideos(playlists: List<List<Video>>): List<Video> = playlists.flatten().distinctBy { it.id }

/** Copies several playlists into a new one of the viewer's own, and says how it went. */
class PlaylistMerger
    @Inject
    constructor(
        private val library: PlaylistRepository,
        private val remote: YouTubePlaylistRepository,
    ) {
        suspend fun merge(request: PlaylistMergeRequest): PlaylistUiMessage =
            try {
                val sources =
                    request.playlistIds.map { id ->
                        videosOf(id, request.isMusic) ?: return PlaylistUiMessage(
                            stringRes = R.string.playlists_merge_source_failed,
                            args = listOf(library.getPlaylistInfo(id)?.name.orEmpty()),
                        )
                    }
                val videos = mergedVideos(sources)
                if (videos.isEmpty()) {
                    PlaylistUiMessage(stringRes = R.string.playlists_merge_empty)
                } else {
                    library.importPlaylist(request.name, request.description, videos, request.isMusic)
                    val deleted = if (request.deleteOriginals) deleteOriginals(request.playlistIds) else emptyList()
                    PlaylistUiMessage(
                        pluralRes = mergedMessage(request.isMusic, originalsDeleted = deleted.isNotEmpty()),
                        count = videos.size,
                        args = listOf(videos.size, request.name),
                        undo = deleted.takeIf { it.isNotEmpty() }?.let(QuickActionUndo::PlaylistDeletion),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Merging ${request.playlistIds.size} playlists failed", e)
                PlaylistUiMessage(stringRes = R.string.toast_failed_to_merge_playlist)
            }

        private fun mergedMessage(
            isMusic: Boolean,
            originalsDeleted: Boolean,
        ): Int =
            when {
                isMusic && originalsDeleted -> R.plurals.playlists_merged_originals_deleted
                isMusic -> R.plurals.merge_playlist_success
                originalsDeleted -> R.plurals.playlists_merged_videos_originals_deleted
                else -> R.plurals.merge_playlist_videos_success
            }

        private suspend fun deleteOriginals(ids: List<String>) =
            try {
                library.takePlaylists(ids)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "The merged playlists could not be deleted", e)
                emptyList()
            }

        /** The stored videos, or YouTube's for the account's playlists and a saved one stored without any; null when those can't be loaded. */
        private suspend fun videosOf(
            id: String,
            isMusic: Boolean,
        ): List<Video>? {
            val stored = library.getPlaylistVideosFlow(id).first()
            if (stored.isNotEmpty()) return stored
            if (library.getPlaylistInfo(id) != null && !library.isExternalPlaylistSaved(id)) return stored
            if (!isMusic) return remote.complete(id)?.videos
            val details = YouTubeMusicService.fetchPlaylistDetails(id)?.withEveryPage() ?: return null
            return details.tracks.takeIf { details.continuation == null && it.isNotEmpty() }?.map { it.toStoredVideo() }
        }
    }
