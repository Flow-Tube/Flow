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

import io.github.aedev.flow.data.local.VideoHistoryEntry
import io.github.aedev.flow.data.model.Video

/** One regular video of the watch history: [video] carries when it was played, and the row how far playback got. */
internal class WatchedRow(
    val video: Video,
    val positionMs: Long,
    val durationMs: Long,
    /** False for a video the player started by itself ([NeuroWatchGrades]). */
    val viewerChose: Boolean = true,
) {
    val share: Float get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}

/**
 * Learns the viewer's interests again from their watch history (#907). Turning title reading on
 * reads the subjects of the watched titles, replays the history into an empty brain that keys
 * titles by those subjects, and puts that brain in the place of the one learned so far, so
 * interests are subjects ("Claude Code") and what the old brain held of words nobody watched is
 * gone. The old brain is kept, and turning title reading off brings it back with whatever was
 * watched in between.
 */
internal object NeuroTitleRebuild {
    /** With fewer watched videos the history says too little to replace what was learned. */
    const val MIN_WATCHED = 40

    /**
     * Below this share of the learned videos the history was cleared or never kept, and interests
     * learned again from it would forget most of what the viewer likes.
     */
    const val MIN_STILL_IN_HISTORY = 0.5

    private const val MAX_TAGS = 12
    private const val MAX_TAG_CHARS = 40

    // The line the player draws between a watch, a skip and a bounce that says nothing (WatchSessionTracker).
    private const val WATCHED_SHARE = 0.20f
    private const val MIN_SKIP_POSITION_MS = 10_000L

    class Reading(
        val watched: Map<String, NeuroContentStore.StoredWatch>,
        val lexicon: SubjectLexicon,
    )

    /** As many rows as the content store keeps watched videos for. */
    const val HISTORY_ROWS = NeuroContentStore.MAX_WATCHED

    /** The regular videos of [history] the app itself played, as rows to learn from. */
    fun rows(history: List<VideoHistoryEntry>): List<WatchedRow> =
        history
            .filter { !it.isShort && !it.isMusic && !it.isLocal && it.duration > 0L && it.videoId.isNotBlank() && it.title.isNotBlank() }
            // Earlier builds saved device files without the local flag.
            .filterNot { NeuroPlaceholders.isDeviceFile(it.videoId) }
            .map { entry ->
                WatchedRow(
                    Video(
                        id = entry.videoId,
                        title = entry.title,
                        channelName = entry.channelName,
                        channelId = entry.channelId,
                        thumbnailUrl = entry.thumbnailUrl,
                        duration = (entry.duration / 1000L).toInt(),
                        viewCount = 0L,
                        uploadDate = "",
                        timestamp = entry.timestamp,
                    ),
                    positionMs = entry.position,
                    durationMs = entry.duration,
                )
            }

    /** How many of [rows] were watched, not sampled. */
    fun watchedCount(rows: List<WatchedRow>): Int = rows.count { it.share >= WATCHED_SHARE }

    /**
     * [words] gives a title's other keys and [channel] the key of a channel's name; a row's tags
     * are the ones its video carries ([withTags]).
     */
    fun read(
        rows: List<WatchedRow>,
        subjects: NeuroSubjects,
        now: Long,
        channel: (String) -> String = { "" },
        words: (String) -> List<String> = { emptyList() },
    ): Reading {
        val watched = LinkedHashMap<String, NeuroContentStore.StoredWatch>()
        rows.forEach { row ->
            val keys = subjects.keysOf(row.video.title)
            val others = words(row.video.title)
            if (keys.isNotEmpty() || others.isNotEmpty()) {
                watched[row.video.id] =
                    NeuroContentStore.StoredWatch(
                        keys,
                        row.share,
                        row.video.timestamp,
                        others,
                        keptTags(row.video.tags),
                        channel(row.video.channelName),
                    )
            }
        }
        return Reading(watched, NeuroSubjects.lexicon(watched.values, now))
    }

