package io.github.aedev.flow.player.stream

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class VideoStallLogTest {
    private var clock = 0L
    private val lines = mutableListOf<String>()
    private val snapshot =
        StallSnapshot(
            positionMs = 93_000,
            bufferedAheadMs = 0,
            height = 1080,
            codec = "vp9",
            client = "VISIONOS",
            bitsPerSecond = 3_100_000,
            network = "cellular",
        )
    private val log = VideoStallLog(snapshot = { snapshot }, now = { clock }, emit = { lines += it })

    private fun stall(ms: Long) {
        log.onBuffering()
        clock += ms
        log.onReady()
    }

    @Test
    fun `a stall is one line, written when playback resumes`() {
        log.start("vid")
        log.onReady()
        log.onBuffering()
        assertThat(lines).isEmpty()
        clock = 6_200
        log.onReady()
        log.onReady()

        assertThat(lines)
            .containsExactly("stall 6.2s resumed video=vid at=93s 1080p vp9 client=VISIONOS ahead=0.0s 3.1Mbps net=cellular")
    }

    @Test
    fun `opening a video, a reload and a seek are not stalls`() {
        log.start("vid")
        stall(3_000)
        log.start("vid")
        stall(3_000)
        log.onSeek()
        stall(3_000)
        assertThat(lines).isEmpty()

        clock += 5_000
        stall(1_000)
        assertThat(lines).hasSize(1)
    }

    @Test
    fun `a stall nobody waited for is still written, with how it ended`() {
        log.start("vid", playing = true)
        log.onBuffering()
        clock = 20_000
        log.start("next")
        assertThat(lines.single()).startsWith("stall 20.0s left video=vid")

        log.onReady()
        log.onBuffering()
        log.start("next")
        assertThat(lines.last()).contains("reloaded video=next")
    }

    @Test
    fun `nothing is written after stop, nor past the limit`() {
        log.start("vid", playing = true)
        log.stop()
        stall(1_000)
        assertThat(lines).isEmpty()

        log.start("vid", playing = true)
        repeat(40) { stall(1_000) }
        assertThat(lines).hasSize(30)
    }
}
