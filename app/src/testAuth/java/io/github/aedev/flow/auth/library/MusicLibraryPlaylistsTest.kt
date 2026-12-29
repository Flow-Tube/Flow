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

    @Test
    fun `reads saved albums with the playlist id that unsaves them`() {
        val album =
            """{"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"Blue"}]},"subtitle":{"runs":[{"text":"Album"}]},
            "navigationEndpoint":{"browseEndpoint":{"browseId":"MPREb_blue"}},
            "thumbnailRenderer":{"musicThumbnailRenderer":{"thumbnail":{"thumbnails":[{"url":"small"},{"url":"large"}]}}},
            "thumbnailOverlay":{"musicItemThumbnailOverlayRenderer":{"content":{"musicPlayButtonRenderer":{"playNavigationEndpoint":
            {"watchPlaylistEndpoint":{"playlistId":"OLAK5uy_blue"}}}}}}}}"""
        val body = """{"contents":{"gridRenderer":{"items":[$album, ${item("VLPLmine", "Road trip", """{"text":"Playlist"}""")}]}}}"""

        val albums = parseMusicLibraryAlbums(Json.parseToJsonElement(body))

        assertThat(albums).containsExactly(LibraryAlbum("MPREb_blue", "OLAK5uy_blue", "Blue", "large"))
        assertThat(
            albums
                .single()
                .asLibraryPlaylist()
                .playlist.id,
        ).isEqualTo("MPREb_blue")
    }

    @Test
    fun `podcasts are listed as the playlists of their episodes, without the add button`() {
        val body =
            Json.parseToJsonElement(
                """{"items":[
                  {"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"Add podcast","navigationEndpoint":{"openPopupAction":{}}}]}}},
                  {"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"A show"}]},
                    "navigationEndpoint":{"browseEndpoint":{"browseId":"MPSPPL123"}}}},
                  {"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"Episodes for Later",
                    "navigationEndpoint":{"browseEndpoint":{"browseId":"VLSE"}}}]}}}
                ]}""",
            )

        assertThat(parseMusicLibraryPodcasts(body).map { it.playlist.id to it.playlist.name })
            .containsExactly("PL123" to "A show", "SE" to "Episodes for Later")
            .inOrder()
    }
}
