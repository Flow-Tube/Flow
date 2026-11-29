package io.github.aedev.flow.innertube.pages.channel

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.innertube.models.response.ChannelSearchResponse
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import org.junit.Test

class ChannelSearchTest {
    private val lenientJson =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

    private fun parse(raw: String) =
        lenientJson.parseToJsonElement(raw).let { element ->
            val typed = lenientJson.decodeFromJsonElement<ChannelSearchResponse>(element)
            parseChannelSearchResponse(
                response = typed,
                element = element,
                channelId = "UC-lHJZR3Gqxm24_Vd_AJ5Yw",
                channelName = "PewDiePie",
                channelThumbnailUrl = "https://yt3.test/avatar.jpg",
            )
        }

    @Test
    fun `an empty search in another language is asked again in English (2057)`() {
        assertThat(shouldSearchChannelInEnglish(videoCount = 0, hl = "es")).isTrue()
        assertThat(shouldSearchChannelInEnglish(videoCount = 0, hl = "pt-BR")).isTrue()
    }

    @Test
    fun `a search that found videos, or was already in English, is not repeated`() {
        assertThat(shouldSearchChannelInEnglish(videoCount = 3, hl = "es")).isFalse()
        assertThat(shouldSearchChannelInEnglish(videoCount = 0, hl = "en")).isFalse()
        assertThat(shouldSearchChannelInEnglish(videoCount = 0, hl = "en-GB")).isFalse()
    }

    @Test
    fun `parses playlist and videos from channel search fixture`() {
        val raw =
            requireNotNull(javaClass.getResourceAsStream("/channel/search_with_playlist.json"))
                .bufferedReader()
                .readText()

        val result = parse(raw)

        assertThat(result.playlists).hasSize(1)
        val playlist = result.playlists.single().playlist
        assertThat(playlist.id).startsWith("PL")
        assertThat(playlist.name).isEqualTo("Minecraft The Series")
        assertThat(playlist.videoCount).isEqualTo(45)

        assertThat(result.videos).hasSize(2)
        val firstVideo = result.videos.first()
        assertThat(firstVideo.id).isEqualTo("yncoNo7tr2s")
        assertThat(firstVideo.title).isEqualTo("We finally play Minecraft! - Minecraft with Marzia - Part 1")
        assertThat(firstVideo.duration).isEqualTo(26 * 60 + 23)
        assertThat(firstVideo.viewCount).isEqualTo(23_975_887L)
        assertThat(firstVideo.uploadDate).isEqualTo("7 years ago")
        assertThat(firstVideo.channelId).isEqualTo("UC-lHJZR3Gqxm24_Vd_AJ5Yw")
    }

    @Test
    fun `duplicate playlistRenderer collapses to one`() {
        val playlistJson =
            """
            { "itemSectionRenderer": { "contents": [ { "playlistRenderer": {
              "playlistId": "PLdup123",
              "title": { "simpleText": "Duplicate Series" },
              "videoCount": "12"
            } } ] } }
            """.trimIndent()
        val raw =
            """
            { "contents": { "twoColumnBrowseResultsRenderer": { "tabs": [ {
              "expandableTabRenderer": {
                "selected": true,
                "content": { "sectionListRenderer": { "contents": [ $playlistJson, $playlistJson ] } }
              }
            } ] } } }
            """.trimIndent()

        val result = parse(raw)

        assertThat(result.playlists).hasSize(1)
        assertThat(
            result.playlists
                .single()
                .playlist.id,
        ).isEqualTo("PLdup123")
    }

    @Test
    fun `playlist-only response skips English fallback`() {
        val raw =
            """
            { "contents": { "twoColumnBrowseResultsRenderer": { "tabs": [ {
              "expandableTabRenderer": {
                "selected": true,
                "content": { "sectionListRenderer": { "contents": [
                  { "itemSectionRenderer": { "contents": [ { "playlistRenderer": {
                    "playlistId": "PLonly1",
                    "title": { "simpleText": "Only Playlist" },
                    "videoCount": "5"
                  } } ] } }
                ] } }
              }
            } ] } } }
            """.trimIndent()

        val result = parse(raw)

        assertThat(result.videos).isEmpty()
        assertThat(result.playlists).hasSize(1)
        assertThat(shouldSearchChannelInEnglish(result.videos.size + result.playlists.size, "es")).isFalse()
    }
}
