package io.github.aedev.flow.player.stream

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.MusicAudioQuality
import io.github.aedev.flow.innertube.models.response.PlayerResponse.StreamingData.Format
import io.github.aedev.flow.player.sabr.integration.SabrStreamInfo
import io.github.aedev.flow.player.stream.model.AudioStream
import kotlinx.serialization.json.Json
import org.junit.Test

class VideoAudioQualityTest {
    private val json = Json { explicitNulls = false }

    private fun format(
        itag: Int,
        kbps: Int,
        track: String? = null,
    ): Format {
        val mime = if (itag < 200) "audio/mp4; codecs=\\\"mp4a.40.2\\\"" else "audio/webm; codecs=\\\"opus\\\""
        val audioTrack = track?.let { ""","audioTrack":{"id":"$it","displayName":"$it"}""" }.orEmpty()
        return json.decodeFromString(
            """{"itag":$itag,"url":"https://example.invalid/$itag/$track","mimeType":"$mime","quality":"tiny","bitrate":${kbps * 1000},""" +
                """"averageBitrate":${kbps * 1000},"lastModified":$itag$audioTrack}""",
        )
    }

    private val formats = listOf(format(139, 49), format(140, 130), format(249, 52), format(250, 70), format(251, 133))

    private val streams = InnerTubeStreamBridge.convertAudioFormats(formats)

    private fun picked(quality: MusicAudioQuality): AudioStream? =
        VideoAudioQuality.stream(streams.single { it.id == "251" }, streams, quality)

    @Test
    fun `each level takes its own copy and high keeps the one playing`() {
        assertThat(picked(MusicAudioQuality.HIGH)).isSameInstanceAs(streams.single { it.id == "251" })
        assertThat(picked(MusicAudioQuality.MEDIUM)?.id).isEqualTo("250")
        assertThat(picked(MusicAudioQuality.LOW)?.id).isEqualTo("139")
    }

    @Test
    fun `the quality never changes the language`() {
        val dubbed = InnerTubeStreamBridge.convertAudioFormats(formats + listOf(format(249, 40, "de.3"), format(251, 120, "de.3")))
        val german = dubbed.single { it.id == "251" && it.audioTrackId == "de.3" }

        val low = VideoAudioQuality.stream(german, dubbed, MusicAudioQuality.LOW)

        assertThat(low?.id).isEqualTo("249")
        assertThat(low?.audioTrackId).isEqualTo("de.3")
    }

    @Test
    fun `the track list holds the chosen copy, so a switch of language keeps the quality`() {
        val dubbed = InnerTubeStreamBridge.convertAudioFormats(formats + listOf(format(249, 40, "de.3"), format(251, 120, "de.3")))

        val tracks = StreamProcessor.processAudioStreams(dubbed, MusicAudioQuality.LOW)

        assertThat(tracks.map { it.id }).containsExactly("249")
        assertThat(StreamProcessor.processAudioStreams(dubbed).map { it.id }).containsExactly("251")
    }

    @Test
    fun `a sabr session stays in its container and comes back to high`() {
        val session =
            SabrStreamInfo(
                streamingUrl = "https://example.invalid/sabr",
                audioItag = 140,
                audioLmt = 140L,
                audioMimeType = format(140, 130).mimeType,
                videoItag = 313,
                videoLmt = 1L,
                durationMs = 1_000L,
            )

        val low = VideoAudioQuality.sabr(session, formats, MusicAudioQuality.LOW, stable = false)!!

        assertThat(low.audioItag).isEqualTo(139)
        assertThat(low.audioLmt).isEqualTo(139L)
        assertThat(VideoAudioQuality.sabr(low, formats, MusicAudioQuality.HIGH, stable = false)).isEqualTo(session)
    }

    @Test
    fun `a session with no direct formats picks from its own`() {
        val session =
            SabrStreamInfo(
                streamingUrl = "https://example.invalid/sabr",
                audioItag = 140,
                audioLmt = 140L,
                audioMimeType = format(140, 130).mimeType,
                videoItag = 313,
                videoLmt = 1L,
                durationMs = 1_000L,
                audioFormats = formats,
            )

        val low = VideoAudioQuality.sabr(session, emptyList(), MusicAudioQuality.LOW, stable = false)

        assertThat(low?.audioItag).isEqualTo(139)
    }

    @Test
    fun `data estimates count only the chosen copy`() {
        assertThat(VideoAudioQuality.formats(formats, MusicAudioQuality.LOW).map { it.itag }).containsExactly(139)
        assertThat(VideoAudioQuality.formats(formats, MusicAudioQuality.HIGH)).isSameInstanceAs(formats)
    }
}
