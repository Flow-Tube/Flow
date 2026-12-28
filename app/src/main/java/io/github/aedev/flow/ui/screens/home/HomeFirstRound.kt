package io.github.aedev.flow.ui.screens.home

/**
 * How much of Home's first round runs at once. Every search page and watch response is held twice
 * while it parses (the text and its tree), so a small heap fetches fewer of each and runs the
 * related lane after the searches rather than beside them (#2204). [discoveryRound] is how many of
 * wave 2's searches are asked together.
 */
internal data class HomeFirstRound(
    val queryCount: Int,
    val relatedSeeds: Int,
    val lanesTogether: Boolean,
    val discoveryRound: Int,
) {
    /**
     * The seeds the first load asks. The page waits for the first [relatedSeeds] lists to answer; on a
     * roomy heap two more are asked beside them, so more of the viewer's interests reach the page, and
     * what those bring is added below the cards on screen. A small heap keeps [relatedSeeds].
     */
    val seedsAsked: Int
        get() = if (lanesTogether) relatedSeeds + SECOND_ROUND_SEEDS else relatedSeeds

    companion object {
        private const val SECOND_ROUND_SEEDS = 2

        fun forHeap(isSmallHeap: Boolean): HomeFirstRound =
            if (isSmallHeap) {
                HomeFirstRound(queryCount = 2, relatedSeeds = 2, lanesTogether = false, discoveryRound = 2)
            } else {
                HomeFirstRound(queryCount = 3, relatedSeeds = 4, lanesTogether = true, discoveryRound = 4)
            }
    }
}
