package io.github.aedev.flow.sync.apply

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import kotlin.random.Random

/** The keyed ledger operations must give exactly what the whole-collection ones give, for the keys they get. */
class SyncChangeLedgerKeysTest {
    private val now = 10L * TOMBSTONE_TTL_MS
    private val keys = (0 until 40).map { "k$it" }

    private fun Random.entry(): LedgerEntry =
        when (nextInt(4)) {
            0 -> LedgerEntry(hash = nextInt(3), atMs = nextLong(now))
            1 -> LedgerEntry(hash = nextInt(3), atMs = nextLong(now), record = "tpl${nextInt(3)}")
            2 -> LedgerEntry(atMs = now - TOMBSTONE_TTL_MS + nextLong(-1000, 1000), deleted = true, record = "r")
            else -> LedgerEntry(atMs = nextLong(now), deleted = true, record = "peer${nextInt(3)}", fromPeer = true)
        }

    private fun Random.ledger() = CollectionLedger(initialized = true, entries = keys.filter { nextBoolean() }.associateWith { entry() })

    private fun Random.subset() = keys.filter { nextInt(3) == 0 }.toSet()

    private fun Map<String, LedgerEntry>.on(keys: Set<String>) = filterKeys { it in keys }

    private fun Map<String, LedgerEntry>.off(keys: Set<String>) = filterKeys { it !in keys }

    @Test
    fun observing_some_keys_matches_observing_all_of_them_on_those_keys() {
        val random = Random(2497)
        repeat(2000) {
            val ledger = random.ledger()
            val current = keys.filter { random.nextBoolean() }.associateWith { random.nextInt(3) }
            val wanted = random.subset()

            val whole = ledger.observe(current, now)
            val keyed = ledger.observeKeys(current.filterKeys { it in wanted }, wanted, now)

            assertEquals(whole.entries.on(wanted), keyed.entries.on(wanted))
            assertEquals(ledger.entries.off(wanted), keyed.entries.off(wanted))
        }
    }

    @Test
    fun settling_some_keys_matches_settling_all_of_them_on_those_keys() {
        val random = Random(2498)
        repeat(2000) {
            val ledger = random.ledger()
            val current = keys.filter { random.nextBoolean() }.associateWith { random.nextInt(3) }
            val stamps = current.keys.filter { random.nextBoolean() }.associateWith { random.nextLong(now) }
            val peers =
                keys
                    .filter {
                        random.nextInt(
                            4,
                        ) == 0
                    }.associateWith { PeerTombstone(random.nextLong(now), "p${random.nextInt(3)}") }
            val wanted = random.subset()

            val whole = ledger.settle(current, stamps, peers)
            val keyed =
                ledger.settleKeys(
                    wanted,
                    current.filterKeys { it in wanted },
                    stamps.filterKeys { it in wanted },
                    peers.filterKeys { it in wanted },
                )

            assertEquals(whole.entries.on(wanted), keyed.entries.on(wanted))
            assertEquals(ledger.entries.off(wanted), keyed.entries.off(wanted))
        }
    }

    @Test
    fun a_keyed_observe_that_changes_nothing_hands_back_the_same_ledger() {
        val ledger = CollectionLedger().observe(mapOf("a" to 1, "b" to 1), nowMs = 5)

        assertSame(ledger, ledger.observeKeys(mapOf("a" to 1), setOf("a", "new"), now))
    }

