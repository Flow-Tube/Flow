package io.github.aedev.flow.data.music.artwork

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MusicVideoLoopTest {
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
