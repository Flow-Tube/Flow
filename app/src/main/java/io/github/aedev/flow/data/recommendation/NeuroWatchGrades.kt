/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import kotlinx.serialization.Serializable

/** The most of a video that really [played], and whether the viewer ever [chosen] it rather than the player. */
@Serializable
data class StoredGrade(
    val played: Float = 0f,
    val chosen: Boolean = true,
    val at: Long = 0L,
)

/**
 * What a history row cannot say of its video: that the viewer only marked it as watched, which fills the
 * row, or that the player started it by itself. Only those videos are noted, so that learning the interests
 * again from the history ([NeuroTitleRebuild]) teaches what the live engine was taught, and no more.
 */
internal object NeuroWatchGrades {
    const val MAX_KEPT = NeuroContentStore.MAX_WATCHED

    /** [videoId] is marked as watched with [played] of it played; one noted before keeps what is known of it. */
    fun afterMark(
        grades: Map<String, StoredGrade>,
        videoId: String,
        played: Float,
        stillPlaying: Boolean,
        now: Long,
    ): Map<String, StoredGrade> {
        if (videoId.isBlank() || videoId in grades) return grades
        // While it plays, the end of the view says who started it.
        return kept(grades + (videoId to StoredGrade(played.coerceIn(0f, 1f), chosen = played > 0f && !stillPlaying, at = now)))
    }

    /**
     * A view of [videoId] ended after [played] of it. A row the viewer made by choosing the video, now or
     * [learnedBefore], says all there is to say.
     */
    fun afterView(
        grades: Map<String, StoredGrade>,
        videoId: String,
        played: Float,
        viewerChose: Boolean,
        learnedBefore: Boolean,
        now: Long,
    ): Map<String, StoredGrade> {
        val earlier = grades[videoId]
        if (videoId.isBlank() || (earlier == null && (viewerChose || learnedBefore))) return grades
        val most = maxOf(played.coerceIn(0f, 1f), earlier?.played ?: 0f)
        return kept(grades + (videoId to StoredGrade(most, viewerChose || earlier?.chosen == true, now)))
    }

    /** [rows] as they were really watched: without the videos that were marked and never played. */
    fun applied(
        rows: List<WatchedRow>,
        grades: Map<String, StoredGrade>,
    ): List<WatchedRow> =
        rows.mapNotNull { row ->
            val grade = grades[row.video.id] ?: return@mapNotNull row
            if (grade.played <= 0f) return@mapNotNull null
            WatchedRow(
                row.video,
                positionMs = minOf(row.positionMs, (grade.played.toDouble() * row.durationMs).toLong()),
                durationMs = row.durationMs,
                viewerChose = grade.chosen,
            )
        }

    private fun kept(grades: Map<String, StoredGrade>): Map<String, StoredGrade> =
        if (grades.size <= MAX_KEPT) {
            grades
        } else {
            grades.entries
                .sortedByDescending { it.value.at }
                .take(MAX_KEPT)
                .associate { it.key to it.value }
        }
}
