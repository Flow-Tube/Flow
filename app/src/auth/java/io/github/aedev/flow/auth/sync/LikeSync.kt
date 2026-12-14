package io.github.aedev.flow.auth.sync

import io.github.aedev.flow.auth.account.AccountSettings
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.account.accountKey
import io.github.aedev.flow.data.local.LikedVideoInfo
import io.github.aedev.flow.data.local.LikedVideosRepository
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.innertube.YouTube
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import javax.inject.Inject
import javax.inject.Singleton
import io.github.aedev.flow.data.music.PlaylistRepository as MusicLibrary

/** The account's likes as read: [complete] when both lists were read to their end. */
internal class LikesRead(
    val likes: List<AccountLike>,
    val complete: Boolean,
    /** The ids of Liked videos' first page, newest first. */
    val top: List<String>,
)

/**
 * Brings Flow's likes in step with the account's, both ways, as [planLikeSync] lays out: likes made in YouTube's apps
 * are added to Flow, ones removed there are removed in Flow, and a rating made in Flow the account does not show yet is
 * sent again. Likes are read in full every [FULL_LIKES_READ_MS] (removals need the whole list); runs in between read
 * only the first page of each list, where new likes land. Runs only while the account page's sync switch is on.
 */
@Singleton
class LikeSync
    @Inject
    constructor(
        private val accounts: YouTubeAccounts,
        private val settings: AccountSettings,
        private val likes: LikedVideosRepository,
        private val musicLibrary: MusicLibrary,
        private val actions: YouTubeAccountActions,
        private val state: LikeSyncState,
    ) {
        private val running = Mutex()

        /** Brings likes in step; [full] reads every page now instead of when [FULL_LIKES_READ_MS] has passed. */
        suspend fun run(full: Boolean = false) {
            if (!running.tryLock()) return
            try {
                sync(full)
            } finally {
                running.unlock()
            }
        }

        private suspend fun sync(forceFull: Boolean) {
            if (!settings.mirrorActions.first()) return
            accounts.ensureRestoring()
            accounts.awaitRestored()
            val account = accounts.current?.accountKey ?: return
            val record = state.read(account)
            val now = System.currentTimeMillis()
            val full = likesReadInFull(record, now, forceFull)
            val read = read(if (full) MAX_PAGES else 1) ?: return
            val liked = likes.getAllLikedVideos().first()
            val local =
                liked.associateTo(HashMap()) { it.videoId to LocalRating.LIKED } +
                    likes.dislikedVideoIds().associateWith { LocalRating.DISLIKED }
            val plan = planLikeSync(read.likes, read.complete, read.top, local, record, now)
            apply(plan, local, now)
            songsLikedAsVideos(read.likes, liked).forEach { likes.likeVideo(it) }
            val resent = plan.resend.filter { (id, vote) -> actions.sendRating(id, vote.rating, vote.music) }
            val taken = plan.settled + resent.mapValues { it.value.atMs }
            state.write(account) { latest ->
                val pending = latest?.pending.orEmpty().filterNot { (id, vote) -> taken[id] == vote.atMs }
                LikeSyncRecord(
                    seen = plan.seen,
                    absentOnce = plan.absentOnce,
                    scanAtMs = if (read.complete) now else latest?.scanAtMs ?: 0L,
                    pending = pending,
                    top = plan.top,
                )
            }
            lastRun = LikeSyncResult(read.likes.size, read.complete, plan.like.size, plan.drop.size, resent.size, plan.resend.size)
        }

        /** What the last run did, for the debug probe. */
        internal var lastRun: LikeSyncResult? = null
            private set

        private suspend fun apply(
            plan: LikeSyncPlan,
            local: Map<String, LocalRating>,
            now: Long,
        ) {
            // The account lists its newest like first; each new one is dated a moment apart to keep that order.
            val added = plan.like.mapIndexed { index, like -> like.toLikedInfo(now - index) }
            likes.importLikes(added.filter { local[it.videoId] == null })
            added.filter { local[it.videoId] == LocalRating.DISLIKED }.forEach { likes.likeVideo(it) }
            if (plan.drop.isEmpty()) return
            val songs = likes.getLikedMusicFlow().first().mapTo(HashSet()) { it.videoId }
            plan.drop.forEach { id ->
                likes.removeLikeState(id)
                if (id in songs) musicLibrary.removeFromFavorites(id)
            }
        }

        /** Liked videos (which holds every liked song as well) and Liked music, each as far as [pages] pages. */
        private suspend fun read(pages: Int): LikesRead? =
            coroutineScope {
                val songs = async { readAll(LIKED_MUSIC_ID, pages) }
                val videos = readAll(LIKED_ID, pages) ?: return@coroutineScope null
                val music = songs.await() ?: return@coroutineScope null
                val musicIds = music.first.mapTo(HashSet()) { it.id }
                val all = (music.first + videos.first).distinctBy { it.id }
                LikesRead(
                    all.map { AccountLike(it, music = it.id in musicIds) },
                    complete = videos.second && music.second,
                    top = videos.first.take(videos.third).map { it.id },
                )
            }

        /** Every video of [playlistId] up to [maxPages] pages, and whether that was all of it; null when the first failed. */
        private suspend fun readAll(
            playlistId: String,
            maxPages: Int,
        ): Triple<List<Video>, Boolean, Int>? {
            val first = YouTube.videoPlaylistPage(playlistId).getOrNull() ?: return null
            val videos = first.videos.toMutableList()
            val firstPage = videos.size
            var next = first.continuation
            var pages = 1
            while (next != null && pages < maxPages) {
                val page = YouTube.videoPlaylistPage(playlistId, next).getOrNull() ?: return Triple(videos, false, firstPage)
                videos += page.videos
                next = page.continuation
                pages++
            }
            return Triple(videos, next == null, firstPage)
        }

        private fun AccountLike.toLikedInfo(likedAt: Long) =
            LikedVideoInfo(
                videoId = video.id,
                title = video.title,
                thumbnail = video.thumbnailUrl,
                channelName = video.channelName,
                likedAt = likedAt,
                isMusic = music,
                channelId = video.channelId.takeIf(String::isNotBlank),
                durationSeconds = video.duration,
            )

        private companion object {
            const val LIKED_ID = "LL"
            const val LIKED_MUSIC_ID = "LM"
            const val MAX_PAGES = 100
        }
    }

/** One run of [LikeSync]: what it read and what it changed. */
internal data class LikeSyncResult(
    val read: Int,
    val complete: Boolean,
    val added: Int,
    val dropped: Int,
    val resent: Int,
    val toResend: Int,
)
