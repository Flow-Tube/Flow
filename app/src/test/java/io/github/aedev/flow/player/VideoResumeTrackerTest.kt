package io.github.aedev.flow.player

import androidx.media3.common.C
import androidx.media3.common.Player
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.ViewHistory
import io.github.aedev.flow.data.model.Video
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import org.junit.Test

class VideoResumeTrackerTest {
    private val saved = mutableListOf<Pair<String, Long>>()
    private val history =
        mockk<ViewHistory> {
            coEvery { savePlaybackPosition(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) } answers {
                saved += firstArg<String>() to secondArg<Long>()
            }
        }
    private var shown: Video? = video("first")
    private var background = true
    private val tracker = VideoResumeTracker({ history }, Dispatchers.Unconfined, { shown }, { background })

    private fun video(
        id: String,
        isLive: Boolean = false,
    ) = Video(
        id = id,
        title = "Title $id",
        channelName = "Channel",
        channelId = "UC",
        thumbnailUrl = "https://example.com/a.jpg",
        duration = 600,
        viewCount = 0,
        uploadDate = "",
        isLive = isLive,
    )

    @Test
    fun `a pause saves where the video is, on screen or not`() {
        tracker.onPlace("first", 42_000L, 600_000L)
        background = false
        tracker.onPlace("first", 50_000L, 600_000L)

        assertThat(saved).containsExactly("first" to 42_000L, "first" to 50_000L).inOrder()
    }

    @Test
    fun `playing on is saved only in the background, where the screen saves nothing`() {
        tracker.onPlayedOn("first", 30_000L, 600_000L)
        background = false
        tracker.onPlayedOn("first", 60_000L, 600_000L)

        assertThat(saved).containsExactly("first" to 30_000L)
    }

    @Test
    fun `a video left for the next one is saved under its own id`() {
        tracker.onPlaying("first")
        shown = video("second")

        tracker.onPlace("first", 42_000L, 600_000L)

        assertThat(saved).containsExactly("first" to 42_000L)
    }

    @Test
    fun `a video loaded but never started is not saved, one started over is`() {
        tracker.onPlace("first", 0L, 600_000L)
        assertThat(saved).isEmpty()

        tracker.onPlaying("first")
        tracker.onPlace("first", 0L, 600_000L)
        assertThat(saved).containsExactly("first" to 0L)
    }

    @Test
    fun `a video nothing is known about is not saved`() {
        tracker.onPlace("other", 42_000L, 600_000L)

        assertThat(saved).isEmpty()
    }

    @Test
    fun `a video marked watched while it plays keeps its mark until released`() {
        tracker.onWatchedHeld("first")
        tracker.onPlace("first", 42_000L, 600_000L)
        assertThat(saved).isEmpty()

        tracker.onWatchedHeld(null)
        tracker.onPlace("first", 43_000L, 600_000L)
        assertThat(saved).containsExactly("first" to 43_000L)
    }

    @Test
    fun `a live stream is never saved`() {
        shown = video("first", isLive = true)

        tracker.onPlace("first", 42_000L, 600_000L)

        assertThat(saved).isEmpty()
    }

    private fun player(
        state: Int = Player.STATE_READY,
        live: Boolean = false,
        position: Long = 42_000L,
        length: Long = 600_000L,
    ) = mockk<Player> {
        every { playbackState } returns state
        every { isCurrentMediaItemLive } returns live
        every { currentPosition } returns position
        every { duration } returns length
    }

    @Test
    fun `an ended, stopped, live or unmeasured player gives no place`() {
        assertThat(resumablePlace(player())).isEqualTo(42_000L to 600_000L)
        assertThat(resumablePlace(player(state = Player.STATE_BUFFERING))).isEqualTo(42_000L to 600_000L)
        assertThat(resumablePlace(player(state = Player.STATE_ENDED))).isNull()
        assertThat(resumablePlace(player(state = Player.STATE_IDLE))).isNull()
        assertThat(resumablePlace(player(live = true))).isNull()
        assertThat(resumablePlace(player(length = C.TIME_UNSET))).isNull()
    }
}
