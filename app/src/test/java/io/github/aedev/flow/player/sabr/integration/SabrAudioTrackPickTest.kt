package io.github.aedev.flow.player.sabr.integration

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.innertube.models.ResponseContext
import io.github.aedev.flow.innertube.models.response.PlayerResponse
import org.junit.Test

class SabrAudioTrackPickTest {
    private fun format(
        itag: Int,
        mimeType: String,
        trackId: String? = null,
        width: Int? = null,
        height: Int? = null,
    ) = PlayerResponse.StreamingData.Format(
        itag = itag,
        url = null,
        mimeType = mimeType,
        bitrate = 131_000,
        width = width,
        height = height,
        contentLength = null,
        quality = "tiny",
        fps = null,
        qualityLabel = null,
        averageBitrate = null,
        audioQuality = null,
        approxDurationMs = null,
        audioSampleRate = null,
        audioChannels = null,
        loudnessDb = null,
        lastModified = null,
        signatureCipher = null,
        audioTrack = trackId?.let { PlayerResponse.StreamingData.Format.AudioTrack(displayName = it, id = it) },
    )

    private val video = format(137, "video/mp4; codecs=\"avc1.640028\"", width = 1920, height = 1080)

    // Every dub on B599b52q2oo shares itag 140, with Arabic listed first.
    private val audio =
        listOf(
            format(140, "audio/mp4; codecs=\"mp4a.40.2\"", "ar.10"),
            format(140, "audio/mp4; codecs=\"mp4a.40.2\"", "ja.10"),
            format(140, "audio/mp4; codecs=\"mp4a.40.2\"", "en-US.4"),
        )

    @Test
    fun `the chosen dub is kept`() {
        assertThat(SabrUrlResolver.selectBestAudio(audio, video, "ja.10")?.audioTrack?.id).isEqualTo("ja.10")
    }

    @Test
    fun `no choice takes the original`() {
        assertThat(SabrUrlResolver.selectBestAudio(audio, video)?.audioTrack?.id).isEqualTo("en-US.4")
    }

    @Test
    fun `playback swaps webm audio for mp4 on the same track`() {
        val formats =
            listOf(
                format(251, "audio/webm; codecs=\"opus\"", "ja.10"),
                format(140, "audio/mp4; codecs=\"mp4a.40.2\"", "ja.10"),
                format(140, "audio/mp4; codecs=\"mp4a.40.2\"", "en-US.4"),
            )
        val info = sabrInfo(audioItag = 251, audioMime = "audio/webm; codecs=\"opus\"", trackId = "ja.10")

        val swapped = SabrUrlResolver.withMp4Audio(info, response(formats))

        assertThat(swapped.audioItag).isEqualTo(140)
        assertThat(swapped.audioMimeType).contains("mp4")
        assertThat(swapped.audioTrackId).isEqualTo("ja.10")
    }

    @Test
    fun `mp4 audio is left as it is`() {
        val info = sabrInfo(audioItag = 140, audioMime = "audio/mp4; codecs=\"mp4a.40.2\"")

        assertThat(SabrUrlResolver.withMp4Audio(info, response(audio))).isSameInstanceAs(info)
    }

    @Test
    fun `webm audio stays when no mp4 audio is offered`() {
        val info = sabrInfo(audioItag = 251, audioMime = "audio/webm; codecs=\"opus\"")
        val formats = listOf(format(251, "audio/webm; codecs=\"opus\""))

        assertThat(SabrUrlResolver.withMp4Audio(info, response(formats)).audioItag).isEqualTo(251)
    }

    private val aac = "audio/mp4; codecs=\"mp4a.40.2\""
    private val opus = "audio/webm; codecs=\"opus\""

    private val reloaded =
        listOf(
            format(251, opus, "en-US.4"),
            format(140, aac, "en-US.4"),
            format(251, opus, "ja.10"),
            format(140, aac, "ja.10").copy(lastModified = 7L),
            format(140, aac, "ja.10").copy(lastModified = 8L, xtags = "drc"),
            format(139, aac, "ja.10").copy(bitrate = 49_000),
        )

    private val fresh = sabrInfo(audioItag = 251, audioMime = opus, trackId = "en-US.4").copy(streamingUrl = "https://gvs/fresh")

    @Test
    fun `a reload keeps the language and quality that were playing`() {
        val playing = sabrInfo(audioItag = 139, audioMime = aac, trackId = "ja.10")

        val kept = SabrUrlResolver.withAudioOf(fresh, playing, response(reloaded))

        assertThat(kept.audioItag).isEqualTo(139)
        assertThat(kept.audioTrackId).isEqualTo("ja.10")
        assertThat(kept.audioMimeType).isEqualTo(aac)
        assertThat(kept.streamingUrl).isEqualTo("https://gvs/fresh")
    }

    @Test
    fun `a reload keeps the stable volume copy`() {
        val playing = sabrInfo(audioItag = 140, audioMime = aac, trackId = "ja.10")

        assertThat(SabrUrlResolver.withAudioOf(fresh, playing.copy(audioXtags = "drc"), response(reloaded)).audioLmt).isEqualTo(8L)
        assertThat(SabrUrlResolver.withAudioOf(fresh, playing, response(reloaded)).audioLmt).isEqualTo(7L)
    }

    @Test
    fun `a reload without the same copy stays in its language and container`() {
        val playing = sabrInfo(audioItag = 141, audioMime = aac, trackId = "ja.10")

        val kept = SabrUrlResolver.withAudioOf(fresh, playing, response(reloaded))

        assertThat(kept.audioItag).isEqualTo(140)
        assertThat(kept.audioTrackId).isEqualTo("ja.10")
    }

    @Test
    fun `a reload whose response lost the track takes the fresh pick`() {
        val playing = sabrInfo(audioItag = 140, audioMime = aac, trackId = "fr.10")

        assertThat(SabrUrlResolver.withAudioOf(fresh, playing, response(reloaded))).isSameInstanceAs(fresh)
    }

    private fun sabrInfo(
        audioItag: Int,
        audioMime: String,
        trackId: String = "",
    ) = SabrStreamInfo(
        streamingUrl = "https://gvs/sabr",
        audioItag = audioItag,
        audioLmt = 1L,
        videoItag = 248,
        videoLmt = 2L,
        durationMs = 1_000L,
        audioMimeType = audioMime,
        audioTrackId = trackId,
    )

    private fun response(formats: List<PlayerResponse.StreamingData.Format>) =
        PlayerResponse(
            responseContext = ResponseContext(visitorData = null, serviceTrackingParams = null),
            playabilityStatus = PlayerResponse.PlayabilityStatus(status = "OK", reason = null),
            playerConfig = null,
            streamingData = PlayerResponse.StreamingData(adaptiveFormats = formats),
            videoDetails = null,
            playbackTracking = null,
        )

    @Test
    fun `a choice the response no longer offers falls back to the original`() {
        assertThat(SabrUrlResolver.selectBestAudio(audio, video, "fr.10")?.audioTrack?.id).isEqualTo("en-US.4")
    }
}
