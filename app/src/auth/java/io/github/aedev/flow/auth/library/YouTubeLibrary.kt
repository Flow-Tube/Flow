package io.github.aedev.flow.auth.library

import android.os.SystemClock
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import io.github.aedev.flow.R
import io.github.aedev.flow.auth.account.AccountSettings
import io.github.aedev.flow.auth.account.AuthRequestSigner
import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.feed.YouTubeAccountFeeds
import io.github.aedev.flow.auth.playlists.AccountPlaylistKinds
import io.github.aedev.flow.auth.playlists.editPlaylist
import io.github.aedev.flow.auth.session.ExpiryReason
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.auth.sync.LikeSyncState
import io.github.aedev.flow.auth.sync.PendingWrite
import io.github.aedev.flow.auth.sync.PendingWrites
import io.github.aedev.flow.data.account.AccountLibrary
import io.github.aedev.flow.data.account.AccountLibraryPlaylist
import io.github.aedev.flow.data.account.AccountList
import io.github.aedev.flow.data.account.AccountListRead
import io.github.aedev.flow.data.account.historyDay
import io.github.aedev.flow.data.model.PlaylistInfo
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.repository.YouTubePlaylistRepository
import io.github.aedev.flow.di.ApplicationScope
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.models.YouTubeClient
import io.github.aedev.flow.innertube.pages.renderer.FeedItem
import io.github.aedev.flow.innertube.pages.toWebGridPage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The account's YouTube library for Flow's own library screens: its playlists, Watch later, liked videos and music,
 * and history. Each list is read once per account and kept for [KEEP_MS], so opening a screen again costs nothing. A
 * list shows from its first page while the rest arrive in the background, one load per list however many screens
 * collect it; a list that could not be read comes back empty rather than failing the screen it is merged into.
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
        private val kinds: AccountPlaylistKinds,
        @ApplicationScope private val scope: CoroutineScope,
        private val pendingWrites: PendingWrites,
        private val settings: AccountSettings,
        private val likeSync: LikeSyncState,
        internal val history: AccountHistory,
        private val savedShorts: SavedShortRemoval,
        private val kept: KeptPlaylists,
    ) : AccountLibrary {
        override val librarySongsTitle: Int = R.string.auth_library_songs

        private class Read(
            val account: String,
            val value: Any,
            val atMs: Long,
        )

        /** One account list as read so far: [total] is YouTube's own count, unavailable videos included. */
        private data class ListRead(
            val account: String,
            val videos: List<Video>,
            val total: Int?,
            val next: String?,
            val atMs: Long,
            val days: Map<String, LocalDate> = emptyMap(),
            val positions: Map<String, Long> = emptyMap(),
        )

        private val reads = ConcurrentHashMap<String, Read>()
        private val locks = ConcurrentHashMap<String, Mutex>()
        private val lists = ConcurrentHashMap<AccountList, MutableStateFlow<ListRead?>>()
        private val listLoads = ConcurrentHashMap<AccountList, Job>()
        private val changes = MutableStateFlow(0)
        private val watchingForeground = AtomicBoolean(false)

        /**
         * Changes made in YouTube's own apps reach Flow when it comes back after [AWAY_MS] or more: every list is read
         * again, the screens collecting one at once and the rest when next opened. Starts with the first read.
         */
        private val foreground =
            object : DefaultLifecycleObserver {
                private var stoppedAtMs = 0L

                override fun onStop(owner: LifecycleOwner) {
                    stoppedAtMs = SystemClock.elapsedRealtime()
                }

                override fun onStart(owner: LifecycleOwner) {
                    if (stoppedAtMs != 0L && SystemClock.elapsedRealtime() - stoppedAtMs >= AWAY_MS) forgetAll()
                }
            }

        private fun watchForeground() {
            if (watchingForeground.compareAndSet(false, true)) {
                scope.launch(Dispatchers.Main) { ProcessLifecycleOwner.get().lifecycle.addObserver(foreground) }
            }
        }

        /** Reads every list again, as coming back to Flow after a while does. */
        internal fun forgetAll() {
            reads.clear()
            playlistPages.trimMemory()
            lists.keys.forEach { list ->
                listLoads.remove(list)?.cancel()
                listState(list).update { it?.copy(atMs = 0L) }
            }
            changes.update { it + 1 }
        }

        /**
         * Music lists what YouTube Music's library holds, its podcasts and then its saved albums last, and Videos the rest of YouTube's
         * playlists, each under one only, as [splitAccountPlaylists] decides; both playlist lists are read together, and
         * neither shows until both are read.
         */
        override fun playlists(music: Boolean): Flow<List<AccountLibraryPlaylist>> {
            val listed =
                if (music) {
                    // Podcasts join when they arrive: the lists every account has do not wait for them.
                    combine(playlistSplit(), albums(), podcasts().onStart { emit(emptyList()) }) { split, albums, podcasts ->
                        val listed = split.music + podcasts + albums.map(LibraryAlbum::asLibraryPlaylist)
                        listed.distinctBy { it.playlist.id }
                    }
                } else {
                    playlistSplit().map { it.videos }
                }
            val mine = combine(feeds.accountKey, created) { account, made -> made.filter { it.account == account && it.music == music } }
            return combine(listed, mine, removed) { playlists, made, gone ->
                val now = System.currentTimeMillis()
                playlists.withCreated(made, now).withoutRemoved(gone, now)
            }.distinctUntilChanged()
        }

        private val created = MutableStateFlow<List<CreatedPlaylist>>(emptyList())

        /** Shows a playlist Flow just made at once: YouTube's own list can take a while to hold it. */
        internal fun markCreated(playlist: CreatedPlaylist) = created.update { it + playlist }

        /** Playlists Flow deleted or took out of the library, by when: a list read soon after can still hold them. */
        private val removed = MutableStateFlow<Map<String, Long>>(emptyMap())

        /** Keeps [playlistId] out of the lists for a while, after Flow deleted it or took it out of the library. */
        fun markRemoved(playlistId: String) = removed.update { it + (playlistId to System.currentTimeMillis()) }

        /** Lets [playlistId] show again, after Flow saved it back. */
        fun unmarkRemoved(playlistId: String) = removed.update { it - playlistId }

        internal fun playlistSplit(): Flow<AccountPlaylistSplit> =
            cached(PLAYLISTS, noPlaylists) { account -> playlistLists(account) }
                .mapLatest { lists -> if (lists === noPlaylists) AccountPlaylistSplit() else split(lists) }
                .distinctUntilChanged()

        private suspend fun split(lists: PlaylistLists): AccountPlaylistSplit {
            val before = kinds.shownAs(lists.account)
            val shown = playlistSidesShown(lists.youtube, lists.youtubeMusic)
            if (shown.any { (id, music) -> before[id] != music }) kinds.rememberShown(lists.account, shown)
            return splitAccountPlaylists(lists.youtube, lists.youtubeMusic, kinds.madeAs(lists.account), before + shown)
        }

        /** Every playlist, album and podcast of [account], read now; null when any list could not be read. */
        internal suspend fun everyPlaylist(account: String): AccountPlaylistSplit? {
            val split = split(playlistLists(account) ?: return null)
            val shows = readPodcasts(account) ?: return null
            val albums = readAlbums() ?: return null
            val now = System.currentTimeMillis()
            val music = (split.music + shows + albums.map(LibraryAlbum::asLibraryPlaylist)).distinctBy { it.playlist.id }
            return AccountPlaylistSplit(music.withoutRemoved(removed.value, now), split.videos.withoutRemoved(removed.value, now))
        }

        private val noPlaylists = PlaylistLists("", emptyList(), emptyList())

        private suspend fun playlistLists(account: String): PlaylistLists? =
            coroutineScope {
                val youtubeMusic = async { musicPlaylists(account) }
                val youtube = videoPlaylists(account)
                val music = youtubeMusic.await()
                if (youtube == null || music == null) return@coroutineScope null
                PlaylistLists(account, youtube, music).also { kept.release(account, it.ownIds()) }
            }

        /**
         * YouTube files every liked song under Liked videos as well, so Liked videos leaves out what Liked music holds,
         * reading Liked music on as far as [MUSIC_FILTER_CAP] to know it.
         */
        override fun read(list: AccountList): Flow<AccountListRead> {
            if (list != AccountList.LIKED_VIDEOS) return listRead(list)
            val music =
                listRead(AccountList.LIKED_MUSIC).onEach { read ->
                    if (read.hasMore && read.videos.size < MUSIC_FILTER_CAP) loadMore(AccountList.LIKED_MUSIC)
                }
            return combine(listRead(list), music) { videos, songs -> videos.withoutMusic(songs) }.distinctUntilChanged()
        }

        private fun listRead(list: AccountList): Flow<AccountListRead> =
            combine(feeds.accountKey, changes) { account, _ -> account.also { watchForeground() } }
                .flatMapLatest { account ->
                    if (account == null) {
                        flowOf(AccountListRead())
                    } else {
                        startLoading(account, list)
                        listState(list).map { read ->
                            read
                                ?.takeIf { it.account == account }
                                ?.let {
                                    AccountListRead(
                                        it.videos,
                                        it.total,
                                        it.next != null,
                                        it.days,
                                        heldByFlow(account, list),
                                        it.positions,
                                    )
                                }
                                ?: AccountListRead()
                        }
                    }
                }.distinctUntilChanged()

        /** Once the like sync has read every like, Flow's own liked lists hold them all. */
        private suspend fun heldByFlow(
            account: String,
            list: AccountList,
        ): Boolean =
            (list == AccountList.LIKED_VIDEOS || list == AccountList.LIKED_MUSIC) &&
                settings.mirrorActions.first() &&
                likeSync.read(account)?.ordered == true

        override suspend fun remove(
            list: AccountList,
            videoIds: Set<String>,
        ) {
            if (videoIds.isEmpty()) return
            val removed =
                videoIds.filter { videoId ->
                    when (list) {
                        AccountList.WATCH_LATER -> removeFromWatchLater(videoId)
                        AccountList.SAVED_SHORTS -> savedShorts.remove(videoId)
                        AccountList.LIKED_VIDEOS, AccountList.LIKED_MUSIC -> unlike(videoId)
                        AccountList.HISTORY -> history.remove(videoId)
                        AccountList.LIBRARY_SONGS -> removeFromMusicLibrary(videoId)
                    }
                }
            if (removed.isEmpty()) return
            playlistPages.trimMemory()
            dropShown(list, removed.toSet())
        }

        override suspend fun removeFromHistory(
            videoId: String,
            isMusic: Boolean,
        ) {
            if (isMusic) history.removeSong(videoId) else remove(AccountList.HISTORY, setOf(videoId))
        }

        override val historyPaused: Flow<Boolean?> =
            combine(feeds.accountKey, history.controls) { account, _ -> history.pausedFor(account) }

        override suspend fun setHistoryPaused(paused: Boolean): Boolean = history.setPaused(paused)

        override suspend fun clearHistory(): Boolean {
            val cleared = history.clear()
            if (cleared) {
                listState(
                    AccountList.HISTORY,
                ).update { it?.copy(videos = emptyList(), next = null, days = emptyMap(), positions = emptyMap()) }
                forget(AccountList.HISTORY)
            }
            return cleared
        }

        /** Takes the likes the account's lists show among [videoIds] off the account, where likes are not kept in step. */
        internal suspend fun unlikeShown(videoIds: Set<String>) {
            val shown =
                LIKED_LISTS.flatMapTo(HashSet()) { list ->
                    listState(list)
                        .value
                        ?.videos
                        .orEmpty()
                        .map { it.id }
                }
            remove(AccountList.LIKED_VIDEOS, videoIds intersect shown)
            dropLikes(videoIds)
        }

        /** Stops showing [videoIds] in either liked list. */
        internal fun dropLikes(videoIds: Set<String>) = LIKED_LISTS.forEach { dropShown(it, videoIds) }

        /** Stops showing [videoIds] in what was read of [list], after Flow took them out of it on YouTube. */
        fun dropShown(
            list: AccountList,
            videoIds: Set<String>,
        ) {
            listState(list).update { read ->
                val kept = read?.videos?.filterNot { it.id in videoIds } ?: return@update read
                read.copy(videos = kept, total = read.total?.minus(read.videos.size - kept.size)?.coerceAtLeast(0))
            }
        }

        /** Reads [list] again, after Flow changed it on YouTube; what was read stays shown until the new read arrives. */
        fun forget(list: AccountList) {
            listLoads.remove(list)?.cancel()
            listState(list).update { it?.copy(atMs = 0L) }
            changes.update { it + 1 }
        }

        /** Reads the account's playlists again, after Flow made, changed or removed one on YouTube. */
        fun forgetPlaylists() {
            reads.remove(PLAYLISTS)
            reads.remove(MUSIC_ALBUMS)
            reads.remove(MUSIC_PODCASTS)
            changes.update { it + 1 }
        }

        private fun listState(list: AccountList) = lists.getOrPut(list) { MutableStateFlow(null) }

        override fun loadMore(list: AccountList) {
            val read = listState(list).value ?: return
            val token = read.next ?: return
            launchLoad(list) {
                val page = pageOf(list, token) ?: return@launchLoad
                listState(list).update { current ->
                    current?.takeIf { it.account == read.account && it.next == token }?.copy(
                        videos = (current.videos + page.videos).distinctBy { it.id },
                        next = page.next,
                        days = page.days + current.days,
                        positions = page.positions + current.positions,
                    ) ?: current
                }
            }
        }

        private fun startLoading(
            account: String,
            list: AccountList,
        ) {
            val read = listState(list).value
            if (read != null && read.account == account && System.currentTimeMillis() - read.atMs < KEEP_MS) return
            launchLoad(list) {
                val startedMs = System.currentTimeMillis()
                val page = pageOf(list, null) ?: return@launchLoad
                listState(list).value =
                    ListRead(account, page.videos.distinctBy { it.id }, page.total, page.next, startedMs, page.days, page.positions)
            }
        }

        /** One load per list at a time: a second screen collecting the list, or a second scroll, waits for the first. */
        @Synchronized
        private fun launchLoad(
            list: AccountList,
            block: suspend () -> Unit,
        ) {
            if (listLoads[list]?.isActive == true) return
            listLoads[list] = scope.launch { runCatching { block() } }
        }

        private suspend fun pageOf(
            list: AccountList,
            token: String?,
        ): ListPage? =
            when (list) {
                AccountList.WATCH_LATER -> {
                    playlistPage(WATCH_LATER_ID, token)
                }

                AccountList.SAVED_SHORTS -> {
                    playlistPage(SAVED_SHORTS_ID, token)?.let { page ->
                        ListPage(page.videos.map { it.copy(isShort = true) }, page.next, page.total)
                    }
                }

                AccountList.LIKED_VIDEOS -> {
                    playlistPage(LIKED_ID, token)
                }

                AccountList.LIKED_MUSIC -> {
                    playlistPage(LIKED_MUSIC_ID, token)?.let { page ->
                        ListPage(page.videos.map { it.copy(isMusic = true) }, page.next, page.total)
                    }
                }

                AccountList.HISTORY -> {
                    history.page(token)
                }

                AccountList.LIBRARY_SONGS -> {
                    librarySongsPage(token)
                }
            }

        private fun <T : Any> cached(
            key: String,
            empty: T,
            load: suspend (String) -> T?,
        ): Flow<T> =
            combine(feeds.accountKey, changes) { account, _ -> account.also { watchForeground() } }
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
            val playlists = musicLibraryPages(MUSIC_PLAYLISTS_BROWSE_ID)?.flatMap(::parseMusicLibraryPlaylists) ?: return null
            signer.rememberPlaylists(account, playlists.map { it.playlist.id })
            return playlists.distinctBy { it.playlist.id }
        }

        private fun albums(): Flow<List<LibraryAlbum>> = cached(MUSIC_ALBUMS, emptyList()) { readAlbums() }

        private suspend fun readAlbums(): List<LibraryAlbum>? =
            musicLibraryPages(MUSIC_ALBUMS_BROWSE_ID)?.flatMap(::parseMusicLibraryAlbums)

        private fun podcasts(): Flow<List<AccountLibraryPlaylist>> = cached(MUSIC_PODCASTS, emptyList(), ::readPodcasts)

        private suspend fun readPodcasts(account: String): List<AccountLibraryPlaylist>? =
            musicLibraryPages(MUSIC_PODCASTS_BROWSE_ID)
                ?.flatMap(::parseMusicLibraryPodcasts)
                ?.also { podcasts -> signer.rememberPlaylists(account, podcasts.map { it.playlist.id }) }

        /** The albums in the account's YouTube Music library, by browse id and playlist id; empty without an account. */
        suspend fun albumIds(): Set<String> = albums().first().flatMapTo(HashSet()) { listOfNotNull(it.browseId, it.playlistId) }

        /** The playlist id that saves or unsaves the library album [browseId]; null when the library does not hold it. */
        suspend fun albumPlaylistId(browseId: String): String? = albums().first().firstOrNull { it.browseId == browseId }?.playlistId

        /** A YouTube Music library page and the pages after it, as far as [MAX_PLAYLIST_PAGES]; null when the first failed. */
        private suspend fun musicLibraryPages(browseId: String): List<JsonObject>? {
            val pages = mutableListOf<JsonObject>()
            var fields = buildJsonObject { put("browseId", browseId) }
            repeat(MAX_PLAYLIST_PAGES) {
                val body =
                    (
                        accounts.call(
                            "browse",
                            fields,
                            CallPurpose.PERSONAL,
                            YouTubeClient.WEB_REMIX,
                            YouTubeAccounts.MUSIC_HOST,
                        ) as? SignedResult.Ok
                    )?.body ?: return pages.takeIf { it.isNotEmpty() }
                pages += body
                val next = libraryContinuation(body) ?: return pages
                fields = buildJsonObject { put("continuation", next) }
            }
            return pages
        }

        private suspend fun playlistPage(
            playlistId: String,
            token: String?,
        ): ListPage? {
            if (token == null) {
                val first = playlistPages.firstPage(playlistId) ?: return null
                return ListPage(first.videos, first.continuation, first.videoCount)
            }
            val (videos, next) = playlistPages.nextPage(playlistId, token) ?: return null
            return ListPage(videos, next, null)
        }

        /** Remove tokens of the library songs read so far, by video id: YouTube takes a song out only by its token. */
        private val libraryRemoveTokens = ConcurrentHashMap<String, String>()

        private suspend fun librarySongsPage(token: String?): ListPage? {
            val fields = buildJsonObject { if (token == null) put("browseId", LIBRARY_SONGS_BROWSE_ID) else put("continuation", token) }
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
            val songs = parseLibrarySongs(body)
            songs.forEach { song -> song.removeToken?.let { libraryRemoveTokens[song.video.id] = it } }
            return ListPage(songs.map { it.video }, libraryContinuation(body), null)
        }

        private suspend fun removeFromWatchLater(videoId: String): Boolean =
            when (accounts.editPlaylist(WATCH_LATER_ID, videoId, saved = false)) {
                true -> true
                false -> false
                null -> true.also { pendingWrites.add(PendingWrite(videoId, System.currentTimeMillis(), WATCH_LATER_ID, saved = false)) }
            }

        private suspend fun removeFromMusicLibrary(videoId: String): Boolean {
            val token = libraryRemoveTokens[videoId] ?: return false
            val fields = buildJsonObject { putJsonArray("feedbackTokens") { add(token) } }
            val done =
                accounts.call("feedback", fields, CallPurpose.PERSONAL, YouTubeClient.WEB_REMIX, YouTubeAccounts.MUSIC_HOST) is
                    SignedResult.Ok
            if (done) libraryRemoveTokens.remove(videoId)
            return done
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
            const val AWAY_MS = 30_000L
            const val MUSIC_FILTER_CAP = 1_000
            const val MAX_PLAYLIST_PAGES = 5
            const val PLAYLISTS = "playlists"
            const val MUSIC_ALBUMS = "music_albums"
            const val MUSIC_PODCASTS = "music_podcasts"
            const val MUSIC_PODCASTS_BROWSE_ID = "FEmusic_library_non_music_audio_list"
            const val MUSIC_ALBUMS_BROWSE_ID = "FEmusic_liked_albums"
            const val PLAYLISTS_BROWSE_ID = "FEplaylist_aggregation"
            const val MUSIC_PLAYLISTS_BROWSE_ID = "FEmusic_liked_playlists"
            const val LIBRARY_SONGS_BROWSE_ID = "FEmusic_liked_videos"
            const val LIKED_ID = "LL"
            const val WATCH_LATER_ID = "WL"
            const val SAVED_SHORTS_ID = "YS"
            const val LIKED_MUSIC_ID = "LM"
            val LIKED_LISTS = listOf(AccountList.LIKED_VIDEOS, AccountList.LIKED_MUSIC)
            val ACCOUNT_LISTS = setOf(LIKED_ID, WATCH_LATER_ID, SAVED_SHORTS_ID, LIKED_MUSIC_ID)
        }
    }
