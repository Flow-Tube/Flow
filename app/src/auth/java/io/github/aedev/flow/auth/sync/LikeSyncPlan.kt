package io.github.aedev.flow.auth.sync

import io.github.aedev.flow.data.account.VideoRating
import io.github.aedev.flow.data.local.LikedVideoInfo
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.innertube.pages.objectOrNull
import io.github.aedev.flow.innertube.pages.stringOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** A rating Flow sent to the account that no read has shown yet; [atMs] is when it was made. */
@Serializable
internal data class PendingVote(
    val rating: VideoRating,
    val music: Boolean,
    val atMs: Long,
)

/** What the last read of the account's likes found, and the ratings Flow made that it has not shown yet. */
@Serializable
internal data class LikeSyncRecord(
    val seen: Set<String> = emptySet(),
    val absentOnce: Set<String> = emptySet(),
    /** When the account's likes were last read in full. */
    val scanAtMs: Long = 0L,
    val pending: Map<String, PendingVote> = emptyMap(),
    /** The first page of Liked videos as last read, newest first. */
    val top: List<String> = emptyList(),
    /** The first page of Liked music as last read, newest first: a song can sit far down in Liked videos. */
    val topSongs: List<String> = emptyList(),
    /** Flow's likes were put in the account's order once; ones imported before that were all dated when they came in. */
    val ordered: Boolean = false,
    /** Videos the account is known to dislike; YouTube lists them nowhere, so each was seen on its own watch page or sent. */
    val disliked: Set<String> = emptySet(),
)

/** One of the account's likes: a song when it is in Liked music. */
internal class AccountLike(
    val video: Video,
    val music: Boolean,
)

/** Flow's own rating of a video. */
internal enum class LocalRating {
    LIKED,
    DISLIKED,
}

internal class LikeSyncPlan(
    /** Liked on the account and not in Flow: liked in Flow too. */
    val like: List<AccountLike>,
    /** Liked in Flow, gone from the account two reads in a row: no longer liked in Flow. */
    val drop: Set<String>,
    /** Ratings Flow made that the account still does not show: sent again. */
    val resend: Map<String, PendingVote>,
    /** Pending ratings settled, by the time each was made, so a newer one made meanwhile stays. */
    val settled: Map<String, Long>,
    val seen: Set<String>,
    val absentOnce: Set<String>,
    /** The first page to remember, with likes missing once kept where they were, so the next read can confirm them. */
    val top: List<String>,
) {
    /** This plan with [ids] left as they are, when the read that missed them can't be believed. */
    fun keeping(ids: Set<String>) = LikeSyncPlan(like, drop - ids, resend, settled, seen + ids, absentOnce - ids, top)

    /** This plan with [gone], likes YouTube itself said are no longer there, dropped now. */
    fun dropping(gone: Set<String>) =
        LikeSyncPlan(like, drop + gone, resend, settled, seen - gone, absentOnce - gone, top.filterNot { it in gone })
}

/**
 * Brings Flow's likes in step with a read of the account's: [account] as read, [complete] when every page arrived,
 * [local] Flow's own ratings, [record] the last read (null the first time).
 *
 * - A like the account has is added to Flow, unless Flow made a rating of that video the account does not show yet:
 *   then Flow's is the newer choice, and it is sent again.
 * - A like Flow holds that the account had at the last read and has no longer is dropped once two reads agree (complete
 *   reads, or first pages that show it gone, see [goneFromTop]), so one short answer never takes a like away. Likes the
 *   account never had stay: they were made in Flow.
 * - A rating is pending only until YouTube takes it; one whose send failed is settled once a read shows it (a like
 *   listed; a removal or dislike gone from a complete read), and given up after [PENDING_MAX_MS].
 */
