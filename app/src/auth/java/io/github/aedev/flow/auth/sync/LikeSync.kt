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
)

/**
 * Brings Flow's likes in step with the account's, both ways, as [planLikeSync] lays out: likes made in YouTube's apps
 * are added to Flow, ones removed there are removed in Flow, and a rating made in Flow the account does not show yet is
 * sent again. Runs only while the account page's sync switch is on.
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

        suspend fun run() {
            if (!running.tryLock()) return
            try {
                sync()
            } finally {
                running.unlock()
            }
        }

        private suspend fun sync() {
            if (!settings.mirrorActions.first()) return
            accounts.ensureRestoring()
            accounts.awaitRestored()
            val account = accounts.current?.accountKey ?: return
            val read = read() ?: return
            val local =
                likes.getAllLikedVideos().first().associateTo(HashMap()) { it.videoId to LocalRating.LIKED } +
                    likes.dislikedVideoIds().associateWith { LocalRating.DISLIKED }
            val now = System.currentTimeMillis()
            val plan = planLikeSync(read.likes, read.complete, local, state.read(account), now)
            apply(plan, local, now)
            val resent = plan.resend.filter { (id, vote) -> actions.sendRating(id, vote.rating, vote.music) }
            state.write(account) { latest ->
                val pending = latest?.pending.orEmpty().filterNot { (id, vote) -> plan.settled[id] == vote.atMs }
                LikeSyncRecord(seen = plan.seen, absentOnce = plan.absentOnce, scanAtMs = now, pending = pending)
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

        /** Liked videos (which holds every liked song as well) and Liked music, each as far as [MAX_PAGES]. */
        private suspend fun read(): LikesRead? =
            coroutineScope {
                val songs = async { readAll(LIKED_MUSIC_ID) }
                val videos = readAll(LIKED_ID) ?: return@coroutineScope null
                val music = songs.await() ?: return@coroutineScope null
                val musicIds = music.first.mapTo(HashSet()) { it.id }
                val all = (music.first + videos.first).distinctBy { it.id }
                LikesRead(all.map { AccountLike(it, music = it.id in musicIds) }, complete = videos.second && music.second)
            }

        /** Every video of [playlistId] up to [MAX_PAGES] pages, and whether that was all of it; null when the first failed. */
        private suspend fun readAll(playlistId: String): Pair<List<Video>, Boolean>? {
            val first = YouTube.videoPlaylistPage(playlistId).getOrNull() ?: return null
            val videos = first.videos.toMutableList()
            var next = first.continuation
            var pages = 1
            while (next != null && pages < MAX_PAGES) {
                val page = YouTube.videoPlaylistPage(playlistId, next).getOrNull() ?: return videos to false
                videos += page.videos
                next = page.continuation
                pages++
            }
            return videos to (next == null)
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
            const val MAX_PAGES = 30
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
