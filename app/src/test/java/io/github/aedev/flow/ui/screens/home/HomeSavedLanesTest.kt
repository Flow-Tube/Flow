package io.github.aedev.flow.ui.screens.home

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.HomeFeedCacheRepository
import org.junit.Test

/** The saved feed keeps the lane of each card, so cards shown from it at launch are still counted. */
class HomeSavedLanesTest {
    private val origins =
        mapOf(
            "sub" to HomeCardOrigin.subscription,
            "related" to HomeCardOrigin.related("a seed"),
            "search" to HomeCardOrigin.search("a search"),
            "memory" to HomeCardOrigin.channelMemory,
            "neighbour" to HomeCardOrigin.neighbour("two channels"),
        )

    @Test
    fun `the lane names are the ones the saved feed already uses`() {
        val laneOf = origins.laneNames()
        assertThat(laneOf("sub")).isEqualTo(HomeFeedCacheRepository.SOURCE_SUBS)
        assertThat(laneOf("related")).isEqualTo(HomeFeedCacheRepository.SOURCE_RELATED)
        assertThat(laneOf("search")).isEqualTo(HomeFeedCacheRepository.SOURCE_DISCOVERY)
        assertThat(laneOf("memory")).isNull()
        assertThat(laneOf("neighbour")).isNull()
        assertThat(laneOf("unknown")).isNull()
    }

    @Test
    fun `a saved lane comes back as the same lane without the seed or search`() {
        val laneOf = origins.laneNames()
        val saved = origins.keys.associateWith { laneOf(it) ?: HomeFeedCacheRepository.SOURCE_LAST_FEED }
        val back = originsOfLanes(saved)
        assertThat(back.keys).containsExactly("sub", "related", "search")
        assertThat(back.mapValues { it.value.lane() }).isEqualTo(origins.filterKeys { it in back }.mapValues { it.value.lane() })
        assertThat(back.values.map { it.detail }.distinct()).containsExactly(null)
    }

    @Test
    fun `a feed saved before lanes were kept gives no origins back`() {
        assertThat(originsOfLanes(mapOf("old" to HomeFeedCacheRepository.SOURCE_LAST_FEED))).isEmpty()
    }
}
