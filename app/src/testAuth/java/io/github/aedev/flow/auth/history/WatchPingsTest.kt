package io.github.aedev.flow.auth.history

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.auth.history.WatchPings.asWebPlayer
import io.github.aedev.flow.innertube.models.YouTubeClient
import io.github.aedev.flow.innertube.models.YouTubeLocale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Test
import kotlin.random.Random

class WatchPingsTest {
    @Test
    fun `reads both tracking urls from the player answer`() {
        val player =
            Json
                .parseToJsonElement(
                    """{"playbackTracking":{"videostatsPlaybackUrl":{"baseUrl":"https://s.youtube.com/api/stats/playback?docid=x"},
                    "videostatsWatchtimeUrl":{"baseUrl":"https://s.youtube.com/api/stats/watchtime?docid=x"}}}""",
                ).jsonObject

        val expected =
            WatchPings.Tracking(
                playbackUrl = "https://s.youtube.com/api/stats/playback?docid=x",
                watchtimeUrl = "https://s.youtube.com/api/stats/watchtime?docid=x",
            )
        assertThat(WatchPings.tracking(player)).isEqualTo(expected)
        assertThat(WatchPings.tracking(Json.parseToJsonElement("{}").jsonObject)).isNull()
    }

    @Test
    fun `pings carry the nonce, and watchtime the watched span`() {
        val playback = WatchPings.playback("https://s.youtube.com/api/stats/playback?docid=x&ver=1", "CPN")!!
        val watchtime = WatchPings.watchtime("https://s.youtube.com/api/stats/watchtime?docid=x", "CPN", 42.5)!!

        assertThat(playback.queryParameter("docid")).isEqualTo("x")
        assertThat(playback.queryParameter("ver")).isEqualTo("2")
        assertThat(playback.queryParameter("cpn")).isEqualTo("CPN")
        assertThat(watchtime.queryParameter("st")).isEqualTo("0")
        assertThat(watchtime.queryParameter("et")).isEqualTo("42.500")
    }

    @Test
    fun `a later watchtime ping covers only the span since the last one`() {
        val watchtime = WatchPings.watchtime("https://s.youtube.com/api/stats/watchtime?docid=x", "CPN", 72.0, fromSeconds = 42.0)!!

        assertThat(watchtime.queryParameter("st")).isEqualTo("42.000")
        assertThat(watchtime.queryParameter("et")).isEqualTo("72.000")
        assertThat(watchtime.queryParameter("cmt")).isEqualTo("72.000")
    }

    @Test
    fun `a ping says how long the watch has gone on, and where it was paused`() {
        val base = "https://s.youtube.com/api/stats/watchtime?docid=x"
        val playing = WatchPings.watchtime(base, "CPN", 72.0, fromSeconds = 52.0, elapsedSeconds = 75.25)!!
        val paused = WatchPings.watchtime(base, "CPN", 80.0, fromSeconds = 72.0, elapsedSeconds = 83.0, paused = true)!!

        assertThat(playing.queryParameter("rt")).isEqualTo("75.250")
        assertThat(playing.queryParameter("state")).isEqualTo("playing")
        assertThat(paused.queryParameter("state")).isEqualTo("paused")
        assertThat(paused.queryParameter("cmt")).isEqualTo("80.000")
        assertThat(WatchPings.watchtime(base, "CPN", 10.0)!!.queryParameter("rt")).isNull()
    }

    @Test
    fun `cookies only ever go to youtube stats hosts over https`() {
        assertThat(WatchPings.playback("http://s.youtube.com/api/stats/playback", "c")).isNull()
        assertThat(WatchPings.playback("https://evil.example/api/stats/playback", "c")).isNull()
        assertThat(WatchPings.playback("https://s.youtube.com.evil.example/x", "c")).isNull()
    }

    @Test
    fun `a nonce is sixteen url-safe characters`() {
        val cpn = WatchPings.cpn(Random(7))

        assertThat(cpn).hasLength(16)
        assertThat(cpn).matches("[A-Za-z0-9_-]{16}")
    }

    @Test
    fun `a song's pings name YouTube Music's web player, a video's name no client`() {
        val base = "https://s.youtube.com/api/stats/playback?docid=abc&c=WEB"

        val song = WatchPings.playback(base, "nonce", YouTubeClient.WEB_REMIX)
        val video = WatchPings.playback(base, "nonce")

        assertThat(song?.queryParameter("c")).isEqualTo("WEB_REMIX")
        assertThat(song?.queryParameter("cver")).isEqualTo(YouTubeClient.WEB_REMIX.clientVersion)
        assertThat(song?.queryParameterValues("c")).hasSize(1)
        assertThat(video?.queryParameter("c")).isEqualTo("WEB")
        assertThat(video?.queryParameter("cver")).isNull()
    }

    @Test
    fun `a video's pings come from YouTube's web player in the viewer's language, keeping the watch's own fields`() {
        val base = "https://s.youtube.com/api/stats/watchtime?docid=abc&c=WEB"

        val url = WatchPings.watchtime(base, "nonce", 30.0, elapsedSeconds = 31.5)?.asWebPlayer(YouTubeLocale(gl = "DE", hl = "de"))

        assertThat(url?.queryParameterValues("c")).containsExactly("WEB")
        assertThat(url?.queryParameter("cver")).isEqualTo(YouTubeClient.WEB.clientVersion)
        assertThat(url?.queryParameter("hl")).isEqualTo("de")
        assertThat(url?.queryParameter("cr")).isEqualTo("DE")
        assertThat(url?.queryParameter("rtn")).isEqualTo("31.500")
        assertThat(url?.queryParameter("et")).isEqualTo("30.000")
        assertThat(url?.queryParameter("cpn")).isEqualTo("nonce")
    }
}
