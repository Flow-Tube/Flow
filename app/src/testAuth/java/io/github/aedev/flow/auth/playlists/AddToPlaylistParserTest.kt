package io.github.aedev.flow.auth.playlists

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.account.AccountPlaylistChoice
import io.github.aedev.flow.data.account.PlaylistPrivacy
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Test

class AddToPlaylistParserTest {
    private fun option(
        id: String,
        title: String,
        privacy: String,
        contains: String,
    ) = """{"playlistAddToOptionRenderer":{"playlistId":"$id","title":{"simpleText":"$title"},
        "privacy":"$privacy","containsSelectedVideos":"$contains"}}"""

    @Test
    fun `reads every offered playlist with its privacy and whether the video is in it`() {
        val body =
            """
            {"contents":[{"addToPlaylistRenderer":{"playlists":[
              ${option("WL", "Watch later", "PRIVATE", "NONE")},
              ${option("PLroad", "Road trip", "UNLISTED", "ALL")}
            ]}}]}
            """.trimIndent()

        val choices = parseAddToPlaylist(Json.parseToJsonElement(body).jsonObject)

        assertThat(choices)
            .containsExactly(
                AccountPlaylistChoice("WL", "Watch later", PlaylistPrivacy.PRIVATE, containsVideo = false),
                AccountPlaylistChoice("PLroad", "Road trip", PlaylistPrivacy.UNLISTED, containsVideo = true),
            ).inOrder()
    }

    @Test
    fun `skips an option without an id or title`() {
        val body =
            """
            {"contents":[{"addToPlaylistRenderer":{"playlists":[
              {"playlistAddToOptionRenderer":{"title":{"simpleText":"No id"}}},
              {"playlistAddToOptionRenderer":{"playlistId":"PLx"}}
            ]}}]}
            """.trimIndent()

        assertThat(parseAddToPlaylist(Json.parseToJsonElement(body).jsonObject)).isEmpty()
    }
}
