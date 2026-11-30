package io.github.aedev.flow.player.quality

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.innertube.models.ResponseContext
import io.github.aedev.flow.innertube.models.YouTubeClient
import io.github.aedev.flow.innertube.models.response.PlayerResponse
import io.github.aedev.flow.innertube.models.response.PlayerResponse.StreamingData.Format
import io.github.aedev.flow.player.sabr.integration.SabrUrlResolver
import io.github.aedev.flow.player.stream.InnerTubeVideoStreamExtractor.VideoExtractionResult
import io.github.aedev.flow.player.stream.PlaybackTestStreams.h264
import io.github.aedev.flow.player.stream.PlaybackTestStreams.h264Format
import io.github.aedev.flow.player.stream.PlaybackTestStreams.opusFormat
import io.github.aedev.flow.player.stream.PlaybackTestStreams.videoFormat
import io.github.aedev.flow.player.stream.PlaybackTestStreams.vp9Format
import io.github.aedev.flow.player.stream.testHeight
import org.junit.Test

class FrameRateLimitTest {
    private val h264At720p60 = videoFormat(298, 720, "video/mp4; codecs=\"avc1.4d401f\"", 3_500_000, fps = 60)
    private val h264At1080p60 = videoFormat(299, 1080, "video/mp4; codecs=\"avc1.64002a\"", 6_000_000, fps = 60)

    /** What YouTube serves for a 60 fps upload: 30 fps up to 480p, 60 fps above. */
    private val highFrameRateUpload =
        listOf(h264Format(360, 700_000), h264Format(480, 1_200_000), h264At720p60, h264At1080p60)

    @Test
    fun `a mixed ladder keeps only the heights served at 30 fps`() {
        assertThat(FrameRateLimit.formats(highFrameRateUpload).map { it.height }).containsExactly(360, 480).inOrder()
    }

    @Test
    fun `a height served at both rates keeps its 30 fps stream`() {
        val at720p30 = h264Format(720, 2_500_000)

        assertThat(FrameRateLimit.formats(listOf(at720p30, h264At720p60))).containsExactly(at720p30)
    }

    @Test
    fun `a ladder with nothing at 30 fps or less is kept whole`() {
        val only60 = listOf(h264At720p60, h264At1080p60)

        assertThat(FrameRateLimit.formats(only60)).isEqualTo(only60)
    }

    @Test
    fun `a format whose frame rate is unknown is kept`() {
        val unknown = h264Format(1080, 4_500_000).copy(fps = null)

        assertThat(FrameRateLimit.formats(listOf(unknown, h264At720p60))).containsExactly(unknown)
    }

    @Test
    fun `player streams follow the same rule`() {
        val streams = listOf(h264(480, 1_200_000), h264(720, 3_500_000, fps = 60), h264(1080, 6_000_000, fps = 60))

        assertThat(FrameRateLimit.streams(streams).map { it.testHeight }).containsExactly(480)
        assertThat(FrameRateLimit.streams(streams.drop(1))).hasSize(2)
    }

    @Test
    fun `an extraction is untouched while the limit is off`() {
        val result = extraction(highFrameRateUpload)

        assertThat(FrameRateLimit.extraction(result, enabled = false)).isSameInstanceAs(result)
    }

    @Test
    fun `the limit narrows the formats and moves a sabr session to an allowed video`() {
        val result = extraction(highFrameRateUpload)
        assertThat(result.sabrInfo!!.videoItag).isEqualTo(299)

        val limited = FrameRateLimit.extraction(result, enabled = true)

        assertThat(limited.videoFormats.map { it.height }).containsExactly(360, 480).inOrder()
        assertThat(limited.sabrInfo!!.videoItag).isEqualTo(135)
        assertThat(limited.sabrInfo!!.videoHeight).isEqualTo(480)
        assertThat(limited.sabrInfo!!.streamingUrl).isEqualTo(result.sabrInfo!!.streamingUrl)
        assertThat(FrameRateLimit.hidesAny(result, limited)).isTrue()
    }

    @Test
    fun `a sabr session already on an allowed video is kept as it is`() {
        val result = extraction(listOf(h264Format(720, 2_500_000), vp9Format(1080, 3_800_000)))

        val limited = FrameRateLimit.extraction(result, enabled = true)

        assertThat(limited.sabrInfo).isSameInstanceAs(result.sabrInfo)
        assertThat(FrameRateLimit.hidesAny(result, limited)).isFalse()
    }

    private fun extraction(formats: List<Format>): VideoExtractionResult {
        val response = response(formats)
        return VideoExtractionResult(
            videoFormats = formats,
            audioFormats = listOf(opusFormat()),
            playerResponse = response,
            usedClient = YouTubeClient.WEB,
            sabrInfo = SabrUrlResolver.resolve(response, injectedPoToken = "pot", injectedVisitorData = "visitor"),
        )
    }

    private fun response(formats: List<Format>) =
        PlayerResponse(
            responseContext = ResponseContext(visitorData = "visitor", serviceTrackingParams = null),
            playabilityStatus = PlayerResponse.PlayabilityStatus(status = "OK", reason = null),
            playerConfig =
                PlayerResponse.PlayerConfig(
                    mediaCommonConfig =
                        PlayerResponse.PlayerConfig.MediaCommonConfig(
                            PlayerResponse.PlayerConfig.MediaCommonConfig.MediaUstreamerRequestConfig("CgQIARAB"),
                        ),
                ),
            streamingData =
                PlayerResponse.StreamingData(
                    adaptiveFormats = formats + opusFormat(),
                    serverAbrStreamingUrl = "https://sabr.invalid/videoplayback",
                ),
            videoDetails = null,
            playbackTracking = null,
        )
}
