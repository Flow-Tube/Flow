package io.github.aedev.flow.data.local

import io.github.aedev.flow.data.local.dao.WatchProgress
import io.github.aedev.flow.data.local.dao.WatchProgressFingerprint
import io.github.aedev.flow.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton

/** Which history rows a write touched; [All] when it may have touched any of them. */
sealed interface HistoryChange {
    data class Rows(
        val videoIds: Set<String>,
    ) : HistoryChange

    data object All : HistoryChange
}

/**
 * Every history row's progress by video id, shared by the cards, Home and the Subscriptions filters.
 *
 * The table is read once when the first reader subscribes. After that a write through [ViewHistory]
 * re-reads only the rows it touched, so a playback save every 10 s costs one row instead of the
 * whole history. Bulk writes (import, clear, restore) reload everything. Writers that bypass
 * [ViewHistory], such as a sync merge, are caught by comparing [WatchProgressFingerprint] sums after
 * the table settles, and a mismatch reloads. That comparison reads the whole table, so [StrangerChecks]
 * keeps it away from the writes this store was told about.
 *
 * Lazy: nothing is read until a reader subscribes, and the rows are dropped
 * [STOP_TIMEOUT_MS] after the last reader leaves.
 */
@Singleton
class WatchProgressStore
    @Inject
    constructor(
        private val viewHistory: ViewHistory,
        @ApplicationScope scope: CoroutineScope,
    ) {
        /** Rows held in memory right now, for memory breadcrumbs; 0 while no one reads the store. */
        @Volatile
        var heldRows: Int = 0
            private set

        val entries: Flow<Map<String, WatchProgress>> =
            observeRows()
                .flowOn(Dispatchers.IO)
                .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)
                .filterNotNull()

        /** Rows for YouTube videos only, as watched checks read them: no music, no device files. Filtered once for every reader. */
        val videoProgress: Flow<List<WatchProgress>> =
            entries
                .map { rows -> rows.values.filter { !it.isMusic && !it.isLocal } }
                .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)
                .filterNotNull()

        @OptIn(FlowPreview::class)
        private fun observeRows(): Flow<Map<String, WatchProgress>?> =
            flow {
                val table = WatchProgressTable()
                val checks = StrangerChecks(MAX_UNCHECKED_MS)
                try {
                    table.reload(viewHistory)
                    heldRows = table.size
                    emit(table.snapshot())
                    merge(
                        viewHistory.changes.map { TableSignal.Announced(it) },
                        viewHistory.invalidations().debounce(SETTLE_MS).map { TableSignal.Settled },
                        viewHistory.invalidations().debounce(MAX_UNCHECKED_MS).map { TableSignal.Quiet },
                    ).collect { signal ->
                        val changed =
                            when (signal) {
                                is TableSignal.Announced -> {
                                    checks.onAnnounced(signal.change)
                                    table.applyChange(signal.change, viewHistory)
                                }

                                TableSignal.Settled -> {
                                    checks.onSettled() && table.applyChange(null, viewHistory)
                                }

                                TableSignal.Quiet -> {
                                    checks.onQuiet() && table.applyChange(null, viewHistory)
                                }
                            }
                        if (changed) {
                            heldRows = table.size
                            emit(table.snapshot())
                        }
                    }
                } finally {
                    heldRows = 0
                }
            }

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L

            /** Lets an announced write's own delta land before the table is checked for strangers. */
            const val SETTLE_MS = 500L

            /** The longest a check for strangers is put off while the only writes seen are announced ones. */
            const val MAX_UNCHECKED_MS = 60_000L
        }
    }

private sealed interface TableSignal {
    data class Announced(
        val change: HistoryChange,
    ) : TableSignal

    /** The table has been still for a moment after a write. */
    data object Settled : TableSignal

    /** The table has been still for the longest a check may be put off. */
    data object Quiet : TableSignal
}

