package io.github.aedev.flow.innertube.pages

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Test

class PlaylistSongEntryTest {
    private fun entries(tracks: String) = playlistSongEntries(Json.parseToJsonElement("""{"tracks":[$tracks]}""").jsonObject)

    @Test
    fun `a song is read by name, with an album only when one is given`() {
        val songs =
            entries(
                """{"videoId":"a","setVideoId":"1","trackName":"Intro","artistNames":["Ada","Dan"],"albumName":"First"},
                |{"videoId":"b","trackName":"Outro","artistNames":["Ada"]}
                """.trimMargin(),
            )

        assertThat(songs)
            .containsExactly(
                PlaylistSongEntry("a", "Intro", listOf("Ada", "Dan"), "First"),
                PlaylistSongEntry("b", "Outro", listOf("Ada"), null),
            ).inOrder()
    }

    @Test
    fun `a row without an id or a name is skipped`() {
        assertThat(entries("""{"trackName":"No id"},{"videoId":"c"}""")).isEmpty()
    }
}
