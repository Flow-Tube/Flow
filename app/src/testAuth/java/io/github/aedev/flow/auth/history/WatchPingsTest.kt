package io.github.aedev.flow.auth.history

import com.google.common.truth.Truth.assertThat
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
}
