package io.github.aedev.flow.innertube.pages

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.innertube.models.MusicResponsiveHeaderRenderer
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import org.junit.Test

@OptIn(ExperimentalSerializationApi::class)
class PlaylistDescriptionTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

    private fun header(extra: String): MusicResponsiveHeaderRenderer =
        json.decodeFromString(
            MusicResponsiveHeaderRenderer.serializer(),
            """{"buttons":[],"title":{"runs":[]},"subtitle":{"runs":[]}$extra}""",
        )

    @Test
    fun `the header's text is read whole`() {
        val header =
            header(""","description":{"musicDescriptionShelfRenderer":{"description":{"runs":[{"text":"Top "},{"text":"songs"}]}}}""")

        assertThat(header.descriptionText).isEqualTo("Top songs")
    }

    @Test
    fun `a header without a text has none`() {
        assertThat(header("").descriptionText).isNull()
    }
}
