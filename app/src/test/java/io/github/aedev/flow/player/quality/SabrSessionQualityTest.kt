package io.github.aedev.flow.player.quality

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.innertube.models.response.PlayerResponse
import org.junit.Test

class SabrSessionQualityTest {
    private val ladder =
        listOf(
            video(itag = 313, height = 2160, codec = "vp09"),
            video(itag = 137, height = 1080, codec = "avc1"),
            video(itag = 248, height = 1080, codec = "vp09"),
            video(itag = 136, height = 720, codec = "avc1"),
            video(itag = 135, height = 480, codec = "avc1"),
        )

    @Test
    fun `auto takes the highest decodable height the screen shows`() {
        val picked = SabrSessionQuality.allowed(ladder, preferredHeight = 0, maxAutoHeight = 1080, bandwidthBps = 0) { true }

        assertThat(picked.map { it.itag }).containsExactly(137, 248)
    }

    @Test
    fun `auto skips a height the device cannot decode`() {
        val picked = SabrSessionQuality.allowed(ladder, preferredHeight = 0, maxAutoHeight = 2160, bandwidthBps = 0) { it.height!! <= 720 }

        assertThat(picked.map { it.itag }).containsExactly(136)
    }

    @Test
    fun `auto on a screen below every rendition takes the lowest`() {
        val picked = SabrSessionQuality.allowed(ladder, preferredHeight = 0, maxAutoHeight = 240, bandwidthBps = 0) { true }

        assertThat(picked.map { it.itag }).containsExactly(135)
    }

    @Test
    fun `a preferred quality takes the nearest height`() {
        val picked = SabrSessionQuality.allowed(ladder, preferredHeight = 1440, maxAutoHeight = 1080, bandwidthBps = 0) { true }

        assertThat(picked.map { it.itag }).containsExactly(137, 248)
    }

    @Test
    fun `a preferred quality between two heights takes the lower`() {
        val picked = SabrSessionQuality.allowed(ladder, preferredHeight = 600, maxAutoHeight = 1080, bandwidthBps = 0) { true }

        assertThat(picked.map { it.itag }).containsExactly(135)
    }

    @Test
    fun `when nothing passes the decoder check every format stays a candidate`() {
        val picked = SabrSessionQuality.allowed(ladder, preferredHeight = 0, maxAutoHeight = 720, bandwidthBps = 0) { false }

        assertThat(picked.map { it.itag }).containsExactly(136)
    }

    @Test
    fun `auto keeps its video within the measured bandwidth`() {
        val picked = SabrSessionQuality.allowed(ladder, preferredHeight = 0, maxAutoHeight = 2160, bandwidthBps = 1_200_000) { true }

        assertThat(picked.map { it.itag }).containsExactly(136)
    }

    @Test
    fun `auto on a line too slow for every rendition takes the lowest it shows`() {
        val picked = SabrSessionQuality.allowed(ladder, preferredHeight = 0, maxAutoHeight = 1080, bandwidthBps = 100_000) { true }

        assertThat(picked.map { it.itag }).containsExactly(135)
    }

    @Test
    fun `a preferred quality ignores the measured bandwidth`() {
        val picked = SabrSessionQuality.allowed(ladder, preferredHeight = 1080, maxAutoHeight = 1080, bandwidthBps = 100_000) { true }

        assertThat(picked.map { it.itag }).containsExactly(137, 248)
    }

    @Test
    fun `a stall drops to the highest lower rendition the throughput carries`() {
        val target = SabrSessionQuality.downshift(ladder, currentItag = 137, throughputBps = 1_000_000) { true }

        assertThat(target?.itag).isEqualTo(135)
    }

    @Test
    fun `a stall with nothing measured drops one step and keeps the codec`() {
        val target = SabrSessionQuality.downshift(ladder, currentItag = 313, throughputBps = 0) { true }

        assertThat(target?.itag).isEqualTo(248)
    }

    @Test
    fun `a stall on a line slower than every rendition drops to the lowest`() {
        val target = SabrSessionQuality.downshift(ladder, currentItag = 137, throughputBps = 50_000) { true }

        assertThat(target?.itag).isEqualTo(135)
    }

    @Test
    fun `there is nothing to drop to from the lowest rendition`() {
        assertThat(SabrSessionQuality.downshift(ladder, currentItag = 135, throughputBps = 50_000) { true }).isNull()
    }

    private fun video(
        itag: Int,
        height: Int,
        codec: String,
    ) = PlayerResponse.StreamingData.Format(
        itag = itag,
        url = null,
        mimeType = if (codec == "vp09") "video/webm; codecs=\"vp09.00.51.08\"" else "video/mp4; codecs=\"avc1.640028\"",
        bitrate = height * 1_000,
        width = height * 16 / 9,
        height = height,
        contentLength = null,
        quality = "hd",
        fps = 30,
        qualityLabel = "${height}p",
        averageBitrate = height * 1_000,
        audioQuality = null,
        approxDurationMs = null,
        audioSampleRate = null,
        audioChannels = null,
        loudnessDb = null,
        lastModified = null,
        signatureCipher = null,
    )
}
