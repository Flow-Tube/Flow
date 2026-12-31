package io.github.aedev.flow.data.video.downloader.work

import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.entity.DownloadItemStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadFailureTest {
    @Test
    fun `each failure names what its notification says`() {
        assertEquals(R.string.download_failed_merge, DownloadFailure.MERGE.message)
        assertEquals(R.string.download_failed_too_long, DownloadFailure.TOO_LONG.message)
        assertEquals(R.string.download_failed_unreadable, DownloadFailure.UNREADABLE.message)
        assertEquals(R.string.download_failed_save, DownloadFailure.SAVE.message)
        assertEquals(R.string.download_status_failed, DownloadFailure.CRASHED.message)
    }

    @Test
    fun `fetch failures keep their old messages`() {
        assertEquals(R.string.download_failed_unavailable, FetchFailure.UNAVAILABLE.asDownloadFailure().message)
        assertEquals(R.string.download_failed_no_audio, FetchFailure.NO_COMPATIBLE_AUDIO.asDownloadFailure().message)
        assertEquals(R.string.download_failed_refused, FetchFailure.REFUSED.asDownloadFailure().message)
        assertEquals(R.string.download_failed_try_again, FetchFailure.NETWORK.asDownloadFailure().message)
        assertEquals(R.string.download_failed_try_again, FetchFailure.LENGTH_UNKNOWN.asDownloadFailure().message)
        assertEquals(R.string.download_failed_disk_full, FetchFailure.DISK_FULL.asDownloadFailure().message)
    }

    @Test
    fun `the failed update clears the merge step and carries the reason`() {
        val update = failedUpdate("abc", 7, DownloadFailure.MERGE)
        assertFalse(update.isMerging)
        assertEquals(DownloadItemStatus.FAILED, update.status)
        assertEquals(DownloadFailure.MERGE, update.failure)
        assertEquals(7, update.itemId)
    }

    @Test
    fun `a screen opened after a failure still reads its reason`() {
        val memory = DownloadFailureMemory()
        memory.record("abc", DownloadFailure.MERGE)
        memory.record("def", null)
        assertEquals(mapOf("abc" to DownloadFailure.MERGE), memory.snapshot())
    }

    @Test
    fun `a later update for the same download forgets the failure`() {
        val memory = DownloadFailureMemory()
        memory.record("abc", DownloadFailure.MERGE)
        memory.record("abc", null)
        assertNull(memory.snapshot()["abc"])
    }
}
