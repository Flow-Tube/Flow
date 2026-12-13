package io.github.aedev.flow.innertube.pages

import io.github.aedev.flow.innertube.pages.InnerTubeJson.ARTIST
import io.github.aedev.flow.innertube.pages.InnerTubeJson.ATV
import io.github.aedev.flow.innertube.pages.InnerTubeJson.PLAYLIST
import io.github.aedev.flow.innertube.pages.InnerTubeJson.browseEndpoint
import io.github.aedev.flow.innertube.pages.InnerTubeJson.carousel
import io.github.aedev.flow.innertube.pages.InnerTubeJson.run
import io.github.aedev.flow.innertube.pages.InnerTubeJson.songRow
import io.github.aedev.flow.innertube.pages.InnerTubeJson.twoRow
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeShelvesTest {
    private val michael = run("Michael Jackson", browseEndpoint("UCmichael", ARTIST))
    private val song = songRow("s1", "Beat It", ATV, listOf(michael))

    private val page =
        InnerTubeJson
            .browse(
                listOf(
                    carousel("Song mixes", listOf(song)),
                    """{"musicShelfRenderer":{"title":{"runs":[{"text":"Trending for you"}]},"contents":[$song]}}""",
                    """{"gridRenderer":{"header":{"gridHeaderRenderer":{"title":{"runs":[{"text":"Mixed for you"}]}}},
                    |"items":[${twoRow("VLPLmix", PLAYLIST, "My Mix", listOf(run("Playlist")))}]}}
                    """.trimMargin(),
                ),
            ).contents
            ?.sectionListRenderer
            ?.contents
            .orEmpty()

    @Test
    fun `the account's own home keeps its list shelves and grids in the order they came`() {
        val sections = page.mapNotNull { it.toHomeSection(complete = true) }

        assertEquals(listOf("Song mixes", "Trending for you", "Mixed for you"), sections.map { it.title })
        assertEquals(listOf("s1"), sections[1].items.map { it.id })
        assertEquals(listOf("PLmix"), sections[2].items.map { it.id })
    }

    @Test
    fun `any other home reads its carousels only`() {
        assertEquals(emptyList<String>(), page.mapNotNull { it.toHomeSection() }.map { it.title })
        assertEquals(listOf("Song mixes"), page.mapNotNull { it.toHomeSection(chipPage = true) }.map { it.title })
    }

    @Test
    fun `a full-width shelf is read like any carousel, keeping the page around it`() {
        val immersive =
            """{"musicImmersiveCarouselShelfRenderer":{"header":{"musicImmersiveCarouselShelfBasicHeaderRenderer":
            |{"title":{"runs":[{"text":"Mixed for you"}]}}},"itemSize":"COLLECTION_STYLE_ITEM_SIZE_MEDIUM",
            |"contents":[${twoRow("VLPLmix", PLAYLIST, "My Mix", listOf(run("Playlist")))}]}}
            """.trimMargin()
        val sections =
            InnerTubeJson
                .browse(listOf(immersive, carousel("Song mixes", listOf(song))))
                .contents
                ?.sectionListRenderer
                ?.contents
                .orEmpty()
                .mapNotNull { it.toHomeSection(complete = true) }

        assertEquals(listOf("Mixed for you", "Song mixes"), sections.map { it.title })
        assertEquals(listOf("PLmix"), sections[0].items.map { it.id })
    }
}
