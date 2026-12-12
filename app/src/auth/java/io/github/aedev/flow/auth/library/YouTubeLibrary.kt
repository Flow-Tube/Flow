package io.github.aedev.flow.auth.library

import io.github.aedev.flow.auth.account.AuthRequestSigner
import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.feed.YouTubeAccountFeeds
import io.github.aedev.flow.auth.playlists.editPlaylist
import io.github.aedev.flow.auth.session.ExpiryReason
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.data.account.AccountLibrary
import io.github.aedev.flow.data.account.AccountLibraryPlaylist
import io.github.aedev.flow.data.account.AccountList
import io.github.aedev.flow.data.model.PlaylistInfo
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.repository.YouTubePlaylistRepository
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.models.YouTubeClient
import io.github.aedev.flow.innertube.pages.renderer.FeedItem
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The account's YouTube library for Flow's own library screens: its playlists, Watch later, liked videos and music,
 * and history. Each list is read once per account and kept for [KEEP_MS], so opening a screen again costs nothing; a
 * list that could not be read comes back empty rather than failing the screen it is merged into.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class YouTubeLibrary
    @Inject
    constructor(
        private val accounts: YouTubeAccounts,
        private val feeds: YouTubeAccountFeeds,
        private val signer: AuthRequestSigner,
        private val playlistPages: YouTubePlaylistRepository,
    ) : AccountLibrary {
        private class Read(
            val account: String,
            val value: Any,
            val atMs: Long,
        )

        private val reads = ConcurrentHashMap<String, Read>()
        private val locks = ConcurrentHashMap<String, Mutex>()
        private val changes = MutableStateFlow(0)

        override fun playlists(music: Boolean): Flow<List<AccountLibraryPlaylist>> =
            read(if (music) MUSIC_PLAYLISTS else VIDEO_PLAYLISTS, emptyList()) { account ->
                if (music) musicPlaylists(account) else videoPlaylists(account)
            }

        override fun videos(list: AccountList): Flow<List<Video>> = read(list.name, emptyList()) { videosOf(list) }

        override suspend fun remove(
            list: AccountList,
            videoIds: Set<String>,
        ) {
            if (videoIds.isEmpty()) return
            val removed =
                videoIds.filter { videoId ->
                    when (list) {
                        AccountList.WATCH_LATER -> accounts.editPlaylist(WATCH_LATER_ID, videoId, saved = false)
                        AccountList.LIKED_VIDEOS, AccountList.LIKED_MUSIC -> unlike(videoId)
                        AccountList.HISTORY -> false
                    }
                }
            if (removed.isEmpty()) return
            playlistPages.trimMemory()
            reads.computeIfPresent(list.name) { _, read ->
                @Suppress("UNCHECKED_CAST")
                Read(read.account, (read.value as List<Video>).filterNot { it.id in removed }, read.atMs)
            }
            changes.update { it + 1 }
        }

        /** Reads [list] again next time it is shown, after Flow changed it on YouTube. */
        fun forget(list: AccountList) {
            reads.remove(list.name)
            changes.update { it + 1 }
        }

        private fun <T : Any> read(
            key: String,
            empty: T,
            load: suspend (String) -> T?,
        ): Flow<T> =
            combine(feeds.accountKey, changes) { account, _ -> account }
                .mapLatest { account -> account?.let { cachedOrLoad(it, key, load) } ?: empty }
                .distinctUntilChanged()

        @Suppress("UNCHECKED_CAST")
        private suspend fun <T : Any> cachedOrLoad(
            account: String,
            key: String,
            load: suspend (String) -> T?,
        ): T? =
            locks.getOrPut(key) { Mutex() }.withLock {
                val now = System.currentTimeMillis()
                reads[key]?.takeIf { it.account == account && now - it.atMs < KEEP_MS }?.let { return@withLock it.value as T }
                runCatching { load(account) }.getOrNull()?.also { reads[key] = Read(account, it, now) }
            }

        private suspend fun videoPlaylists(account: String): List<AccountLibraryPlaylist>? {
            val playlists = mutableListOf<AccountLibraryPlaylist>()
            var continuation: String? = null
            repeat(MAX_PLAYLIST_PAGES) { page ->
                if (page > 0 && continuation == null) return@repeat
                val grid = YouTube.webGridBrowse(PLAYLISTS_BROWSE_ID, continuation, personal = true).getOrNull() ?: return null
                if (grid.loggedOut) return expired()
                grid.items
                    .mapNotNull { (it as? FeedItem.PlaylistItem)?.playlist }
                    .filterNot { it.id in ACCOUNT_LISTS }
                    .mapTo(playlists) { playlist ->
                        AccountLibraryPlaylist(
                            PlaylistInfo(
                                id = playlist.id,
                                name = playlist.name,
                                description = playlist.description,
                                videoCount = playlist.videoCount,
                                thumbnailUrl = playlist.thumbnailUrl,
                                isPrivate = false,
                                createdAt = 0L,
                            ),
                            isOwn = playlist.ownerId == null,
                        )
                    }
                continuation = grid.continuation
            }
            signer.rememberPlaylists(account, playlists.map { it.playlist.id })
            return playlists.distinctBy { it.playlist.id }
        }

        private suspend fun musicPlaylists(account: String): List<AccountLibraryPlaylist>? {
            val fields = buildJsonObject { put("browseId", MUSIC_PLAYLISTS_BROWSE_ID) }
            val body =
                (
                    accounts.call(
                        "browse",
                        fields,
                        CallPurpose.PERSONAL,
                        YouTubeClient.WEB_REMIX,
                        YouTubeAccounts.MUSIC_HOST,
                    ) as? SignedResult.Ok
                )?.body ?: return null
            val playlists = parseMusicLibraryPlaylists(body)
            signer.rememberPlaylists(account, playlists.map { it.playlist.id })
            return playlists
        }

        private suspend fun videosOf(list: AccountList): List<Video>? =
            when (list) {
                AccountList.WATCH_LATER -> playlistVideos(WATCH_LATER_ID)
                AccountList.LIKED_VIDEOS -> playlistVideos(LIKED_ID)
                AccountList.LIKED_MUSIC -> playlistVideos(LIKED_MUSIC_ID)?.map { it.copy(isMusic = true) }
                AccountList.HISTORY -> history()
            }

        private suspend fun playlistVideos(playlistId: String): List<Video>? {
            val first = playlistPages.firstPage(playlistId) ?: return null
            val videos = first.videos.toMutableList()
            var continuation = first.continuation
            repeat(MAX_LIST_PAGES - 1) {
                val token = continuation ?: return@repeat
                val (more, next) = playlistPages.nextPage(playlistId, token) ?: return@repeat
                videos += more
                continuation = next
            }
            return videos.distinctBy { it.id }
        }

        private suspend fun history(): List<Video>? {
            val videos = mutableListOf<Video>()
            var continuation: String? = null
            repeat(MAX_HISTORY_PAGES) { page ->
                if (page > 0 && continuation == null) return@repeat
                val grid = YouTube.webGridBrowse(HISTORY_BROWSE_ID, continuation, personal = true).getOrNull() ?: return null
                if (grid.loggedOut) return expired()
                grid.items.mapNotNullTo(videos) { item ->
                    when (item) {
                        is FeedItem.VideoItem -> item.video
                        is FeedItem.ShortItem -> item.video.copy(isShort = true)
                        else -> null
                    }
                }
                continuation = grid.continuation
            }
            return videos.distinctBy { it.id }
        }

        private suspend fun unlike(videoId: String): Boolean {
            val fields = buildJsonObject { putJsonObject("target") { put("videoId", videoId) } }
            return accounts.call("like/removelike", fields, CallPurpose.PERSONAL) is SignedResult.Ok
        }

        private fun <T> expired(): T? {
            accounts.current?.let { accounts.expire(it.generation, ExpiryReason.SIGNED_OUT_RESPONSE) }
            return null
        }

        private companion object {
            const val KEEP_MS = 10 * 60_000L
            const val MAX_PLAYLIST_PAGES = 5
            const val MAX_LIST_PAGES = 5
            const val MAX_HISTORY_PAGES = 3
            const val VIDEO_PLAYLISTS = "playlists"
            const val MUSIC_PLAYLISTS = "music_playlists"
            const val PLAYLISTS_BROWSE_ID = "FEplaylist_aggregation"
            const val MUSIC_PLAYLISTS_BROWSE_ID = "FEmusic_liked_playlists"
            const val HISTORY_BROWSE_ID = "FEhistory"
            const val LIKED_ID = "LL"
            const val WATCH_LATER_ID = "WL"
            const val LIKED_MUSIC_ID = "LM"
            val ACCOUNT_LISTS = setOf(LIKED_ID, WATCH_LATER_ID, LIKED_MUSIC_ID)
        }
    }