internal fun planLikeSync(
    account: List<AccountLike>,
    complete: Boolean,
    top: List<String>,
    local: Map<String, LocalRating>,
    record: LikeSyncRecord?,
    nowMs: Long,
): LikeSyncPlan {
    val onAccount = account.mapTo(HashSet()) { it.video.id }
    val (live, expired) =
        record
            ?.pending
            .orEmpty()
            .entries
            .partition { nowMs - it.value.atMs < PENDING_MAX_MS }
    val settled = expired.associateTo(HashMap()) { it.key to it.value.atMs }
    val resend = HashMap<String, PendingVote>()
    live.forEach { (id, vote) ->
        val shown = if (vote.rating == VideoRating.LIKE) id in onAccount else complete && id !in onAccount
        when {
            shown -> settled[id] = vote.atMs
            vote.rating == VideoRating.LIKE || id in onAccount -> resend[id] = vote
        }
    }
    val waiting = live.mapTo(HashSet()) { it.key } - settled.keys
    val like = account.filter { it.video.id !in waiting && local[it.video.id] != LocalRating.LIKED }.distinctBy { it.video.id }
    val seenBefore = record?.seen.orEmpty()
    val gone = if (complete) null else goneFromTop(record?.top.orEmpty(), top.toHashSet(), onAccount)
    val absent =
        if (record == null) {
            emptySet()
        } else {
            local
                .filter { (id, rating) ->
                    rating == LocalRating.LIKED && id !in waiting && id in seenBefore && id !in onAccount && (gone == null || id in gone)
                }.keys
        }
    val drop = absent.filterTo(HashSet()) { it in record?.absentOnce.orEmpty() }
    val stillAbsent = if (complete) emptySet() else record?.absentOnce.orEmpty().filterTo(HashSet()) { it !in onAccount && it !in drop }
    return LikeSyncPlan(
        like = like,
        drop = drop,
        resend = resend,
        settled = settled,
        // A like missing once is still counted as seen, so the next read can confirm it is gone.
        seen = (if (complete) onAccount else seenBefore + onAccount) + (absent - drop),
        absentOnce = stillAbsent + (absent - drop),
        top = withMissing(top, record?.top.orEmpty(), stillAbsent + (absent - drop)),
    )
}

internal const val PENDING_MAX_MS = 7 * 24 * 60 * 60_000L

/** Likes are read in full at most this often; in between only their first pages, where new likes land. */
internal const val FULL_LIKES_READ_MS = 6 * 60 * 60_000L

/** Whether the account's likes are due a full read: none yet or none that set the order, or [FULL_LIKES_READ_MS] has passed. */
internal fun likesReadInFull(
    record: LikeSyncRecord?,
    nowMs: Long,
): Boolean = record == null || !record.ordered || nowMs - record.scanAtMs >= FULL_LIKES_READ_MS

/**
 * The likes of the last first page [before] that are gone from the account, judged from a first page only: a like
 * pushed down by newer ones takes every like below it down too, so one missing while a like that sat below it is still
 * on the new first page [now] was taken away.
 */
internal fun goneFromTop(
    before: List<String>,
    now: Set<String>,
    onAccount: Set<String>,
): Set<String> {
    val lastKept = before.indexOfLast { it in now }
    return before.take(lastKept.coerceAtLeast(0)).filterTo(HashSet()) { it !in onAccount }
}

/**
 * Songs Flow has as liked that are gone from Liked music's first page, judged as [goneFromTop] does. They may still sit in
 * Liked videos below what a short read reaches, so each is dropped only once YouTube itself says it is no longer liked.
 */
internal fun songsToAsk(
    account: List<AccountLike>,
    topSongs: List<String>,
    local: Map<String, LocalRating>,
    record: LikeSyncRecord?,
    plan: LikeSyncPlan,
): Set<String> {
    val onAccount = account.mapTo(HashSet()) { it.video.id }
    return goneFromTop(record?.topSongs.orEmpty(), topSongs.toHashSet(), onAccount)
        .filterTo(HashSet()) {
            local[it] == LocalRating.LIKED && it !in record?.pending.orEmpty() && it !in plan.drop &&
                it !in plan.absentOnce
        }
}

/** Whether many likes gone at once really are gone, from what YouTube says about a few of them: true, false, or null for no answer. */
internal fun lossIsReal(answers: List<Boolean?>): Boolean = false in answers && true !in answers

/** [now] with each of [missing] put back where it sat in [before]: just ahead of the first like below it still listed. */
internal fun withMissing(
    now: List<String>,
    before: List<String>,
    missing: Set<String>,
): List<String> {
    if (missing.isEmpty()) return now
    val result = now.toMutableList()
    before.forEachIndexed { index, id ->
        if (id !in missing || id in result) return@forEachIndexed
        val below = before.drop(index + 1).firstOrNull { it in result } ?: return@forEachIndexed
        result.add(result.indexOf(below), id)
    }
    return result
}

