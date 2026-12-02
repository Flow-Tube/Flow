package io.github.aedev.flow.data.video.downloader.work

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MergeFailurePartsTest {
    @Test
    fun `a merge that fails after fetching keeps the parts for Retry`() {
        assertTrue(keepPartsAfterMergeFailure(bytesFetchedThisRun = 1L))
        assertTrue(keepPartsAfterMergeFailure(bytesFetchedThisRun = 250_000_000L))
    }

    @Test
    fun `a retry that only re-merged the kept parts drops them`() {
        assertFalse(keepPartsAfterMergeFailure(bytesFetchedThisRun = 0L))
    }
}
