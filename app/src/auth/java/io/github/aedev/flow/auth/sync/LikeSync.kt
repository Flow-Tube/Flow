package io.github.aedev.flow.auth.sync

import android.os.SystemClock
import io.github.aedev.flow.auth.account.AccountSettings
import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.account.accountKey
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.data.account.VideoRating
import io.github.aedev.flow.data.local.LikedVideoInfo
import io.github.aedev.flow.data.local.LikedVideosRepository
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.models.YouTubeClient
import io.github.aedev.flow.innertube.pages.VideoPlaylistPage
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton
import io.github.aedev.flow.data.music.PlaylistRepository as MusicLibrary

/** The account's likes as read: [complete] when both lists were read to their end. */
internal class LikesRead(
    val likes: List<AccountLike>,
    val complete: Boolean,
    /** The ids of Liked videos' first page, newest first. */
    val top: List<String>,
    /** The ids of Liked music's first page, newest first. */
    val topSongs: List<String>,
)

/**
 * Brings Flow's likes in step with the account's, both ways, as [planLikeSync] lays out: likes made in YouTube's apps
 * are added to Flow, ones removed there are removed in Flow, and a rating made in Flow the account does not show yet is
 * sent again. [run] reads the first page of each list, where new likes land; [runFullWhenDue] reads them in full every
 * [FULL_LIKES_READ_MS], which takes minutes on a long list. Runs only while the account page's sync switch is on.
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

        suspend fun runFullWhenDue() {
            val account = accounts.current?.accountKey ?: return
            if (likesReadInFull(state.read(account), System.currentTimeMillis())) run(full = true)
        }

        @Volatile private var lastRunMs = 0L

        /** Reads the first pages again on a return to Flow after [RETURN_EVERY_MS]. */
        suspend fun runWhenDue() {
            if (lastRunMs != 0L && SystemClock.elapsedRealtime() - lastRunMs >= RETURN_EVERY_MS) run()
        }

        /** Brings likes in step from the first pages, or with [full] from every page. */
        suspend fun run(full: Boolean = false) {
            if (!running.tryLock()) return
            try {
                lastRunMs = SystemClock.elapsedRealtime()
                sync(full)
            } finally {
                running.unlock()
            }
        }

        private suspend fun sync(full: Boolean) {
            if (!settings.mirrorActions.first()) return
            accounts.ensureRestoring()
            accounts.awaitRestored()
            val account = accounts.current?.accountKey ?: return
            val read = read(if (full) MAX_PAGES else 1) ?: return
            // Read after the lists, so a vote made while they loaded counts.
            val record = state.read(account)
            val now = System.currentTimeMillis()
            val liked = likes.getAllLikedVideos().first()
            val local =
                liked.associateTo(HashMap()) { it.videoId to LocalRating.LIKED } +
                    likes.dislikedVideoIds().associateWith { LocalRating.DISLIKED }
            val asked = if (read.complete) emptySet() else record?.absentOnce.orEmpty()
            val first = planLikeSync(read.likes, read.complete, read.top, local, record, now)
            val songs = if (read.complete) emptySet() else songsToAsk(read.likes, read.topSongs, local, record, first)
            val songAnswers = songs.take(LIKE_QUESTIONS_MAX).associateWith { asksLiked(it) }
            val plan = confirmed(first, record, asked).dropping(songAnswers.filterValues { it == false }.keys)
            val unanswered = songs.filterTo(HashSet()) { songAnswers[it] == null }
            val fixOrder = read.complete && record?.ordered != true
            val dates = likeDates(read.likes, liked.associate { it.videoId to it.likedAt }, now, fixOrder)
            apply(plan, local, dates)
            likes.restoreLikes(likeCorrections(read.likes, liked, dates))
            val resent = plan.resend.filter { (id, vote) -> actions.sendRating(id, vote.rating, vote.music) }
            val taken = plan.settled + resent.mapValues { it.value.atMs }
            state.write(account) { latest ->
                val pending = latest?.pending.orEmpty().filterNot { (id, vote) -> taken[id] == vote.atMs }
                val sentNow = resent.filterValues { it.rating == VideoRating.LIKE }.keys
                LikeSyncRecord(
                    seen = plan.seen + sentNow + (latest?.seen.orEmpty() - record?.seen.orEmpty()),
                    absentOnce = plan.absentOnce,
                    scanAtMs = if (read.complete) now else latest?.scanAtMs ?: 0L,
                    pending = pending,
                    top = plan.top,
                    topSongs = withMissing(read.topSongs, record?.topSongs.orEmpty(), unanswered),
                    ordered = latest?.ordered == true || fixOrder,
                    disliked = latest?.disliked.orEmpty(),
                )
            }
            lastRun = LikeSyncResult(read.likes.size, read.complete, plan.like.size, plan.drop.size, resent.size, plan.resend.size)
        }

        /**
         * The next read can be minutes away, or hours after a full one, so the few likes newly missing are asked about one
         * by one. When many are gone at once a few of them are asked about first, as YouTube may have sent a short or empty
         * list.
         */
        private suspend fun confirmed(
            plan: LikeSyncPlan,
            record: LikeSyncRecord?,
            asked: Set<String>,
        ): LikeSyncPlan {
            val leaving = plan.absentOnce + plan.drop
            if (leaving.size > LIKE_QUESTIONS_MAX) {
                val newest = record?.top.orEmpty().filter { it in leaving }
                val sample = (newest + leaving).distinct().take(LIKE_QUESTIONS_MAX)
                return if (lossIsReal(sample.map { asksLiked(it) })) plan else plan.keeping(leaving)
            }
            val missing = plan.absentOnce - asked
            val gone = missing.filterTo(HashSet()) { asksLiked(it) == false }
            return plan.dropping(gone)
        }

        private suspend fun asksLiked(videoId: String): Boolean? {
            val fields = buildJsonObject { put("videoId", videoId) }
            val answer = accounts.call("next", fields, CallPurpose.PERSONAL, YouTubeClient.WEB_REMIX, YouTubeAccounts.MUSIC_HOST)
            return (answer as? SignedResult.Ok)?.body?.let(::accountLikes)
        }

        /** What the last run did, for the debug probe. */
        internal var lastRun: LikeSyncResult? = null
            private set

        private suspend fun apply(
            plan: LikeSyncPlan,
            local: Map<String, LocalRating>,
            dates: Map<String, Long>,
        ) {
            val added = plan.like.map { it.toLikedInfo(dates.getValue(it.video.id)) }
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
                    topSongs = music.first.take(music.third).map { it.id },
                )
            }

        /** Every video of [playlistId] up to [maxPages] pages, and whether that was all of it; null when the first failed or could not be read. */
        private suspend fun readAll(
            playlistId: String,
            maxPages: Int,
        ): Triple<List<Video>, Boolean, Int>? {
            val first = YouTube.videoPlaylistPage(playlistId).getOrNull()?.takeIf { it.isLikeList() } ?: return null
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
            const val RETURN_EVERY_MS = 2 * 60_000L
        }
    }

/** Whether YouTube sent a list of likes, an empty one included, and not a page without one or one Flow can't read. */
internal fun VideoPlaylistPage.isLikeList(): Boolean = !isUnreadable && (title != null || videos.isNotEmpty())

/** One run of [LikeSync]: what it read and what it changed. */
internal data class LikeSyncResult(
    val read: Int,
    val complete: Boolean,
    val added: Int,
    val dropped: Int,
    val resent: Int,
    val toResend: Int,
)
