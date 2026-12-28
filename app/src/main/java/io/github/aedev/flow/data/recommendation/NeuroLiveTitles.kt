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

/**
 * Following live interests, used only while title reading is switched on in Diagnostics: keeps what each
 * played title is about in [NeuroContentStore], and tells Home which candidates and searches are on
 * a subject the viewer has moved on from ([NeuroLiveInterests]).
 */
internal class NeuroLiveTitles(
    tokenizer: NeuroTokenizer,
    private val contentStore: NeuroContentStore,
    private val vectors: NeuroTitleVectors = NeuroTitleVectors(),
) {
    private val reader by lazy { NeuroTitleReader(tokenizer) }
    private var builtAt = -1
    private var built = NeuroLiveInterests(emptyList())
    private var down = NeuroTurnedDown.NONE

    /** What the viewer's opens allow; nothing is held back until Home has set it. */
    @Volatile
    var strength = LiveStrength.NONE
    private val byTitle =
        object : LinkedHashMap<String, FloatArray>(CACHE_SIZE, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FloatArray>?): Boolean = size > CACHE_SIZE
        }

    /** Reads the title table now, ahead of the first title ([NeuroTitleVectors.readAhead]). */
    fun readTableAhead(): Boolean = vectors.readAhead()

    /** What [title] is about: the vector of its subject as the title rules read it, or of the whole title. */
    @Synchronized
    fun vectorOf(title: String): FloatArray? {
        byTitle[title]?.let { return it.takeIf { vector -> vector.isNotEmpty() } }
        val vector = vectors.vector(reader.read(title).phrase.ifEmpty { title })
        byTitle[title] = vector ?: UNREADABLE
        return vector
    }

    /** Notes that [video] was played at [now]. */
    fun played(
        video: Video,
        now: Long,
    ) {
        val vector = vectorOf(video.title) ?: return
        contentStore.putPlay(video.id, NeuroTitleVectors.pack(vector), now)
    }

    /** Takes the plays from before the switch was turned on out of the watch [history]. */
    fun backfill(history: List<LiveTitlePlay>) {
        val found =
            history
                .mapNotNull { play ->
                    vectorOf(play.title)?.let { play.videoId to NeuroContentStore.StoredPlay(NeuroTitleVectors.pack(it), play.at) }
                }.toMap()
        contentStore.addPlays(found)
        Log.d(TAG, "Live plays filled from the watch history: ${found.size} of ${history.size} rows")
    }

    /** Reads the kept videos again by their titles in the watch [history], after the table that read them changed. */
    fun reread(history: List<LiveTitlePlay>) {
        contentStore.replaceTitles(history.associate { it.videoId to vectorOf(it.title)?.let(NeuroTitleVectors::pack) })
        Log.d(TAG, "Kept titles read again with the new table from ${history.size} rows")
    }

    /** Notes that the viewer turned [video] down at [now]. */
    fun turnedDown(
        video: Video,
        now: Long,
    ) {
        val vector = vectorOf(video.title) ?: return
        contentStore.putTurnedDown(video.id, NeuroTitleVectors.pack(vector), now)
    }

    @Synchronized
    fun interests(): NeuroLiveInterests {
        refresh()
        return built
    }

    @Synchronized
    private fun turnedDown(): NeuroTurnedDown {
        refresh()
        return down
    }

    private fun refresh() {
        val revision = contentStore.revision
        if (revision == builtAt) return
        val kept = contentStore.playsKept().mapNotNull { play -> NeuroTitleVectors.unpack(play.v)?.let { LivePlay(it, play.at) } }
        built = NeuroLiveInterests(kept.take(NeuroLiveInterests.MAX_PLAYS))
        down = NeuroTurnedDown(contentStore.turnedDown().mapNotNull { NeuroTitleVectors.unpack(it.v) }, kept.map { it.vector })
        builtAt = revision
    }

    /** [videos] apart by live interest; the ones like a title the viewer turned down go with the passed ones, last. */
    fun split(videos: List<Video>): LiveSplit<Video> {
        val down = turnedDown()
        val held = if (down.isEmpty) emptySet() else videos.filterTo(HashSet()) { video -> vectorOf(video.title)?.let(down::holds) == true }
        val split = interests().split(if (held.isEmpty()) videos else videos.filterNot(held::contains), strength) { vectorOf(it.title) }
        return if (held.isEmpty()) split else LiveSplit(split.live, split.passed + held, split.nearest, split.weak, split.pull)
    }

    /** The tier of each of [videos] whose title can be read; none until there are enough plays to judge by. */
    fun tiersOf(videos: List<Video>): Map<String, LiveTier> {
        val interests = interests()
        if (!interests.ready) return emptyMap()
        return videos.mapNotNull { video -> vectorOf(video.title)?.let { video.id to interests.tier(interests.liveness(it)) } }.toMap()
    }

    /** [queries] with the ones on a live subject first, each group in its own order. */
    fun liveFirst(queries: List<String>): List<String> {
        val interests = interests()
        if (!interests.ready) return queries
        val allowed = strength
        val (live, passed) = queries.partition { interests.isLive(vectors.vector(it), allowed) }
        return live + passed
    }

    private companion object {
        const val TAG = "FlowNeuroEngine"
        const val CACHE_SIZE = 2_000
        val UNREADABLE = FloatArray(0)
    }
}
