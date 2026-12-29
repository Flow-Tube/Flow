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
    fun `parses a playlist next to the videos of a channel search`() {
        val raw =
            """
            { "contents": { "twoColumnBrowseResultsRenderer": { "tabs": [ {
              "expandableTabRenderer": {
                "selected": true,
                "content": { "sectionListRenderer": { "contents": [
                  { "itemSectionRenderer": { "contents": [ { "playlistRenderer": {
                    "playlistId": "PLseries01",
                    "title": { "simpleText": "Building Series" },
                    "videoCount": "45"
                  } } ] } },
                  { "itemSectionRenderer": { "contents": [ { "videoRenderer": {
                    "videoId": "vid00000001",
                    "title": { "runs": [ { "text": "Building a house, part 1" } ] },
                    "publishedTimeText": { "simpleText": "7 years ago" },
                    "lengthText": { "simpleText": "26:23" },
                    "viewCountText": { "simpleText": "23,975,887 views" }
                  } } ] } }
                ] } }
              }
            } ] } } }
            """.trimIndent()

        val result = parse(raw)

        val playlist = result.playlists.single().playlist
        assertThat(playlist.id).isEqualTo("PLseries01")
        assertThat(playlist.name).isEqualTo("Building Series")
        assertThat(playlist.videoCount).isEqualTo(45)

        val video = result.videos.single()
        assertThat(video.id).isEqualTo("vid00000001")
        assertThat(video.title).isEqualTo("Building a house, part 1")
        assertThat(video.duration).isEqualTo(26 * 60 + 23)
        assertThat(video.viewCount).isEqualTo(23_975_887L)
        assertThat(video.uploadDate).isEqualTo("7 years ago")
        assertThat(video.timestamp).isLessThan(System.currentTimeMillis() - 6L * 365 * 24 * 60 * 60 * 1000)
        assertThat(video.channelId).isEqualTo("UC-lHJZR3Gqxm24_Vd_AJ5Yw")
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

    @Test
    fun `a members-only video in a channel search carries its label (2575)`() {
        val raw =
            """
            { "contents": { "twoColumnBrowseResultsRenderer": { "tabs": [ {
              "expandableTabRenderer": {
                "selected": true,
                "content": { "sectionListRenderer": { "contents": [
                  { "itemSectionRenderer": { "contents": [
                    { "videoRenderer": {
                      "videoId": "members0001",
                      "title": { "runs": [ { "text": "Kiln build, part 4" } ] },
                      "badges": [ { "metadataBadgeRenderer": {
                        "style": "BADGE_STYLE_TYPE_MEMBERS_ONLY",
                        "label": "Members only"
                      } } ]
                    } },
                    { "videoRenderer": {
                      "videoId": "public00001",
                      "title": { "runs": [ { "text": "Kiln build, part 3" } ] }
                    } }
                  ] } }
                ] } }
              }
            } ] } } }
            """.trimIndent()

        val videos = parse(raw).videos.associateBy { it.id }

        assertThat(videos.getValue("members0001").membersOnlyText).isEqualTo("Members only")
        assertThat(videos.getValue("public00001").membersOnlyText).isNull()
    }
}
