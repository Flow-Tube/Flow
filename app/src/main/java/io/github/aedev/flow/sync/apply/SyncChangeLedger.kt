package io.github.aedev.flow.sync.apply

import kotlinx.serialization.Serializable

/** How long a deletion keeps being announced, matching the subscription and desktop tombstones. */
const val TOMBSTONE_TTL_MS: Long = 365L * 24 * 60 * 60 * 1000

/**
 * What one record looked like at the last sync: a [hash] of the fields an edit can change and the
 * time it last changed here ([atMs]). A [deleted] entry is a tombstone still to be announced;
 * [record] holds the canonical JSON to send for it (verbatim when [fromPeer]), and for a live
 * playlist the template a later tombstone is built from.
 */
@Serializable
data class LedgerEntry(
    val hash: Int = 0,
    val atMs: Long = 0,
    val deleted: Boolean = false,
    val record: String? = null,
    val fromPeer: Boolean = false,
)

/** A deletion that arrived from a peer, kept so it reaches devices that never talked to that peer. */
data class PeerTombstone(
    val atMs: Long,
    val record: String,
)

/**
 * The last-synced state of one collection. Most of the app's stores keep neither an edit time nor
 * any trace of what was removed, so both are recovered by diffing the current records against
 * this: a changed hash means an edit since the last sync, a key that disappeared means a deletion.
 * Without it, every edit was stamped with the time of the sync (always beating the peer) and every
 * deletion was simply undone by the peer's copy.
 */
@Serializable
data class CollectionLedger(
    val initialized: Boolean = false,
    val entries: Map<String, LedgerEntry> = emptyMap(),
) {
    /** The stamp to send for a live record: when it last changed here. */
    fun stampOf(key: String): Long = entries[key]?.takeUnless { it.deleted }?.atMs ?: 0L

    fun tombstones(): Map<String, LedgerEntry> = entries.filterValues { it.deleted }

    /**
     * Fold the current records ([current]: key → content hash) into the ledger. The first run has
     * nothing to diff against, so every record gets stamp 0: an edit or deletion a peer made since
     * then wins over it, the same rule the desktop applies to records it has no edit time for.
     */
    fun observe(
        current: Map<String, Int>,
        nowMs: Long,
        templates: Map<String, String> = emptyMap(),
    ): CollectionLedger {
        if (!initialized) {
            return CollectionLedger(
                initialized = true,
                entries = current.mapValues { (key, hash) -> LedgerEntry(hash = hash, record = templates[key]) },
            )
        }
        val out = HashMap<String, LedgerEntry>(current.size + entries.size)
        val cutoff = nowMs - TOMBSTONE_TTL_MS
        for ((key, hash) in current) out[key] = observed(hash, entries[key], nowMs, cutoff, templates[key])!!
        for ((key, previous) in entries) {
            if (key in current) continue
            observed(null, previous, nowMs, cutoff, null)?.let { out[key] = it }
        }
        return CollectionLedger(initialized = true, entries = out)
    }

    /**
     * [observe] for [keys] only, with [current] holding those of them that exist; every other entry
     * stays as it is. For [keys] the result is exactly [observe]'s, so a sync can diff the records it
     * received without reading the whole collection. Needs an [initialized] ledger: the first run
     * stamps every record, which only a whole read can do.
     */
    fun observeKeys(
        current: Map<String, Int>,
        keys: Set<String>,
        nowMs: Long,
    ): CollectionLedger {
        check(initialized) { "observeKeys needs an initialized ledger" }
        val cutoff = nowMs - TOMBSTONE_TTL_MS
        return withKeys(keys + current.keys) { key -> observed(current[key], entries[key], nowMs, cutoff, null) }
    }

    /**
     * Adopt the state a merge just wrote. Live records take the stamp of the version that won
     * ([stamps]), so the next export re-sends that stamp instead of a stale one; deletions this
     * device or a peer made stay as tombstones until they expire.
     */
    fun settle(
        current: Map<String, Int>,
        stamps: Map<String, Long>,
        peerTombstones: Map<String, PeerTombstone>,
        templates: Map<String, String> = emptyMap(),
    ): CollectionLedger {
        val out = HashMap<String, LedgerEntry>(current.size + entries.size)
        for (key in current.keys + entries.keys + peerTombstones.keys) {
            settled(key, current, stamps, peerTombstones, templates)?.let { out[key] = it }
        }
        return CollectionLedger(initialized = true, entries = out)
    }

    /** [settle] for [keys] only: for them the result is exactly [settle]'s, and every other entry stays as it is. */
    fun settleKeys(
        keys: Set<String>,
        current: Map<String, Int>,
        stamps: Map<String, Long>,
        peerTombstones: Map<String, PeerTombstone>,
    ): CollectionLedger =
        withKeys(keys + current.keys + peerTombstones.keys) { key ->
            settled(key, current, stamps, peerTombstones, emptyMap())
        }.let { if (it.initialized) it else it.copy(initialized = true) }

    /** What [observe] makes of one record: [hash] when it exists now, null when it doesn't. */
    private fun observed(
        hash: Int?,
        previous: LedgerEntry?,
        nowMs: Long,
        cutoff: Long,
        template: String?,
    ): LedgerEntry? =
        when {
            hash != null -> {
                val atMs = if (previous == null || previous.deleted || previous.hash != hash) nowMs else previous.atMs
                LedgerEntry(hash = hash, atMs = atMs, record = template ?: previous?.liveRecord())
            }

            previous == null -> {
                null
            }

            !previous.deleted -> {
                LedgerEntry(atMs = nowMs, deleted = true, record = previous.record)
            }

            previous.atMs >= cutoff -> {
                previous
            }

            else -> {
                null
            }
        }

    /** What [settle] makes of one key. */
    private fun settled(
        key: String,
        current: Map<String, Int>,
        stamps: Map<String, Long>,
        peerTombstones: Map<String, PeerTombstone>,
        templates: Map<String, String>,
    ): LedgerEntry? {
        val previous = entries[key]
        current[key]?.let { hash ->
            val live = previous?.takeUnless { it.deleted }
            return LedgerEntry(
                hash = hash,
                atMs = stamps[key] ?: live?.atMs ?: 0L,
                record = templates[key] ?: live?.record,
            )
        }
        val mine = previous?.takeIf { it.deleted }
        val tombstone = peerTombstones[key] ?: return mine
        return if (mine == null || mine.atMs < tombstone.atMs) {
            LedgerEntry(atMs = tombstone.atMs, deleted = true, record = tombstone.record, fromPeer = true)
        } else {
            mine
        }
    }

    /** This ledger with [keys] set to what [entry] gives (null removes one); itself when none of them changes, so nothing is rewritten. */
    private inline fun withKeys(
        keys: Set<String>,
        entry: (String) -> LedgerEntry?,
    ): CollectionLedger {
        var out: HashMap<String, LedgerEntry>? = null
        for (key in keys) {
            val next = entry(key)
            if (next == entries[key]) continue
            val changed = out ?: HashMap(entries).also { out = it }
            if (next == null) changed.remove(key) else changed[key] = next
        }
        return out?.let { CollectionLedger(initialized = true, entries = it) } ?: this
    }

    private fun LedgerEntry.liveRecord(): String? = record.takeUnless { deleted }
}
