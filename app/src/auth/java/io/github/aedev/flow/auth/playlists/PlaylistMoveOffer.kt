package io.github.aedev.flow.auth.playlists

import io.github.aedev.flow.auth.account.AccountSettings
import io.github.aedev.flow.auth.account.accountDigest
import io.github.aedev.flow.auth.library.KeptPlaylists
import io.github.aedev.flow.data.account.AccountPlaylists
import io.github.aedev.flow.data.account.moveFromFlow
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.localmedia.LocalMediaIds
import io.github.aedev.flow.data.model.PlaylistInfo
import io.github.aedev.flow.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/** One of Flow's own playlists the account can take, and whether it goes to YouTube Music. */
data class MovablePlaylist(
    val playlist: PlaylistInfo,
    val music: Boolean,
)

/** How a move of Flow's playlists to the account went. */
data class MoveReport(
    val moved: Int,
    val refused: Int,
)

/**
 * The offer made once per signed-in account to move Flow's own playlists to it, so the official apps show them too:
 * music ones to YouTube Music, video ones to YouTube. Answering either way, or a move, settles it for that account;
 * each playlist's Library menu still offers the move later.
 */
@Singleton
class PlaylistMoveOffer
    @Inject
    constructor(
        private val settings: AccountSettings,
        private val repository: PlaylistRepository,
        private val playlists: AccountPlaylists,
        private val kept: KeptPlaylists,
        @ApplicationScope private val scope: CoroutineScope,
    ) {
        /** Flow's playlists to offer [account], bar the ones kept from it; empty when it was already asked or there are none. */
        suspend fun offerFor(account: String): List<MovablePlaylist> {
            if (accountDigest(account) in settings.moveOffered.first()) return emptyList()
            val video = repository.getUserCreatedVideoPlaylistsFlow().first().map { MovablePlaylist(it, music = false) }
            val music = repository.getUserCreatedMusicPlaylistsFlow().first().map { MovablePlaylist(it, music = true) }
            val fromAccount = kept.idsOf(account)
            return (music + video).filter { candidate ->
                candidate.playlist.id !in FixedIds && candidate.playlist.id !in fromAccount &&
                    repository.holdsOnlineSongs(candidate.playlist.id)
            }
        }

        suspend fun decline(account: String) = settings.setMoveOffered(accountDigest(account))

        /** Moves [movable] one at a time, in the app's scope so leaving the screen does not cut a move in half. */
        suspend fun accept(
            account: String,
            movable: List<MovablePlaylist>,
        ): MoveReport {
            settings.setMoveOffered(accountDigest(account))
            return scope
                .async {
                    val moved = movable.count { playlists.moveFromFlow(repository, it.playlist, it.music) }
                    MoveReport(moved, movable.size - moved)
                }.await()
        }

        /** An empty playlist moves too; one holding only songs from the device has nothing YouTube can take. */
        private suspend fun PlaylistRepository.holdsOnlineSongs(playlistId: String): Boolean {
            val songs = getPlaylistVideosFlow(playlistId).first()
            return songs.isEmpty() || songs.any { !LocalMediaIds.isLocal(it.id) }
        }

        private companion object {
            val FixedIds = setOf(PlaylistRepository.WATCH_LATER_ID, PlaylistRepository.SAVED_SHORTS_ID)
        }
    }
