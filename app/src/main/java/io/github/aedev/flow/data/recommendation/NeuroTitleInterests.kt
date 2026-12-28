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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/** Learns a brain aside from the live one: from a start, the viewer's picks and history rows, keyed by a lexicon. */
internal typealias LearnAside = suspend (start: UserBrain, picks: Set<String>, rows: List<WatchedRow>, lexicon: SubjectLexicon) -> UserBrain

/**
 * Puts a brain in the live one's place under the brain lock. The second argument is given the live
 * brain and answers with the one to adopt, or null to leave everything as it is.
 */
internal typealias AdoptBrain = suspend (lexicon: SubjectLexicon, next: suspend (current: UserBrain) -> UserBrain?) -> Unit

/**
 * Keeps the interests in step with the title-reading switch ([NeuroTitleRebuild]). The content
 * store's [NeuroContentStore.watchedReadAt] says which interests the live brain holds: 0 for the
 * ones learned as videos were watched, else the moment they were learned again from the history.
 */
internal class NeuroTitleInterests(
    private val storage: NeuroStorage,
    private val contentStore: NeuroContentStore,
) {
    private val busy = AtomicBoolean(false)

    // A history that cannot be rebuilt from is not read again on every Home load.
    @Volatile
    private var declined = false

    suspend fun sync(
        wanted: Boolean,
        history: suspend () -> List<WatchedRow>,
        subjects: NeuroSubjects,
        live: suspend () -> UserBrain,
        learnAside: LearnAside,
        adopt: AdoptBrain,
        words: (String) -> List<String> = { emptyList() },
        channel: (String) -> String = { "" },
        stillInHistory: suspend (Set<String>) -> Int = { it.size },
    ) {
        val rebuilt = contentStore.watchedReadAt != 0L
        if (wanted == rebuilt || (wanted && declined)) return
        if (!busy.compareAndSet(false, true)) return
        rebuilding.value = true
        try {
            val rows = NeuroWatchGrades.applied(NeuroTitleRebuild.withTags(history(), contentStore.watchedById()), contentStore.grades)
            if (wanted) {
                rebuild(rows, subjects, words, channel, live, learnAside, adopt, stillInHistory)
            } else {
                restore(rows, learnAside, adopt)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "The interests could not be brought in line with title reading", e)
        } finally {
            busy.set(false)
            rebuilding.value = false
        }
    }

    private suspend fun rebuild(
        rows: List<WatchedRow>,
        subjects: NeuroSubjects,
        words: (String) -> List<String>,
        channel: (String) -> String,
        live: suspend () -> UserBrain,
        learnAside: LearnAside,
        adopt: AdoptBrain,
        stillInHistory: suspend (Set<String>) -> Int,
    ) {
        if (NeuroTitleRebuild.watchedCount(rows) < NeuroTitleRebuild.MIN_WATCHED) {
            declined = true
            return
        }
        val before = live()
        val learnedFrom = before.watchHistoryMap.keys
        if (stillInHistory(learnedFrom) < learnedFrom.size * NeuroTitleRebuild.MIN_STILL_IN_HISTORY) {
            declined = true
            Log.i(TAG, "Interests kept as they are: the history no longer holds most of what they were learned from")
            return
        }
        val now = System.currentTimeMillis()
        val reading = withContext(Dispatchers.Default) { NeuroTitleRebuild.read(rows, subjects, now, channel, words) }
        val learned =
            withContext(
                Dispatchers.Default,
            ) { learnAside(NeuroTitleRebuild.emptied(before), before.preferredTopics, rows, reading.lexicon) }
        // All or nothing: a swap cut short would leave the subjects of one brain with the other.
        withContext(NonCancellable) {
            adopt(reading.lexicon) { current ->
                // A copy still there holds interests from before an earlier rebuild; these are not the ones to go back to.
                if (!storage.hasCopyBeforeTitles() && !storage.keepCopyBeforeTitles(current)) return@adopt null
                contentStore.replaceWatched(reading.watched, now)
                NeuroTitleRebuild.rebuilt(current, learned)
            }
        }
        Log.i(TAG, "Interests learned again from ${rows.size} history rows: ${reading.lexicon.interests.size} subjects")
    }

    private suspend fun restore(
        rows: List<WatchedRow>,
        learnAside: LearnAside,
        adopt: AdoptBrain,
    ) {
        val since = contentStore.watchedReadAt
        val kept = storage.copyBeforeTitles()
        // What was watched while title reading was on is taught to the interests that come back.
        val learned =
            kept?.let {
                withContext(Dispatchers.Default) {
                    learnAside(
                        it,
                        emptySet(),
                        rows.filter { row ->
                            row.video.timestamp > since
                        },
                        SubjectLexicon.EMPTY,
                    )
                }
            }
        withContext(NonCancellable) {
            adopt(SubjectLexicon.EMPTY) { current ->
                contentStore.replaceWatched(emptyMap(), 0L)
                if (learned == null) current else NeuroTitleRebuild.carrying(current, learned)
            }
            storage.deleteCopyBeforeTitles()
        }
        Log.i(TAG, if (kept == null) "No interests from before title reading were kept" else "Interests from before title reading are back")
    }

    companion object {
        private const val TAG = "FlowNeuroEngine"

        /** True while the interests are being learned again or put back. */
        val rebuilding = MutableStateFlow(false)
    }
}
