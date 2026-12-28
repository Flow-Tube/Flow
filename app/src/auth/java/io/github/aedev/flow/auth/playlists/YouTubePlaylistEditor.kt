package io.github.aedev.flow.auth.playlists

import io.github.aedev.flow.R
import io.github.aedev.flow.auth.account.AuthRequestSigner
import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.account.accountKey
import io.github.aedev.flow.auth.library.CreatedPlaylist
import io.github.aedev.flow.auth.library.YouTubeLibrary
import io.github.aedev.flow.auth.session.SessionState
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.auth.sync.PendingWrite
import io.github.aedev.flow.auth.sync.PendingWrites
import io.github.aedev.flow.data.account.AccountLibraryPlaylist
import io.github.aedev.flow.data.account.AccountList
import io.github.aedev.flow.data.account.AccountPlaylistChoice
import io.github.aedev.flow.data.account.AccountPlaylists
import io.github.aedev.flow.data.account.PlaylistPrivacy
import io.github.aedev.flow.data.model.PlaylistInfo
import io.github.aedev.flow.data.repository.YouTubePlaylistRepository
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.models.YouTubeClient
import io.github.aedev.flow.innertube.pages.stringOrNull
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import javax.inject.Inject
import javax.inject.Singleton

/** Saves videos to the account's own YouTube playlists and takes them out again. */
@Singleton
class YouTubePlaylistEditor
    @Inject
    constructor(
        private val accounts: YouTubeAccounts,
        private val playlistCache: YouTubePlaylistRepository,
        private val library: YouTubeLibrary,
        private val kinds: AccountPlaylistKinds,
        private val signer: AuthRequestSigner,
        private val pendingWrites: PendingWrites,
    ) : AccountPlaylists {
        override fun privacyLabel(privacy: PlaylistPrivacy): Int =
            when (privacy) {
                PlaylistPrivacy.PUBLIC -> R.string.auth_playlist_public
                PlaylistPrivacy.UNLISTED -> R.string.auth_playlist_unlisted
                PlaylistPrivacy.PRIVATE -> R.string.auth_playlist_private
            }

        override suspend fun choicesFor(
            videoId: String,
            music: Boolean,
        ): Result<List<AccountPlaylistChoice>>? =
            coroutineScope {
                val split = async { library.playlistSplit().first() }
                val episodes = async { if (music) episodesForLater(videoId) else null }
                val fields = buildJsonObject { putJsonArray("videoIds") { add(videoId) } }
                when (val result = accounts.call("playlist/get_add_to_playlist", fields, CallPurpose.PERSONAL)) {
                    is SignedResult.Ok -> {
                        val choices = parseAddToPlaylist(result.body)
                        val account = accounts.current?.accountKey
                        val madeAs = account?.let { kinds.madeAs(it) }.orEmpty()
                        if (account != null) signer.rememberPlaylists(account, choices.map { it.id }.filterNot { it == WATCH_LATER_ID })
                        val listed = split.await()
                        val thumbnails = (listed.music + listed.videos).associate { it.playlist.id to it.playlist.thumbnailUrl }
                        // One neither list shows yet nor Flow made is offered in both sheets rather than in neither.
                        Result.success(
                            listOfNotNull(episodes.await()) +
                                choices
                                    .filter { it.id == WATCH_LATER_ID || (madeAs[it.id] ?: listed.isMusic(it.id) ?: music) == music }
                                    .map { it.copy(thumbnailUrl = thumbnails[it.id].orEmpty()) },
                        )
                    }

                    SignedResult.NotSigned -> {
                        split.cancel()
                        episodes.cancel()
                        null
                    }

                    is SignedResult.Expired, is SignedResult.Failed -> {
                        split.cancel()
                        episodes.cancel()
                        Result.failure(IllegalStateException("$result"))
                    }
                }
            }

        /** Episodes for Later, which a podcast episode is offered and a song is not; YouTube's own save sheet leaves it out. */
        private suspend fun episodesForLater(videoId: String): AccountPlaylistChoice? {
            val fields = buildJsonObject { put("videoId", videoId) }
            val answer = accounts.call("next", fields, CallPurpose.PERSONAL, YouTubeClient.WEB_REMIX, YouTubeAccounts.MUSIC_HOST)
            return (answer as? SignedResult.Ok)?.body?.let { parseEpisodesForLater(it, videoId) }
        }

        override suspend fun create(
            title: String,
            description: String,
            music: Boolean,
            videoIds: List<String>,
            privacy: PlaylistPrivacy,
        ): String? {
            val account = accounts.current?.accountKey ?: return null
            val fields =
                buildJsonObject {
                    put("title", title)
                    if (description.isNotBlank()) put("description", description)
                    put("privacyStatus", privacy.name)
                    if (videoIds.isNotEmpty()) putJsonArray("videoIds") { videoIds.forEach { add(it) } }
                }
            val result =
                if (music) {
                    accounts.call("playlist/create", fields, CallPurpose.PERSONAL, YouTubeClient.WEB_REMIX, YouTubeAccounts.MUSIC_HOST)
                } else {
                    accounts.call("playlist/create", fields, CallPurpose.PERSONAL)
                }
            val id =
                (result as? SignedResult.Ok)
                    ?.body
                    ?.get("playlistId")
                    ?.stringOrNull()
                    ?.takeIf(String::isNotBlank) ?: return null
            kinds.remember(account, mapOf(id to music))
            signer.rememberPlaylists(account, listOf(id))
            val made =
                PlaylistInfo(id, title, description, videoIds.size, thumbnailUrl = "", privacy == PlaylistPrivacy.PRIVATE, createdAt = 0L)
            library.markCreated(CreatedPlaylist(account, music, System.currentTimeMillis(), AccountLibraryPlaylist(made, isOwn = true)))
            library.forgetPlaylists()
            return id
        }

        override suspend fun setSaved(
            playlistId: String,
            videoId: String,
            saved: Boolean,
        ): Boolean {
            when (accounts.editPlaylist(playlistId, videoId, saved)) {
                true -> {}

                false -> {
                    return false
                }

                null -> {
                    pendingWrites.add(PendingWrite(videoId, System.currentTimeMillis(), playlistId = playlistId, saved = saved))
                }
            }
            playlistCache.trimMemory()
            if (playlistId == WATCH_LATER_ID) {
                if (!saved) library.dropShown(AccountList.WATCH_LATER, setOf(videoId))
                library.forget(AccountList.WATCH_LATER)
            }
            return true
        }

        override suspend fun addAll(
            playlistId: String,
            videoIds: List<String>,
        ): Boolean {
            val edits = addEdits(videoIds, MAX_ACTIONS, addsOnTop = playlistId == WATCH_LATER_ID)
            val done = edits.all { accounts.editPlaylist(playlistId, it) }
            // Some may have gone in even when a later part was refused.
            changed(true)
            if (playlistId == WATCH_LATER_ID) library.forget(AccountList.WATCH_LATER)
            return done
        }

        override suspend fun withdrawRemoval(
            playlistId: String,
            videoId: String,
        ) = pendingWrites.withdraw { it.playlistId == playlistId && it.videoId == videoId && !it.saved }

        override suspend fun holds(
            playlistId: String,
            videoId: String,
        ): Boolean? = saveChoice(playlistId, videoId)?.containsVideo

        // The save sheet is the one answer that names each playlist's privacy; it needs a video, and any will do.
        override suspend fun privacyOf(playlistId: String): PlaylistPrivacy? = saveChoice(playlistId, ANY_VIDEO_ID)?.privacy

        override val isSignedIn: Flow<Boolean> = accounts.state.map { it is SessionState.Active }.distinctUntilChanged()

        private suspend fun saveChoice(
            playlistId: String,
            videoId: String,
        ): AccountPlaylistChoice? {
            val fields = buildJsonObject { putJsonArray("videoIds") { add(videoId) } }
            val answer = accounts.call("playlist/get_add_to_playlist", fields, CallPurpose.PERSONAL) as? SignedResult.Ok ?: return null
            return parseAddToPlaylist(answer.body).firstOrNull { it.id == playlistId }
        }

        override suspend fun owns(playlistId: String): Boolean {
            if (!isEditable(playlistId)) return false
            val account = accounts.current?.accountKey ?: return false
            // A playlist just made takes a while to appear in the library lists.
            return kinds.knows(account, playlistId) || ownPlaylists().any { it.playlist.id == playlistId }
        }

        override suspend fun edit(
            playlistId: String,
            title: String,
            description: String?,
            privacy: PlaylistPrivacy?,
        ): Boolean =
            changed(
                accounts.editPlaylist(
                    playlistId,
                    listOfNotNull(
                        playlistAction("ACTION_SET_PLAYLIST_NAME", "playlistName" to title),
                        description?.let { playlistAction("ACTION_SET_PLAYLIST_DESCRIPTION", "playlistDescription" to it) },
                        privacy?.let { playlistAction("ACTION_SET_PLAYLIST_PRIVACY", "playlistPrivacy" to it.name) },
                    ),
                ),
            )

        override suspend fun isCollaborative(playlistId: String): Boolean? =
            if (isEditable(playlistId)) accounts.readCollaboration(playlistId) else null

        override suspend fun setCollaborative(
            playlistId: String,
            collaborative: Boolean,
        ): Boolean = isEditable(playlistId) && accounts.editPlaylist(playlistId, listOf(collaborationAction(collaborative)))

        override suspend fun inviteLink(playlistId: String): String? =
            accounts.sendPlaylistEdit(playlistId, listOf(collaborationAction(true), inviteLinkAction()))?.let(::parseInviteLink)

        override suspend fun delete(playlistId: String): Boolean {
            if (!isEditable(playlistId)) return false
            val fields = buildJsonObject { put("playlistId", playlistId) }
            val deleted = accounts.call("playlist/delete", fields, CallPurpose.PERSONAL) is SignedResult.Ok
            if (deleted) {
                accounts.current?.accountKey?.let { kinds.forget(it, playlistId) }
                library.markRemoved(playlistId)
            }
            return changed(deleted)
        }

        override suspend fun remove(
            playlistId: String,
            videoIds: Set<String>,
        ): Boolean =
            changed(
                accounts.editPlaylist(
                    playlistId,
                    videoIds.map { playlistAction("ACTION_REMOVE_VIDEO_BY_VIDEO_ID", "removedVideoId" to it) },
                ),
            )

        override suspend fun reorder(
            playlistId: String,
            order: List<String>,
        ): Boolean {
            val entries = entriesOf(playlistId) ?: return false
            val moves =
                playlistMoves(entries, order).map { move ->
                    val values = listOfNotNull("setVideoId" to move.setVideoId, move.successor?.let { "movedSetVideoIdSuccessor" to it })
                    playlistAction("ACTION_MOVE_VIDEO_BEFORE", *values.toTypedArray())
                }
            return changed(moves.chunked(MAX_ACTIONS).all { accounts.editPlaylist(playlistId, it, music = true) })
        }

        override suspend fun isInLibrary(id: String): Boolean? {
            if (accounts.current == null) return null
            if (id.startsWith(ALBUM_PREFIX) || id.startsWith(ALBUM_PLAYLIST_PREFIX)) return id in library.albumIds()
            val playlists = library.playlists(music = true).first() + library.playlists(music = false).first()
            return playlists.any { it.playlist.id == id }
        }

        override suspend fun setInLibrary(
            playlistId: String,
            saved: Boolean,
        ): Boolean {
            // The Library lists a saved album by its browse id; YouTube saves and unsaves it by its playlist id.
            val target = if (playlistId.startsWith(ALBUM_PREFIX)) library.albumPlaylistId(playlistId) ?: return false else playlistId
            val fields = buildJsonObject { putJsonObject("target") { put("playlistId", target) } }
            val endpoint = if (saved) "like/like" else "like/removelike"
            val done =
                accounts.call(
                    endpoint,
                    fields,
                    CallPurpose.PERSONAL,
                    YouTubeClient.WEB_REMIX,
                    YouTubeAccounts.MUSIC_HOST,
                ) is SignedResult.Ok
            if (done) {
                listOf(playlistId, target).forEach { if (saved) library.unmarkRemoved(it) else library.markRemoved(it) }
            }
            return changed(done)
        }

        private suspend fun ownPlaylists() =
            (library.playlists(music = false).first() + library.playlists(music = true).first()).filter { it.isOwn }

        /** Each video id of the account's [playlistId] with its entry id, read through YouTube Music; null when it could not be. */
        private suspend fun entriesOf(playlistId: String): List<Pair<String, String>>? {
            val account = accounts.current?.accountKey ?: return null
            signer.rememberPlaylists(account, listOf(playlistId))
            val first = YouTube.playlist(playlistId).getOrNull() ?: return null
            val songs = first.songs.toMutableList()
            var token = first.songsContinuation
            var pages = 1
            while (token != null && pages < MAX_PAGES) {
                val page = YouTube.playlistContinuation(token, playlistId).getOrNull() ?: return null
                songs += page.songs
                token = page.continuation
                pages++
            }
            if (token != null) return null
            return songs.mapNotNull { song -> song.setVideoId?.let { song.id to it } }
        }

        /** After an edit YouTube accepted, the lists Flow keeps are read again, so every screen shows the change. */
        private fun changed(done: Boolean): Boolean {
            if (done) {
                playlistCache.trimMemory()
                library.forgetPlaylists()
            }
            return done
        }

        private companion object {
            const val WATCH_LATER_ID = "WL"
            const val ANY_VIDEO_ID = "jNQXAC9IVRw"
            const val ALBUM_PREFIX = "MPRE"
            const val ALBUM_PLAYLIST_PREFIX = "OLAK5uy_"
            const val MAX_ACTIONS = 100
            const val MAX_PAGES = 50

            /** YouTube's own lists, mixes, albums and podcasts, which no account can rename, delete or reorder. */
            private val FixedIds = setOf("LL", "WL", "LM", "SE", "YS")
            private val FixedPrefixes = listOf("RD", "OLAK", "MPRE", "FE", "MPSP", "LP", "UU")

            fun isEditable(playlistId: String): Boolean = playlistId !in FixedIds && FixedPrefixes.none(playlistId::startsWith)
        }
    }
