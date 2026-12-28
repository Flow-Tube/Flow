package io.github.aedev.flow.innertube.pages

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.innertube.models.response.BrowseResponse
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import org.junit.Test

@OptIn(ExperimentalSerializationApi::class)
class AlbumSongsContinuationTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

    private fun page(items: String): BrowseResponse =
        json.decodeFromString(
            BrowseResponse.serializer(),
            """{"responseContext":{},"onResponseReceivedActions":[{"appendContinuationItemsAction":{"continuationItems":[$items]}}]}""",
        )

    private val song = InnerTubeJson.songRow("s1", "Allegro", InnerTubeJson.ATV, listOf(InnerTubeJson.run("Quartet")))

    @Test
    fun `a full page names the next one in its last row`() {
        val next = """{"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"page3"}}}}"""

        assertThat(AlbumPage.songsContinuation(page("$song,$next"))).isEqualTo("page3")
    }

    @Test
    fun `the last page names none`() {
        assertThat(AlbumPage.songsContinuation(page(song))).isNull()
    }
}
