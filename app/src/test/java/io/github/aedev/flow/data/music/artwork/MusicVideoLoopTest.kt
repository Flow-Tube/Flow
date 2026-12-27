package io.github.aedev.flow.data.music.artwork

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.Test

class MusicVideoLoopTest {
    private fun panel(
        videoId: String,
        type: String,
    ) = """{"playlistPanelVideoRenderer":{"videoId":"$videoId","navigationEndpoint":{"watchEndpoint":{"videoId":"$videoId",
        |"watchEndpointMusicSupportedConfigs":{"watchEndpointMusicConfig":{"musicVideoType":"$type"}}}}}}
        """.trimMargin()

    private fun next(
        songId: String,
        videoId: String,
        videoType: String = "MUSIC_VIDEO_TYPE_OMV",
    ): JsonElement =
        Json.parseToJsonElement(
            """{"contents":{"queue":{"contents":[{"playlistPanelVideoWrapperRenderer":{
            |"primaryRenderer":${panel(songId, "MUSIC_VIDEO_TYPE_ATV")},
            |"counterpart":[{"counterpartRenderer":${panel(videoId, videoType)},
            |"segmentMap":{"segment":[{"primaryVideoStartTimeMilliseconds":"0","counterpartVideoStartTimeMilliseconds":"9000",
            |"durationMilliseconds":"200000"}]}}]}}]}}}
            """.trimMargin(),
        )

    @Test
    fun `the official music video paired with the song is its counterpart`() {
        assertThat(MusicVideoCounterpart.officialVideoFor(next("song1", "video1"), "song1")).isEqualTo("video1")
    }

    @Test
    fun `a fan upload or the song's own audio track is never taken`() {
        assertThat(MusicVideoCounterpart.officialVideoFor(next("song1", "video1", "MUSIC_VIDEO_TYPE_UGC"), "song1")).isNull()
        assertThat(MusicVideoCounterpart.officialVideoFor(next("song1", "video1", "MUSIC_VIDEO_TYPE_ATV"), "song1")).isNull()
    }

    @Test
    fun `a pairing for another song, or for the video itself, says nothing about this one`() {
        assertThat(MusicVideoCounterpart.officialVideoFor(next("other", "video1"), "song1")).isNull()
        assertThat(MusicVideoCounterpart.officialVideoFor(next("song1", "video1"), "video1")).isNull()
        assertThat(MusicVideoCounterpart.officialVideoFor(Json.parseToJsonElement("""{"contents":{}}"""), "song1")).isNull()
    }

    @Test
    fun `four three second clips spread over the video, away from its start and end`() {
        assertThat(MusicVideoClips.plan(200_000L))
            .containsExactly(
                LoopClip(38_500L, 41_500L),
                LoopClip(78_500L, 81_500L),
                LoopClip(118_500L, 121_500L),
                LoopClip(158_500L, 161_500L),
            ).inOrder()
    }

    @Test
    fun `a video too short to space clips out plays whole, and an unknown length loops the stream`() {
        assertThat(MusicVideoClips.plan(20_000L)).containsExactly(LoopClip(0L, 20_000L))
        assertThat(MusicVideoClips.plan(0L)).isEmpty()
    }
}
