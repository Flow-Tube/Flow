package io.github.aedev.flow.ui.screens.library

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.localmedia.LocalMediaItem
import org.junit.Test

class LocalSelectionToolbarTest {
    private fun item(id: Long) =
        LocalMediaItem(id = id, isVideo = true, contentUri = "", title = "$id", durationMs = 0, sizeBytes = 0, dateAddedMs = 0)

    @Test
    fun `a filter that hides selected files drops them from the selection`() {
        val selected = setOf(item(1).mediaId, item(2).mediaId, item(3).mediaId)

        assertThat(visibleSelection(selected, listOf(item(1), item(3)))).containsExactly(item(1).mediaId, item(3).mediaId)
    }

    @Test
    fun `a selection that is all on screen stays the same set`() {
        val selected = setOf(item(1).mediaId)

        assertThat(visibleSelection(selected, listOf(item(1), item(2)))).isSameInstanceAs(selected)
    }
}
