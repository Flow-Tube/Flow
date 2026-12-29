package io.github.aedev.flow.auth.library

import android.util.Log
import io.github.aedev.flow.data.account.AccountLibraryPlaylist
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.music.YouTubeMusicService
import io.github.aedev.flow.data.music.model.PlaylistDetails
import io.github.aedev.flow.data.music.podcast.MusicPodcastLibrary
import io.github.aedev.flow.data.repository.YouTubePlaylistRepository
import io.github.aedev.flow.innertube.pages.YouTubeAlertException
import io.github.aedev.flow.ui.screens.music.collection.toStoredVideo
import io.github.aedev.flow.ui.screens.music.collection.withEveryPage
import io.github.aedev.flow.ui.screens.music.saveMusicCollection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import javax.inject.Inject

/**
 * Saves the account's playlists, albums, podcasts, Watch later and Saved Shorts in Flow's own library, so they stay after
 * signing out. It only adds to what Flow holds, so running it again after a failure finishes the job.
 */
class PlaylistKeeper
    @Inject
    constructor(
        private val library: YouTubeLibrary,
        private val playlists: PlaylistRepository,
        private val pages: YouTubePlaylistRepository,
        private val podcasts: MusicPodcastLibrary,
        private val kept: KeptPlaylists,
    ) {
        /** Saves everything [account] has; false when any of it could not be read whole. */
        suspend fun keepAll(
            account: String,
            onProgress: (done: Int, total: Int) -> Unit,
        ): Boolean {
            pages.trimMemory()
            val held = library.everyPlaylist(account) ?: return false
            // Flow lists the newest first, so the account's first playlist is saved last.
            val all = (held.videos.map { it to false } + held.music.map { it to true }).asReversed()
            val total = all.size + FIXED_LISTS
            var done = 0
            var complete = true

            fun finished(saved: Boolean) {
                complete = complete && saved
                onProgress(++done, total)
            }
            onProgress(done, total)
            all.chunked(PARALLEL_READS).forEach { round ->
                val read =
                    coroutineScope {
                        round.map { (item, music) -> async { item to music to attemptRead(item, music) } }.awaitAll()
                    }
                read.forEach { (listed, contents) ->
                    val (item, music) = listed
                    finished(contents != null && attempt(item.playlist.id) { save(account, item, music, contents) })
                }
            }
            finished(attempt(SAVED_SHORTS_ID) { keepSavedShorts() })
            // Watch later can run to dozens of pages, so it goes last and the count moves from the start.
            finished(attempt(WATCH_LATER_ID) { keepWatchLater() })
            return complete
        }

        private class Contents(
            val videos: List<Video>,
            val description: String,
            val details: PlaylistDetails? = null,
            val alreadySaved: Boolean = false,
        )

        private suspend fun attemptRead(
            item: AccountLibraryPlaylist,
            music: Boolean,
        ): Contents? {
            var contents: Contents? = null
            attempt(item.playlist.id) {
                contents = read(item, music)
                contents != null
            }
            return contents
        }

        private suspend fun read(
            item: AccountLibraryPlaylist,
            music: Boolean,
        ): Contents? {
            val id = item.playlist.id
            if (playlists.isExternalPlaylistSaved(id)) return Contents(emptyList(), "", alreadySaved = true)
            if (music) {
                val details = YouTubeMusicService.fetchPlaylistDetails(id)?.withEveryPage()
                if (details != null && details.continuation == null && details.tracks.isNotEmpty()) {
                    return Contents(details.tracks.map { it.toStoredVideo() }, details.description.orEmpty(), details.copy(id = id))
                }
            }
            val page = pages.complete(id) ?: return null
            return Contents(page.videos.map { if (music) it.copy(isMusic = true) else it }, page.description)
        }

        private suspend fun save(
            account: String,
            item: AccountLibraryPlaylist,
            music: Boolean,
            contents: Contents,
        ): Boolean {
            val id = item.playlist.id
            when {
                contents.alreadySaved -> {
                    Unit
                }

                item.isOwn -> {
                    if (playlists.getPlaylistEntity(id) == null) {
                        playlists.createPlaylist(id, item.playlist.name, contents.description, isPrivate = true, isMusic = music)
                    }
                    playlists.addVideosToPlaylist(id, contents.videos)
                    kept.remember(account, id)
                }

                contents.details != null -> {
                    playlists.saveMusicCollection(contents.details, podcasts)
                }

                contents.videos.isNotEmpty() -> {
                    playlists.saveExternalPlaylist(
                        id = id,
                        name = item.playlist.name,
                        description = contents.description,
                        thumbnailUrl = item.playlist.thumbnailUrl,
                        isMusic = music,
                        videos = contents.videos,
                    )
                }
            }
            return true
        }

        private suspend fun keepWatchLater(): Boolean {
            val page = pages.complete(WATCH_LATER_ID) ?: return false
            playlists.importIntoFixedList(PlaylistRepository.WATCH_LATER_ID, page.videos)
            return true
        }

        private suspend fun keepSavedShorts(): Boolean {
            val first =
                pages.firstPageResult(SAVED_SHORTS_ID).getOrElse { error ->
                    // An account that never saved a Short has no such playlist.
                    return error is NoSuchElementException || error is YouTubeAlertException
                }
            val page = pages.completeFrom(SAVED_SHORTS_ID, first) ?: return false
            playlists.importIntoFixedList(PlaylistRepository.SAVED_SHORTS_ID, page.videos.map { it.copy(isShort = true) })
            return true
        }

        private suspend fun attempt(
            playlistId: String,
            block: suspend () -> Boolean,
        ): Boolean =
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Keeping $playlistId failed", e)
                false
            }

        private companion object {
            const val TAG = "PlaylistKeeper"
            const val WATCH_LATER_ID = "WL"
            const val SAVED_SHORTS_ID = "YS"
            const val FIXED_LISTS = 2
            const val PARALLEL_READS = 4
        }
    }
