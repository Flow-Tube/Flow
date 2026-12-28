package io.github.aedev.flow.innertube.pages

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Test

class PopularSongsTest {
    private fun row(
        id: String,
        subtitle: String,
        badge: String = "yt_fill_check_circle_24",
    ) = """{"title":"Song $id","subtitle":"$subtitle","thumbnail":{"image":{"sources":[{"url":"small"},{"url":"large"}]}},
        |"onTap":{"innertubeCommand":{"watchEndpoint":{"videoId":"$id"}}},"musicInlineBadges":[{"iconName":"$badge"}]}
        """.trimMargin()

    private fun list(vararg rows: String) =
        """{"itemSectionRenderer":{"contents":[{"elementRenderer":{"newElement":{"type":{"componentType":{"model":
        |{"musicListItemCarouselModel":{"items":[${rows.joinToString(",")}]}}}}}}}]}}
        """.trimMargin()

    private fun page(vararg lists: String): JsonObject =
        Json
            .parseToJsonElement(
                """{"contents":{"singleColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":
                |{"sectionListRenderer":{"contents":[${lists.joinToString(",")}]}}}}]}}}
                """.trimMargin(),
            ).jsonObject

    @Test
    fun `a song keeps its artists, plays, cover and explicit mark`() {
        val song = popularSongs(page(list(row("a", "The Weeknd • 3.5B plays", "yt_fill_explicit_24"))), setOf("a")).single()

        assertThat(song.title).isEqualTo("Song a")
        assertThat(song.artists.map { it.name }).containsExactly("The Weeknd")
        assertThat(song.viewCountText).isEqualTo("3.5B plays")
        assertThat(song.thumbnail).isEqualTo("large")
        assertThat(song.explicit).isTrue()
    }

    @Test
    fun `the list is the one that shares a song with the page`() {
        val response = page(list(row("live", "136 watching")), list(row("a", "Dua Lipa • 1B plays"), row("b", "Dua Lipa • 2B plays")))

        assertThat(popularSongs(response, setOf("b")).map { it.id }).containsExactly("a", "b").inOrder()
        assertThat(popularSongs(response, setOf("other"))).isEmpty()
    }

    @Test
    fun `an answer without lists is empty`() {
        assertThat(popularSongs(page(), setOf("a"))).isEmpty()
    }
}
