/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 *
 * This recommendation algorithm (FlowNeuroEngine) is the intellectual property
 * of the Flow project. Any use of this code in other projects must
 * explicitly credit "Flow Android Client" and link back to the original repository.
 */

package io.github.aedev.flow.data.recommendation

import android.util.Log
import io.github.aedev.flow.data.model.Video
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.cancellation.CancellationException

/**
 * The video lengths one viewer watches, learned from their own plays (#907). A video shorter than
 * nearly all of them fits less, and so does one longer than the videos nearly all of their watched
 * time went to; every length in between fits fully. One preferred length could not say this: it
 * held a two-minute clip and a two-hour talk equally far from a viewer who watches the second and
 * never the first.
 */
internal class NeuroLengthBand private constructor(
    private val lengths: IntArray,
    private val watchedFrom: LongArray,
) {
    /** One play of a regular video: how long the video is and how much of it was watched. */
    data class Play(
        val lengthSeconds: Int,
        val watchedSeconds: Int,
    ) {
        val counts get() = lengthSeconds > MIN_LENGTH_SECONDS && watchedSeconds >= MIN_WATCHED_SECONDS
    }

    val learned get() = lengths.size >= MIN_PLAYS

    /** How well a video of [seconds] fits, 0 to 1; null while too few plays are counted to say. */
    fun fit(seconds: Int): Double? {
        if (!learned) return null
        if (seconds <= 0) return 1.0
        val noLonger = firstOver(seconds).toDouble() / lengths.size
        val watchedInLonger = watchedFrom[firstFrom(seconds)].toDouble() / watchedFrom[0]
        return minOf(1.0, noLonger / EDGE, watchedInLonger / EDGE)
    }

    /** [fit] of [video]; a Short is judged by the Shorts taste, and a live or unknown length fits. */
    fun fitOf(video: Video): Double? = if (video.isShort) null else fit(video.duration)

    /** True for a length the viewer all but never watches: one play in twenty is that short, or that share of their time that long. */
    fun isRare(video: Video): Boolean = fitOf(video)?.let { it < RARE_FIT } == true

    /** The shortest and the longest watched length that fit fully, in seconds; null when none does. */
    fun edges(): Pair<Int, Int>? {
        val short = lengths.firstOrNull { fit(it) == 1.0 } ?: return null
        return short to lengths.last { fit(it) == 1.0 }
    }

    private fun firstOver(seconds: Int) = lengths.search { it <= seconds }

    private fun firstFrom(seconds: Int) = lengths.search { it < seconds }

    private inline fun IntArray.search(before: (Int) -> Boolean): Int {
        var low = 0
        var high = size
        while (low < high) {
            val middle = (low + high) ushr 1
            if (before(this[middle])) low = middle + 1 else high = middle
        }
        return low
    }

    companion object {
        /** Fewer counted plays than this say too little about a viewer; set on one viewer's history. */
        const val MIN_PLAYS = 30

        /** A length fits fully once this share of the viewer's plays, or of their watched time, lies beyond it. */
        const val EDGE = 0.10

        const val RARE_FIT = 0.5

        /** A video this short is a Short in all but name, and a play this brief was a look, not a watch. */
        const val MIN_LENGTH_SECONDS = 60
        const val MIN_WATCHED_SECONDS = 60

        /** One stream left running for a day must not speak for every long video. */
        const val MAX_WATCHED_SECONDS = 7_200

        const val HISTORY_ROWS = 800

        val NONE = NeuroLengthBand(IntArray(0), LongArray(1))

        fun of(plays: List<Play>): NeuroLengthBand {
            val counted = plays.filter { it.counts }.sortedBy { it.lengthSeconds }
            val watchedFrom = LongArray(counted.size + 1)
            for (i in counted.indices.reversed()) {
                val play = counted[i]
                watchedFrom[i] = watchedFrom[i + 1] + minOf(play.watchedSeconds, play.lengthSeconds, MAX_WATCHED_SECONDS)
            }
            return NeuroLengthBand(IntArray(counted.size) { counted[it].lengthSeconds }, watchedFrom)
        }
    }
}

/**
 * Keeps a [NeuroLengthBand] in step with the watch history: read the first time it is asked for
 * and again once [REREAD_AFTER_PLAYS] more videos were played, never per feed load.
 */
internal class NeuroLengthBandSource {
    @Volatile
    var band = NeuroLengthBand.NONE
        private set

    private val unread = AtomicInteger(REREAD_AFTER_PLAYS)

    fun played() {
        unread.incrementAndGet()
    }

    suspend fun sync(recent: suspend () -> List<NeuroLengthBand.Play>) {
        val waiting = unread.get()
        if (waiting < REREAD_AFTER_PLAYS || !unread.compareAndSet(waiting, 0)) return
        try {
            val plays = recent()
            band = NeuroLengthBand.of(plays)
            Log.d(
                TAG,
                "Watched lengths read from ${plays.size} history rows: ${plays.count { it.counts }} counted, fit fully ${band.edges()}",
            )
        } catch (e: CancellationException) {
            unread.addAndGet(waiting)
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "The watched lengths could not be read from the watch history", e)
        }
    }

    private companion object {
        const val TAG = "NeuroLengthBand"
        const val REREAD_AFTER_PLAYS = 20
    }
}
