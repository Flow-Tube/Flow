package io.github.aedev.flow.data.video

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.video.downloader.request.toDownloadRequest
import io.github.aedev.flow.data.video.downloader.tags.DownloadKind
import org.junit.Test

class ChannelAutoDownloadTest {
    private fun pending(
        id: String,
        channelId: String = "c",
        at: Long = 0L,
        isShort: Boolean = false,
    ) = PendingChannelDownload(videoId = id, channelId = channelId, isShort = isShort, title = "t-$id", queuedAt = at)

    private fun request(quality: ChannelAutoDownloadQuality) =
        pending("v").toVideo().toDownloadRequest(audioOnly = quality.audioOnly, targetHeight = quality.targetHeight)

    @Test
    fun `each quality maps to the request the downloader reads`() {
        assertThat(request(ChannelAutoDownloadQuality.SAME_AS_DOWNLOADS).targetHeight).isNull()
        assertThat(request(ChannelAutoDownloadQuality.SAME_AS_DOWNLOADS).audioOnly).isFalse()
        assertThat(request(ChannelAutoDownloadQuality.BEST).targetHeight).isEqualTo(0)
        assertThat(request(ChannelAutoDownloadQuality.Q_2160P).targetHeight).isEqualTo(2160)
        assertThat(request(ChannelAutoDownloadQuality.Q_1440P).targetHeight).isEqualTo(1440)
        assertThat(request(ChannelAutoDownloadQuality.Q_1080P).targetHeight).isEqualTo(1080)
        assertThat(request(ChannelAutoDownloadQuality.Q_720P).targetHeight).isEqualTo(720)
        assertThat(request(ChannelAutoDownloadQuality.Q_480P).targetHeight).isEqualTo(480)
        assertThat(request(ChannelAutoDownloadQuality.AUDIO_ONLY).audioOnly).isTrue()
    }

    @Test
    fun `an unknown stored quality falls back to the download default`() {
        assertThat(ChannelAutoDownloadQuality.fromStorage(null)).isEqualTo(ChannelAutoDownloadQuality.SAME_AS_DOWNLOADS)
        assertThat(ChannelAutoDownloadQuality.fromStorage("nope")).isEqualTo(ChannelAutoDownloadQuality.SAME_AS_DOWNLOADS)
        assertThat(ChannelAutoDownloadQuality.fromStorage("Q_1080P")).isEqualTo(ChannelAutoDownloadQuality.Q_1080P)
    }

    @Test
    fun `a pending Short comes back as a Short download`() {
        val stored = PendingChannelDownloads.add(emptySet(), listOf(pending("s", isShort = true)))
        val video: Video = PendingChannelDownloads.decode(stored).single().toVideo()
        assertThat(video.isShort).isTrue()
        assertThat(video.toDownloadRequest().tags.kind).isEqualTo(DownloadKind.SHORT)
    }

    @Test
    fun `pending entries survive encoding and drop malformed ones`() {
        val entry = pending("a", at = 5L)
        val decoded = PendingChannelDownloads.decode(setOf(PendingChannelDownloads.encode(entry), "garbage", "{}"))
        assertThat(decoded).containsExactly(entry)
    }

    @Test
    fun `the pending list keeps one entry per video and only the newest entries`() {
        val first =
            PendingChannelDownloads.add(
                emptySet(),
                (1..PendingChannelDownloads.MAX_PENDING).map { pending("v$it", at = it.toLong()) },
            )
        val grown = PendingChannelDownloads.add(first, listOf(pending("new", at = 10_000L), pending("v5", at = 10_001L)))
        val ids = PendingChannelDownloads.decode(grown).map { it.videoId }
        assertThat(ids).hasSize(PendingChannelDownloads.MAX_PENDING)
        assertThat(ids).doesNotContain("v1")
        assertThat(ids.count { it == "v5" }).isEqualTo(1)
        assertThat(ids.takeLast(2)).containsExactly("new", "v5").inOrder()
    }

    @Test
    fun `removing drained entries leaves the rest`() {
        val stored = PendingChannelDownloads.add(emptySet(), listOf(pending("a"), pending("b")))
        assertThat(
            PendingChannelDownloads.decode(PendingChannelDownloads.remove(stored, setOf("a"))).map { it.videoId },
        ).containsExactly("b")
    }

    @Test
    fun `the drain queues nothing while the feature is off`() {
        assertThat(PendingChannelDownloads.toQueue(listOf(pending("a")), enabled = false, channels = setOf("c")) { false }).isEmpty()
    }

    @Test
    fun `the drain skips channels switched off and videos that already have a download row`() {
        val queued =
            PendingChannelDownloads.toQueue(
                listOf(pending("a"), pending("b", channelId = "gone"), pending("c")),
                enabled = true,
                channels = setOf("c"),
            ) { it == "c" }
        assertThat(queued.map { it.videoId }).containsExactly("a")
    }
}