    /** [rows] with the creator tags [stored] kept for their videos: a history row holds none of its own. */
    fun withTags(
        rows: List<WatchedRow>,
        stored: Map<String, NeuroContentStore.StoredWatch>,
    ): List<WatchedRow> =
        rows.map { row ->
            val tags = stored[row.video.id]?.tags.orEmpty()
            if (tags.isEmpty() ||
                row.video.tags.isNotEmpty()
            ) {
                row
            } else {
                WatchedRow(row.video.copy(tags = tags), row.positionMs, row.durationMs)
            }
        }

    /** The creator tags of a video as they are kept with its watch: the first [MAX_TAGS], none longer than [MAX_TAG_CHARS]. */
    fun keptTags(tags: List<String>): List<String> =
        tags
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && it.length <= MAX_TAG_CHARS }
            .distinct()
            .take(MAX_TAGS)
            .toList()

    /** Plays [rows] to [engine] in the order they were watched, each as the open and the watch or skip it was. */
    suspend fun replay(
        engine: FlowNeuroEngine,
        rows: List<WatchedRow>,
    ) {
        rows.sortedBy { it.video.timestamp }.forEach { row ->
            engine.learningAt = row.video.timestamp
            if (row.viewerChose) engine.onVideoInteraction(row.video, InteractionType.CLICK)
            when {
                row.share >= WATCHED_SHARE -> {
                    engine.onVideoInteraction(row.video, InteractionType.WATCHED, row.share, row.viewerChose)
                }

                row.durationMs > 0L && row.positionMs >= MIN_SKIP_POSITION_MS -> {
                    engine.onVideoInteraction(row.video, InteractionType.SKIPPED, row.share, row.viewerChose)
                }
            }
        }
        engine.learningAt = null
    }

    /**
     * [learned] with everything of [live] that is not learned from watching: what the viewer picked,
     * blocked, hid and turned down, the channels kept in memory, what Home has shown and searched,
     * the Shorts taste (Shorts are not replayed), how often each word was met and the language the
     * keys are written in.
     */
    fun carrying(
        live: UserBrain,
        learned: UserBrain,
    ): UserBrain =
        learned.copy(
            blockedTopics = live.blockedTopics,
            blockedChannels = live.blockedChannels,
            preferredTopics = live.preferredTopics,
            hasCompletedOnboarding = live.hasCompletedOnboarding,
            suppressedVideoIds = live.suppressedVideoIds,
            suppressedChannels = live.suppressedChannels,
            rejectionPatterns = live.rejectionPatterns,
            cooledSubjects = live.cooledSubjects,
            forgottenTopics = live.forgottenTopics,
            channelMemory = live.channelMemory,
            watchHistoryMap = live.watchHistoryMap,
            seenShortsHistory = live.seenShortsHistory,
            shortsVector = live.shortsVector,
            recentShortsSeeds = live.recentShortsSeeds,
            feedHistory = live.feedHistory,
            recentQueryTokens = live.recentQueryTokens,
            recentRelatedSeeds = live.recentRelatedSeeds,
            staleQueries = live.staleQueries,
            // The replayed videos were counted when they were watched; counting them again would double them.
            idfWordFrequency = live.idfWordFrequency,
            idfTotalDocuments = live.idfTotalDocuments,
            languageProfile = live.languageProfile,
            languageVotes = live.languageVotes,
            keyLanguage = live.keyLanguage,
            schemaVersion = live.schemaVersion,
        )

    /**
     * [learned] in [live]'s place after a rebuild ([carrying]), with the creator-tag links [live]
     * held: the history holds no tags, and a link only ever joins two interests that are both there.
     */
    fun rebuilt(
        live: UserBrain,
        learned: UserBrain,
    ): UserBrain {
        val links = HashMap(live.tagAffinities)
        learned.tagAffinities.forEach { (pair, weight) -> links.merge(pair, weight, ::maxOf) }
        return carrying(live, learned).copy(tagAffinities = links)
    }

    /** The brain a rebuild starts from: [live] with nothing learned, but the word counts and spellings titles taught. */
    fun emptied(live: UserBrain): UserBrain =
        carrying(
            live,
            UserBrain(
                idfWordFrequency = live.idfWordFrequency,
                idfTotalDocuments = live.idfTotalDocuments,
                displayForms = live.displayForms,
            ),
        ).copy(preferredTopics = emptySet(), hasCompletedOnboarding = false)
}
