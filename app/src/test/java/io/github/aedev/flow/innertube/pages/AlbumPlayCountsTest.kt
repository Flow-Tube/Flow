package io.github.aedev.flow.innertube.pages

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.innertube.models.SongItem
import io.github.aedev.flow.innertube.models.response.BrowseResponse
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import org.junit.Test

@OptIn(ExperimentalSerializationApi::class)
class AlbumPlayCountsTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

    private fun row(vararg columns: String): String =
        columns.joinToString(",", """{"musicResponsiveListItemRenderer":{"flexColumns":[""", "]}}") {
            """{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"$it"}]}}}"""
        }

    private fun album(vararg rows: String): BrowseResponse =
        json.decodeFromString(
            BrowseResponse.serializer(),
            """{"responseContext":{},"contents":{"twoColumnBrowseResultsRenderer":{"secondaryContents":{"sectionListRenderer":
            |{"contents":[{"musicShelfRenderer":{"contents":[${rows.joinToString(",")}]}}]}}}}}
            """.trimMargin(),
        )

    private fun song(
        id: String,
        title: String,
    ) = SongItem(id = id, title = title, artists = emptyList(), thumbnail = "")

    @Test
    fun `each song gets the count beside its title`() {
        val album = album(row("Intro", "Ada", "24M plays"), row("Outro", "Ada", "6.2M plays"))

        assertThat(AlbumPage.playCounts(album, listOf(song("a", "Intro"), song("b", "Outro"))))
            .containsExactly("a", "24M plays", "b", "6.2M plays")
    }

    @Test
    fun `a row for another song, or with no count, gives none`() {
        val album = album(row("Bonus", "Ada", "1M plays"), row("Outro", "Ada"))

        assertThat(AlbumPage.playCounts(album, listOf(song("a", "Intro"), song("b", "Outro")))).isEmpty()
    }
}