/**
 * Decides when the rows in memory are compared with the database to catch a write nobody announced.
 *
 * The comparison sums four columns over the whole table. It used to run after every write, so each
 * ten-second playback save paid for a scan of the entire history even though the save had been announced
 * and applied already. A write that settles right after an announced one is taken to be that one. A
 * stranger landing in the same half second would be missed, so a check is still made once [maxUncheckedMs]
 * of such writes have gone by, and once more when the table goes quiet. Any other write is checked at once.
 */
internal class StrangerChecks(
    private val maxUncheckedMs: Long,
    private val nowMs: () -> Long = { System.nanoTime() / NANOS_PER_MS },
) {
    private var announced = false
    private var uncheckedSinceMs: Long? = null

    fun onAnnounced(change: HistoryChange) {
        // A bulk change reloads every row, which is more than a check would do.
        if (change == HistoryChange.All) uncheckedSinceMs = null else announced = true
    }

    /** The table settled after a write. Whether to compare it with the database now. */
    fun onSettled(): Boolean {
        val explained = announced
        announced = false
        if (!explained) return checked()
        val now = nowMs()
        val since = uncheckedSinceMs ?: now.also { uncheckedSinceMs = it }
        return now - since >= maxUncheckedMs && checked()
    }

    /** No write for [maxUncheckedMs]. Whether a check was put off and is still owed. */
    fun onQuiet(): Boolean = uncheckedSinceMs != null && checked()

    private fun checked(): Boolean {
        uncheckedSinceMs = null
        return true
    }

    private companion object {
        const val NANOS_PER_MS = 1_000_000L
    }
}

/**
 * The store's rows and how each change moves them. Not thread-safe: one collector owns it.
 *
 * The map handed out by [snapshot] is the table itself and is never written again: a change builds a
 * new map. Keeping a private working copy beside the one readers hold doubled the rows in memory (#2684).
 */
internal class WatchProgressTable {
    private var rows: Map<String, WatchProgress> = emptyMap()

    val size: Int get() = rows.size

    /** Reads every row again a page at a time; the first copy of a repeated row wins. */
    suspend fun reload(history: ViewHistory) {
        val fresh = HashMap<String, WatchProgress>()
        history.forEachProgressPage { page -> page.forEach { fresh.putIfAbsent(it.videoId, it) } }
        rows = fresh
    }

    /** Applies [change], or checks for unannounced writes when it is null. Returns whether any row changed. */
    suspend fun applyChange(
        change: HistoryChange?,
        history: ViewHistory,
    ): Boolean =
        when (change) {
            is HistoryChange.Rows -> {
                applyRows(change.videoIds, history.readProgressRows(change.videoIds))
            }

            HistoryChange.All -> {
                reload(history)
                true
            }

            null -> {
                if (fingerprint() == history.progressFingerprint()) {
                    false
                } else {
                    reload(history)
                    true
                }
            }
        }

    /** [found] holds the current rows for [videoIds]; an id missing from it was deleted. */
    fun applyRows(
        videoIds: Set<String>,
        found: List<WatchProgress>,
    ): Boolean {
        val byId = found.associateBy { it.videoId }
        val changed = videoIds.filter { id -> rows[id] != byId[id] }
        if (changed.isEmpty()) return false
        val next = HashMap(rows)
        for (id in changed) {
            val row = byId[id]
            if (row == null) next.remove(id) else next[id] = row
        }
        rows = next
        return true
    }

    fun fingerprint(): WatchProgressFingerprint {
        var position = 0L
        var duration = 0L
        var timestamp = 0L
        var flags = 0L
        for (row in rows.values) {
            position += row.position
            duration += row.duration
            timestamp += row.timestamp
            flags += row.isMusic.bit() + 2 * row.isLocal.bit() + 4 * row.isShort.bit()
        }
        return WatchProgressFingerprint(rows.size.toLong(), position, duration, timestamp, flags)
    }

    fun snapshot(): Map<String, WatchProgress> = rows

    private fun Boolean.bit(): Long = if (this) 1L else 0L
}