/**
 * When each like of [account] counts as made, so Flow's lists, which sort by date, keep the account's order: YouTube
 * gives the order but no dates. Songs follow Liked music and the rest Liked videos, as Flow lists them apart. A like
 * Flow lacks ([likedAt] has no date for it) goes between its neighbours; with [fixOrder] one Flow holds that is dated
 * newer than the like above it is moved down to it as well.
 */
internal fun likeDates(
    account: List<AccountLike>,
    likedAt: Map<String, Long>,
    nowMs: Long,
    fixOrder: Boolean,
): Map<String, Long> {
    val (songs, videos) = account.partition { it.music }
    return datesInOrder(songs.map { it.video.id }, likedAt, nowMs, fixOrder) +
        datesInOrder(videos.map { it.video.id }, likedAt, nowMs, fixOrder)
}

private fun datesInOrder(
    newestFirst: List<String>,
    likedAt: Map<String, Long>,
    nowMs: Long,
    fixOrder: Boolean,
): Map<String, Long> {
    val below = LongArray(newestFirst.size)
    var older = Long.MIN_VALUE
    for (index in newestFirst.indices.reversed()) {
        below[index] = older
        likedAt[newestFirst[index]]?.let { older = it }
    }
    var newer = nowMs + 1
    return newestFirst.withIndex().associate { (index, id) ->
        val own = likedAt[id]
        val date =
            when {
                fixOrder -> minOf(own ?: Long.MAX_VALUE, newer - 1)
                own != null -> own
                below[index] == Long.MIN_VALUE -> newer - 1
                else -> maxOf(newer - 1, below[index] + 1)
            }
        newer = minOf(newer, date)
        id to date
    }
}

/**
 * [liked], Flow's own likes, that a read of the account's puts right: dated as [dates] says, and turned into a song like
 * when YouTube Music lists it among the liked songs, or Flow's Liked music would miss it.
 */
internal fun likeCorrections(
    account: List<AccountLike>,
    liked: List<LikedVideoInfo>,
    dates: Map<String, Long>,
): List<LikedVideoInfo> {
    val songs = account.filter { it.music }.mapTo(HashSet()) { it.video.id }
    return liked.mapNotNull { like ->
        like
            .copy(isMusic = like.isMusic || like.videoId in songs, likedAt = dates[like.videoId] ?: like.likedAt)
            .takeIf { it != like }
    }
}

/**
 * After YouTube took the [rating] of [videoId] made at [atMs]. A like counts as seen on the account from then on, on top of
 * its list, so one removed in YouTube's apps before any read listed it is still missed.
 */
internal fun LikeSyncRecord?.afterSent(
    videoId: String,
    rating: VideoRating,
    atMs: Long,
): LikeSyncRecord {
    val current = this ?: LikeSyncRecord()
    val liked = rating == VideoRating.LIKE
    val top = current.top - videoId
    return current.copy(
        pending = current.pending.filterNot { (id, vote) -> id == videoId && vote.atMs == atMs },
        seen = if (liked) current.seen + videoId else current.seen - videoId,
        absentOnce = current.absentOnce - videoId,
        top = if (liked) listOf(videoId) + top else top,
        topSongs = if (liked) current.topSongs else current.topSongs - videoId,
    )
}

/** How many likes gone from one read are asked about one by one; of more than that, this many are asked to check the read. */
internal const val LIKE_QUESTIONS_MAX = 10

/** Whether the account likes the video a YouTube Music `next` answer is for; null when it does not say. */
internal fun accountLikes(body: JsonObject): Boolean? {
    fun statuses(node: JsonElement): Sequence<String?> =
        when (node) {
            is JsonObject -> {
                val own = node["likeButtonRenderer"].objectOrNull()?.get("likeStatus").stringOrNull()
                sequenceOf(own) + node.values.asSequence().flatMap(::statuses)
            }

            is JsonArray -> {
                node.asSequence().flatMap(::statuses)
            }

            else -> {
                emptySequence()
            }
        }
    return statuses(body["playerOverlays"] ?: return null).firstNotNullOfOrNull { it }?.let { it == "LIKE" }
}
