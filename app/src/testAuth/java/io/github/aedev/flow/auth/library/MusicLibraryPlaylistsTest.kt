package io.github.aedev.flow.auth.library

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test

class MusicLibraryPlaylistsTest {
    private fun item(
        browseId: String,
        title: String,
        subtitle: String,
    ) = """{"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"$title"}]},"subtitle":{"runs":[$subtitle]},
        "navigationEndpoint":{"browseEndpoint":{"browseId":"$browseId"}},
        "thumbnailRenderer":{"musicThumbnailRenderer":{"thumbnail":{"thumbnails":[{"url":"small"},{"url":"large"}]}}}}}"""

    @Test
    fun `reads own and saved playlists and leaves out Liked music`() {
        val body =
            """
            {"contents":{"singleColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
              {"gridRenderer":{"items":[
                ${item("VLLM", "Liked music", """{"text":"Auto playlist"}""")},
                ${item("VLPLmine", "Road trip", """{"text":"Playlist"},{"text":" • "},{"text":"12 songs"}""")},
                ${item(
                "VLPLtheirs",
                "Top hits",
                """{"text":"Playlist"},{"text":" • "},{"text":"Label","navigationEndpoint":{"browseEndpoint":{"browseId":"UClabel"}}}""",
            )}
              ]}}
            ]}}}}]}}}
            """.trimIndent()

        val playlists = parseMusicLibraryPlaylists(Json.parseToJsonElement(body))

        assertThat(playlists.map { it.playlist.id to it.isOwn }).containsExactly("PLmine" to true, "PLtheirs" to false).inOrder()
        assertThat(playlists.first().playlist.videoCount).isEqualTo(12)
        assertThat(playlists.first().playlist.thumbnailUrl).isEqualTo("large")
    }
}
