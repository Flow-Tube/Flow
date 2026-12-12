package io.github.aedev.flow.ui.screens.home

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.recommendation.LiveTier
import org.junit.Test

/** A Home card is counted once as seen and once as opened, and an open only after it was seen. */
class HomeSeenCardsTest {
    private val lanes = mapOf("sub" to FeedSource.SUBS, "search" to FeedSource.DISCOVERY, "related" to FeedSource.RELATED)

    @Test
    fun `a card is first seen once and a card with no lane never`() {
        val cards = HomeSeenCards()
        assertThat(cards.firstSeen(listOf("sub", "search", "cached"), lanes::get))
            .containsExactly("sub" to FeedSource.SUBS, "search" to FeedSource.DISCOVERY)
            .inOrder()
        assertThat(cards.firstSeen(listOf("sub", "related"), lanes::get)).containsExactly("related" to FeedSource.RELATED)
    }

    @Test
    fun `a card that had no lane yet is seen once its lane is known`() {
        val cards = HomeSeenCards()
        assertThat(cards.firstSeen(listOf("sub")) { null }).isEmpty()
        assertThat(cards.firstSeen(listOf("sub"), lanes::get)).containsExactly("sub" to FeedSource.SUBS)
    }

    @Test
    fun `an open counts once and only for a card that was seen`() {
        val cards = HomeSeenCards()
        assertThat(cards.firstOpen("sub")).isFalse()
        cards.firstSeen(listOf("sub"), lanes::get)
        assertThat(cards.firstOpen("sub")).isTrue()
        assertThat(cards.firstOpen("sub")).isFalse()
    }

    @Test
    fun `an open is counted under the tier the card was seen under and under none when it had none`() {
        val cards = HomeSeenCards()
        cards.firstSeen(listOf("sub", "search"), lanes::get)
        cards.keepTiers(mapOf("sub" to LiveTier.PASSED))
        assertThat(cards.tierOf("sub")).isEqualTo(LiveTier.PASSED)
        assertThat(cards.tierOf("search")).isNull()
    }
}