    @Test
    fun the_whole_observe_and_settle_are_unchanged_on_a_fixed_case() {
        val ledger =
            CollectionLedger(
                initialized = true,
                entries =
                    mapOf(
                        "kept" to LedgerEntry(hash = 1, atMs = 7),
                        "edited" to LedgerEntry(hash = 1, atMs = 7),
                        "gone" to LedgerEntry(hash = 1, atMs = 7, record = "t"),
                        "old" to LedgerEntry(atMs = 1, deleted = true),
                    ),
            )

        val observed = ledger.observe(mapOf("kept" to 1, "edited" to 2, "new" to 1), now)

        assertEquals(
            mapOf(
                "kept" to LedgerEntry(hash = 1, atMs = 7),
                "edited" to LedgerEntry(hash = 2, atMs = now),
                "new" to LedgerEntry(hash = 1, atMs = now),
                "gone" to LedgerEntry(atMs = now, deleted = true, record = "t"),
            ),
            observed.entries,
        )
        val settled = observed.settle(mapOf("kept" to 1), mapOf("kept" to 9), mapOf("edited" to PeerTombstone(now + 1, "p")))
        assertEquals(
            mapOf(
                "kept" to LedgerEntry(hash = 1, atMs = 9),
                "gone" to LedgerEntry(atMs = now, deleted = true, record = "t"),
                "edited" to LedgerEntry(atMs = now + 1, deleted = true, record = "p", fromPeer = true),
            ),
            settled.entries,
        )
    }

    @Test
    fun the_whole_observe_and_settle_match_their_earlier_code() {
        val random = Random(2499)
        repeat(2000) {
            val ledger = if (random.nextInt(10) == 0) CollectionLedger() else random.ledger()
            val current = keys.filter { random.nextBoolean() }.associateWith { random.nextInt(3) }
            val templates = current.keys.filter { random.nextInt(4) == 0 }.associateWith { "tpl" }
            val stamps = current.keys.filter { random.nextBoolean() }.associateWith { random.nextLong(now) }
            val peers = keys.filter { random.nextInt(4) == 0 }.associateWith { PeerTombstone(random.nextLong(now), "p") }

            assertEquals(earlierObserve(ledger, current, now, templates), ledger.observe(current, now, templates).entries)
            if (ledger.initialized) {
                assertEquals(
                    earlierSettle(ledger, current, stamps, peers, templates),
                    ledger.settle(current, stamps, peers, templates).entries,
                )
            }
        }
    }

    // The ledger code before the keyed operations, kept verbatim as the reference.
    private fun earlierObserve(
        ledger: CollectionLedger,
        current: Map<String, Int>,
        nowMs: Long,
        templates: Map<String, String>,
    ): Map<String, LedgerEntry> {
        if (!ledger.initialized) return current.mapValues { (key, hash) -> LedgerEntry(hash = hash, record = templates[key]) }
        val out = HashMap<String, LedgerEntry>()
        for ((key, hash) in current) {
            val previous = ledger.entries[key]
            val atMs =
                when {
                    previous == null || previous.deleted || previous.hash != hash -> nowMs
                    else -> previous.atMs
                }
            out[key] =
                LedgerEntry(hash = hash, atMs = atMs, record = templates[key] ?: previous?.record.takeUnless { previous?.deleted == true })
        }
        val cutoff = nowMs - TOMBSTONE_TTL_MS
        for ((key, previous) in ledger.entries) {
            if (key in current) continue
            when {
                !previous.deleted -> out[key] = LedgerEntry(atMs = nowMs, deleted = true, record = previous.record)
                previous.atMs >= cutoff -> out[key] = previous
            }
        }
        return out
    }

    private fun earlierSettle(
        ledger: CollectionLedger,
        current: Map<String, Int>,
        stamps: Map<String, Long>,
        peerTombstones: Map<String, PeerTombstone>,
        templates: Map<String, String>,
    ): Map<String, LedgerEntry> {
        val out = HashMap<String, LedgerEntry>()
        for ((key, hash) in current) {
            val previous = ledger.entries[key]?.takeUnless { it.deleted }
            out[key] = LedgerEntry(hash = hash, atMs = stamps[key] ?: previous?.atMs ?: 0L, record = templates[key] ?: previous?.record)
        }
        for ((key, entry) in ledger.entries) {
            if (key !in current && entry.deleted) out[key] = entry
        }
        for ((key, tombstone) in peerTombstones) {
            if (key in current) continue
            val mine = out[key]
            if (mine == null || !mine.deleted || mine.atMs < tombstone.atMs) {
                out[key] = LedgerEntry(atMs = tombstone.atMs, deleted = true, record = tombstone.record, fromPeer = true)
            }
        }
        return out
    }
}
