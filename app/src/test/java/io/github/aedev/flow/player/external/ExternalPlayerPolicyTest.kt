package io.github.aedev.flow.player.external

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.player.dlna.CastMode
import io.github.aedev.flow.player.dlna.CastStreamChoice
import io.github.aedev.flow.player.dlna.ProxyActivity
import io.github.aedev.flow.player.error.RecoveryStreams
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
class ExternalPlayerPolicyTest {
    @Test
    fun `a 4K video goes as segmented H264, then whole-file H264, then muxed, never AV1`() {
        val choice =
            CastStreamChoice.of(
                videoOnlyStreams = listOf(RecoveryStreams.av1(2160), RecoveryStreams.h264(1080)),
                audioStreams = listOf(RecoveryStreams.opus(), RecoveryStreams.aac()),
                muxedStreams = listOf(RecoveryStreams.muxed(360)),
                currentPlayerUrl = null,
            )

        assertThat(ExternalPlayerPolicy.modes(choice))
            .containsExactly(CastMode.SEGMENTED, CastMode.WHOLE_FILE, CastMode.MUXED)
            .inOrder()
        assertThat(choice.modes(withAv1 = true).first()).isEqualTo(CastMode.SEGMENTED_AV1)
    }

    @Test
    fun `a video with no stream a player can fetch has no mode`() {
        val choice =
            CastStreamChoice.of(
                videoOnlyStreams = listOf(RecoveryStreams.vp9(1080)),
                audioStreams = listOf(RecoveryStreams.aac()),
                muxedStreams = emptyList(),
                currentPlayerUrl = null,
            )

        assertThat(ExternalPlayerPolicy.modes(choice)).isEmpty()
    }

    @Test
    fun `only the video open in the player goes, and never a live stream or a Short`() {
        assertThat(
            ExternalPlayerPolicy.canHandOff("a", isShort = false, isLive = false, playingVideoId = "a", playingLive = false),
        ).isTrue()
        assertThat(
            ExternalPlayerPolicy.canHandOff("a", isShort = false, isLive = false, playingVideoId = "b", playingLive = false),
        ).isFalse()
        assertThat(
            ExternalPlayerPolicy.canHandOff("a", isShort = false, isLive = true, playingVideoId = "a", playingLive = false),
        ).isFalse()
        assertThat(
            ExternalPlayerPolicy.canHandOff("a", isShort = false, isLive = false, playingVideoId = "a", playingLive = true),
        ).isFalse()
        assertThat(
            ExternalPlayerPolicy.canHandOff("a", isShort = true, isLive = false, playingVideoId = "a", playingLive = false),
        ).isFalse()
    }

    @Test
    fun `the start position is whole milliseconds, and the first second starts from the beginning`() {
        assertThat(ExternalPlayerPolicy.startPosition(0)).isNull()
        assertThat(ExternalPlayerPolicy.startPosition(999)).isNull()
        assertThat(ExternalPlayerPolicy.startPosition(61_500)).isEqualTo(61_500)
        assertThat(ExternalPlayerPolicy.startPosition(Long.MAX_VALUE)).isEqualTo(Int.MAX_VALUE)
    }

    @Test
    fun `the proxy is idle only once no request has run for the whole timeout`() =
        runTest {
            val activity = MutableStateFlow(ProxyActivity())
            val idle = async { ExternalPlayerPolicy.awaitIdle(activity, 10.minutes) }

            advanceTimeBy(9.minutes)
            activity.value = ProxyActivity(open = 1, handled = 1)
            advanceTimeBy(30.minutes)
            runCurrent()
            assertThat(idle.isCompleted).isFalse()

            activity.value = ProxyActivity(open = 0, handled = 1)
            advanceTimeBy(9.minutes)
            activity.value = ProxyActivity(open = 1, handled = 2)
            activity.value = ProxyActivity(open = 0, handled = 2)
            advanceTimeBy(9.minutes)
            runCurrent()
            assertThat(idle.isCompleted).isFalse()

            advanceTimeBy(1.minutes + 1.milliseconds)
            runCurrent()
            assertThat(idle.isCompleted).isTrue()
        }
}
