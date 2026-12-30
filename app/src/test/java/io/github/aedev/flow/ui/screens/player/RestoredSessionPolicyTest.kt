package io.github.aedev.flow.ui.screens.player

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.dao.WatchProgress
import io.github.aedev.flow.data.local.entity.WatchHistoryEntity
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.video.SavedVideoQueue
import org.junit.Test

class RestoredSessionPolicyTest {
    private val savedAt = 1_000_000_000L

    private fun video(id: String) =
        Video(
            id = id,
            title = id,
            channelName = "",
            channelId = "",
            thumbnailUrl = "",
            duration = 600,
            viewCount = 0,
            uploadDate = "",
        )

    private fun queue(
        vararg ids: String,
        index: Int = 0,
        savedAtMs: Long = savedAt,
    ) = SavedVideoQueue(ids.map(::video), index, "Queue", savedAtMs = savedAtMs)

    private fun progress(
        id: String,
        position: Long,
        duration: Long = 600_000L,
        timestamp: Long = savedAt + 10_000L,
    ) = WatchProgress(videoId = id, position = position, duration = duration, timestamp = timestamp)

    private fun row(
        id: String,
        timestamp: Long,
    ) = WatchHistoryEntity(
        videoId = id,
        position = 120_000L,
        duration = 600_000L,
        timestamp = timestamp,
        title = id,
        thumbnailUrl = "",
        channelName = "",
        isMusic = false,
        channelId = "",
    )

    @Test
    fun `an unfinished video comes back with its queue where it was left`() {
        val session = RestoredSessionPolicy.choose(queue("a", "b", index = 1), progress("b", 90_000L), row("b", savedAt))

        assertThat(session?.video?.id).isEqualTo("b")
        assertThat(session?.positionMs).isEqualTo(90_000L)
        assertThat(session?.queue?.index).isEqualTo(1)
    }

    @Test
    fun `a video that history never saw still brings its queue back from the start`() {
        val session = RestoredSessionPolicy.choose(queue("a", "b", index = 1), null, null)

        assertThat(session?.video?.id).isEqualTo("b")
        assertThat(session?.positionMs).isEqualTo(0L)
    }

    @Test
    fun `a finished video hands over to the next one`() {
        val session = RestoredSessionPolicy.choose(queue("a", "b"), progress("a", 595_000L), null)

        assertThat(session?.video?.id).isEqualTo("b")
        assertThat(session?.queue?.index).isEqualTo(1)
    }

    @Test
    fun `a short video left in the middle comes back instead of the next one`() {
        val left = RestoredSessionPolicy.choose(queue("a", "b"), progress("a", 6_300L, duration = 19_000L), null)
        val ended = RestoredSessionPolicy.choose(queue("a", "b"), progress("a", 18_900L, duration = 19_000L), null)

        assertThat(left?.video?.id).isEqualTo("a")
        assertThat(left?.positionMs).isEqualTo(6_300L)
        assertThat(ended?.video?.id).isEqualTo("b")
    }

    @Test
    fun `a video finished in an earlier watch comes back from its start`() {
        val reopened = RestoredSessionPolicy.choose(queue("a", "b"), progress("a", 600_000L, timestamp = savedAt + 1_000L), null)

        assertThat(reopened?.video?.id).isEqualTo("a")
        assertThat(reopened?.positionMs).isEqualTo(0L)
        assertThat(reopened?.queue?.index).isEqualTo(0)
    }

    @Test
    fun `a queue that played to its end is not brought back`() {
        assertThat(RestoredSessionPolicy.choose(queue("a", "b", index = 1), progress("b", 600_000L), null)).isNull()
    }

    @Test
    fun `the video before the current one does not replace the queue`() {
        val session = RestoredSessionPolicy.choose(queue("a", "b", index = 1), null, row("a", savedAt + 5_000L))

        assertThat(session?.video?.id).isEqualTo("b")
    }

    @Test
    fun `a video watched later elsewhere wins over an older queue`() {
        val session = RestoredSessionPolicy.choose(queue("a", "b"), progress("a", 90_000L), row("z", savedAt + 3_600_000L))

        assertThat(session?.video?.id).isEqualTo("z")
        assertThat(session?.queue).isNull()
    }

    @Test
    fun `a queue saved before the time was kept yields to history's newer video`() {
        val session = RestoredSessionPolicy.choose(queue("a", "b", savedAtMs = 0L), null, row("z", savedAt))

        assertThat(session?.video?.id).isEqualTo("z")
    }

    @Test
    fun `a file on the device is left to history`() {
        assertThat(RestoredSessionPolicy.choose(queue("local_4", "local_5"), null, null)).isNull()
    }

    @Test
    fun `without a queue the last unfinished video comes back alone`() {
        val session = RestoredSessionPolicy.choose(null, null, row("a", savedAt))

        assertThat(session?.video?.id).isEqualTo("a")
        assertThat(session?.positionMs).isEqualTo(120_000L)
        assertThat(RestoredSessionPolicy.choose(null, null, null)).isNull()
    }
}
