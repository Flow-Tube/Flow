package io.github.aedev.flow.data.shorts.feed

/**
 * How the viewer takes the reels of each related chain. Three skips in a row end a chain for the
 * session; a reel that is not skipped starts the count again.
 */
internal class ShortsChainRuns {
    private val seedOfReel = HashMap<String, String>()
    private val skipsInARow = HashMap<String, Int>()
    private val skippedReels = HashSet<String>()
    private val ended = HashSet<String>()

    @Synchronized
    fun served(
        reelId: String,
        seedId: String,
    ) {
        seedOfReel[reelId] = seedId
    }

    /** The seed of the chain this skip has just ended, or null. */
    @Synchronized
    fun left(
        reelId: String,
        skipped: Boolean,
    ): String? {
        val seedId = seedOfReel[reelId] ?: return null
        if (!skipped) {
            skipsInARow.remove(seedId)
            return null
        }
        // Swiping back and forth over one reel is one skip.
        if (seedId in ended || !skippedReels.add(reelId)) return null
        val run = skipsInARow.merge(seedId, 1, Int::plus) ?: 1
        return seedId.takeIf { run >= SKIPS_THAT_END_A_CHAIN && ended.add(it) }
    }

    @Synchronized
    fun hasEnded(seedId: String): Boolean = seedId in ended

    /** The viewer asked for more like [seedId] by hand. */
    @Synchronized
    fun reopen(seedId: String) {
        ended.remove(seedId)
        skipsInARow.remove(seedId)
    }

    @Synchronized
    fun reelsOf(seedId: String): Set<String> = seedOfReel.filterValues { it == seedId }.keys.toSet()

    private companion object {
        const val SKIPS_THAT_END_A_CHAIN = 3
    }
}
