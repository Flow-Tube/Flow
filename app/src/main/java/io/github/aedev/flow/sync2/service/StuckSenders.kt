package io.github.aedev.flow.sync2.service

private const val SYNCS_BEFORE_SHOWN = 3

/**
 * The devices whose log this one stops reading at the same discarded object, sync after sync (#2789). One sync is
 * not enough to say so: a key or a roster entry that arrives later can make the object readable.
 */
internal class StuckSenders {
    private val stuck = HashMap<String, Pair<Long, Int>>()

    /** Counts one sync's [discarded] objects, by sender, and returns the senders stuck long enough to show. */
    @Synchronized
    fun note(discarded: Map<String, Long>): Set<String> {
        stuck.keys.retainAll(discarded.keys)
        discarded.forEach { (did, seq) ->
            val (at, times) = stuck[did] ?: (seq to 0)
            stuck[did] = seq to if (at == seq) times + 1 else 1
        }
        return stuck.filterValues { (_, times) -> times >= SYNCS_BEFORE_SHOWN }.keys.toSet()
    }
}
