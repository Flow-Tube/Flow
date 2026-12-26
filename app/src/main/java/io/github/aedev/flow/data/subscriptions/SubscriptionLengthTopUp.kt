package io.github.aedev.flow.data.subscriptions

import android.util.Log
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.innertube.pages.channel.ChannelTabKind
import io.github.aedev.flow.innertube.pages.renderer.FeedItemOwner
import io.github.aedev.flow.utils.PerformanceDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import javax.inject.Inject
import javax.inject.Singleton

/** One channel tab read that can fill lengths RSS left out. */
internal data class LengthTopUpRead(
    val owner: FeedItemOwner,
    val tab: ChannelTabKind,
)

/**
 * After a refresh, fills the lengths RSS cannot carry from each channel's own tabs, up to a page of
 * lengths per request instead of one player lookup per video (#2573). The Videos tab for uploads, the
 * Live tab only for a channel whose row without a length is a past stream. Channels with the newest missing
 * lengths go first, a channel is asked once per half hour, and what a tab cannot fill is left to the per-video
 * lookups on screen.
 */
@Singleton
class SubscriptionLengthTopUp
    @Inject
    constructor(
        private val uploads: ChannelUploadsClient,
    ) {
        private val askedAt = ConcurrentHashMap<String, Long>()

        /** Tab uploads for the channels of [rows] that still lack a length; empty when none is due. */
        suspend fun read(
            rows: List<Video>,
            now: Long = System.currentTimeMillis(),
        ): List<Video> {
            val reads = lengthTopUpReads(rows, askedAt, now, RETRY_MS).take(MAX_READS)
            if (reads.isEmpty()) return emptyList()
            reads.forEach { askedAt[it.owner.id] = now }
            val collected = ConcurrentLinkedQueue<Video>()
            var followUps = 0
            withTimeoutOrNull(DEADLINE_MS) {
                readTabs(reads, collected)
                val found = collected.filter { it.duration > 0 }.mapTo(HashSet()) { it.id }
                val liveReads = liveTabFollowUps(rows, reads, found).take(MAX_READS - reads.size)
                followUps = liveReads.size
                readTabs(liveReads, collected)
            }
            val videos = collected.filter { it.membersOnlyText == null && it.duration > 0 }.distinctBy { it.id }
            Log.d(TAG, "Length top-up: ${reads.size + followUps} tab(s) read ($followUps Live follow-ups), ${videos.size} lengths")
            return videos
        }

        private suspend fun readTabs(
            reads: List<LengthTopUpRead>,
            collected: ConcurrentLinkedQueue<Video>,
        ) = coroutineScope {
            reads.chunked(ROUND_SIZE).forEach { round ->
                round
                    .map { read ->
                        async(PerformanceDispatcher.networkIO) {
                            uploads.latest(read.owner, VIDEOS_PER_TAB, read.tab).onSuccess { collected += it }
                        }
                    }.awaitAll()
            }
        }

        private companion object {
            const val TAG = "SubsLengthTopUp"
            const val RETRY_MS = 30L * 60L * 1000L
            const val DEADLINE_MS = 20_000L
            const val ROUND_SIZE = 6
            const val VIDEOS_PER_TAB = 30

            // Three rounds; channels left over wait for the next refresh.
            const val MAX_READS = 18
        }
    }

/**
 * Which tabs to read for [rows], newest missing length first. One page reaches a channel's newest
 * [perChannel] uploads, so only a missing length among them asks for the channel; Shorts, live and
 * upcoming rows have no length to find. A channel asked within [retryMs] waits.
 */
internal fun lengthTopUpReads(
    rows: List<Video>,
    askedAt: Map<String, Long>,
    now: Long,
    retryMs: Long,
    perChannel: Int = 30,
): List<LengthTopUpRead> =
    rows
        .filter { it.channelId.startsWith("UC") && !it.isShort }
        .groupBy { it.channelId }
        .filterKeys { id -> askedAt[id]?.let { now - it >= retryMs } ?: true }
        .mapNotNull { (channelId, channelRows) ->
            val missing = channelRows.missingLengths(perChannel)
            if (missing.isEmpty()) return@mapNotNull null
            val owner = FeedItemOwner(id = channelId, name = channelRows.first().channelName)
            val tabs =
                listOfNotNull(
                    ChannelTabKind.Videos.takeIf { missing.any { !StreamedUploadDate.isMarked(it.uploadDate) } },
                    ChannelTabKind.Live.takeIf { missing.any { StreamedUploadDate.isMarked(it.uploadDate) } },
                )
            missing.first().timestamp to tabs.map { LengthTopUpRead(owner, it) }
        }.sortedByDescending { it.first }
        .flatMap { it.second }

/**
 * A past broadcast that RSS lists as an ordinary upload is on the Live tab, not the Videos tab, so a
 * channel whose Videos read left rows without a length reads its Live tab too, in the same top-up.
 */
internal fun liveTabFollowUps(
    rows: List<Video>,
    reads: List<LengthTopUpRead>,
    found: Set<String>,
    perChannel: Int = 30,
): List<LengthTopUpRead> {
    val readLive = reads.filter { it.tab == ChannelTabKind.Live }.mapTo(HashSet()) { it.owner.id }
    val byChannel = rows.filter { !it.isShort }.groupBy { it.channelId }
    return reads
        .filter { it.tab == ChannelTabKind.Videos && it.owner.id !in readLive }
        .filter { read -> byChannel[read.owner.id].orEmpty().missingLengths(perChannel).any { it.id !in found } }
        .map { it.copy(tab = ChannelTabKind.Live) }
}

private fun List<Video>.missingLengths(perChannel: Int): List<Video> =
    sortedByDescending { it.timestamp }
        .take(perChannel)
        .filter { it.duration <= 0 && !it.isLive && !it.isUpcoming }
