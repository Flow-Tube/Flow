package io.github.aedev.flow.ui.components.library

import io.github.aedev.flow.data.local.entity.DownloadItemStatus
import io.github.aedev.flow.data.video.downloader.work.DownloadWaitReason
import org.junit.Assert.assertEquals
import org.junit.Test

class ActiveDownloadStatusTest {
    @Test
    fun `a failed merge says failed, not merging`() {
        assertEquals(ActiveDownloadStatus.FAILED, activeDownloadStatus(DownloadItemStatus.FAILED, isMerging = true, waitingFor = null))
    }

    @Test
    fun `a cancelled run says cancelled even with the merge flag left`() {
        assertEquals(
            ActiveDownloadStatus.CANCELLED,
            activeDownloadStatus(DownloadItemStatus.CANCELLED, isMerging = true, waitingFor = null),
        )
    }

    @Test
    fun `a running merge says merging`() {
        assertEquals(
            ActiveDownloadStatus.MERGING,
            activeDownloadStatus(DownloadItemStatus.DOWNLOADING, isMerging = true, waitingFor = null),
        )
    }

    @Test
    fun `waits, queue, pause and progress keep their order`() {
        assertEquals(
            ActiveDownloadStatus.WAITING_NETWORK,
            activeDownloadStatus(DownloadItemStatus.PENDING, isMerging = false, waitingFor = DownloadWaitReason.NETWORK),
        )
        assertEquals(
            ActiveDownloadStatus.WAITING_STORAGE,
            activeDownloadStatus(DownloadItemStatus.PENDING, isMerging = false, waitingFor = DownloadWaitReason.STORAGE),
        )
        assertEquals(ActiveDownloadStatus.QUEUED, activeDownloadStatus(DownloadItemStatus.PENDING, isMerging = false, waitingFor = null))
        assertEquals(ActiveDownloadStatus.PAUSED, activeDownloadStatus(DownloadItemStatus.PAUSED, isMerging = false, waitingFor = null))
        assertEquals(
            ActiveDownloadStatus.PROGRESS,
            activeDownloadStatus(DownloadItemStatus.DOWNLOADING, isMerging = false, waitingFor = null),
        )
    }
}
