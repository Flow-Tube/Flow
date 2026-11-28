package io.github.aedev.flow.ui.components.videoplayer.info

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.ui.components.videoplayer.info.WatchAction.BACKGROUND
import io.github.aedev.flow.ui.components.videoplayer.info.WatchAction.COPY_AT_TIME
import io.github.aedev.flow.ui.components.videoplayer.info.WatchAction.COPY_LINK
import io.github.aedev.flow.ui.components.videoplayer.info.WatchAction.DOWNLOAD
import io.github.aedev.flow.ui.components.videoplayer.info.WatchAction.LIKE_DISLIKE
import io.github.aedev.flow.ui.components.videoplayer.info.WatchAction.NOTE
import io.github.aedev.flow.ui.components.videoplayer.info.WatchAction.SAVE
import io.github.aedev.flow.ui.components.videoplayer.info.WatchAction.SHARE
import org.junit.Test

class WatchActionOrderTest {
    @Test
    fun `the default is the order the row has always had`() {
        assertThat(WatchActionOrder.DEFAULT)
            .containsExactly(LIKE_DISLIKE, SAVE, DOWNLOAD, NOTE, BACKGROUND, SHARE, COPY_LINK, COPY_AT_TIME)
            .inOrder()
    }

    @Test
    fun `nothing saved means the default order with every button`() {
        assertThat(WatchActionOrder.resolve("", emptySet())).isEqualTo(WatchActionOrder.DEFAULT)
    }

    @Test
    fun `a saved order is kept`() {
        val saved = WatchActionOrder.DEFAULT.reversed()

        assertThat(WatchActionOrder.ordered(WatchActionOrder.serialize(saved))).isEqualTo(saved)
    }

    @Test
    fun `unknown and repeated names are dropped`() {
        val order = WatchActionOrder.ordered("SHARE, Gone,SHARE,,LIKE_DISLIKE")

        assertThat(order.first()).isEqualTo(SHARE)
        assertThat(order).containsExactlyElementsIn(WatchActionOrder.DEFAULT)
    }

    @Test
    fun `a button the saved order lacks joins after its default neighbour`() {
        val order = WatchActionOrder.ordered("SHARE,LIKE_DISLIKE,SAVE,DOWNLOAD,BACKGROUND,COPY_LINK,COPY_AT_TIME")

        assertThat(order)
            .containsExactly(SHARE, LIKE_DISLIKE, SAVE, DOWNLOAD, NOTE, BACKGROUND, COPY_LINK, COPY_AT_TIME)
            .inOrder()
    }

    @Test
    fun `a missing first button goes to the front`() {
        assertThat(WatchActionOrder.ordered("SAVE,DOWNLOAD,NOTE,BACKGROUND,SHARE,COPY_LINK,COPY_AT_TIME").first())
            .isEqualTo(LIKE_DISLIKE)
    }

    @Test
    fun `hidden buttons are left out and the rest keep their order`() {
        val saved = "SHARE,LIKE_DISLIKE,SAVE,DOWNLOAD,NOTE,BACKGROUND,COPY_LINK,COPY_AT_TIME"

        assertThat(WatchActionOrder.resolve(saved, setOf("SAVE", "COPY_LINK", "Gone")))
            .containsExactly(SHARE, LIKE_DISLIKE, DOWNLOAD, NOTE, BACKGROUND, COPY_AT_TIME)
            .inOrder()
    }

    @Test
    fun `every button can be hidden`() {
        val all = WatchAction.entries.map { it.name }.toSet()

        assertThat(WatchActionOrder.resolve("", all)).isEmpty()
    }

    @Test
    fun `a device file keeps background and share in the user's order`() {
        val actions = WatchActionOrder.resolve("SHARE,COPY_LINK,BACKGROUND", emptySet())

        assertThat(WatchActionOrder.forVideo(actions, notesAvailable = true, isDeviceFile = true))
            .containsExactly(SHARE, BACKGROUND)
            .inOrder()
    }

    @Test
    fun `a device file respects a hidden button`() {
        val actions = WatchActionOrder.resolve("", setOf("SHARE"))

        assertThat(WatchActionOrder.forVideo(actions, notesAvailable = false, isDeviceFile = true)).containsExactly(BACKGROUND)
    }

    @Test
    fun `the note button needs notes switched on`() {
        assertThat(WatchActionOrder.forVideo(WatchActionOrder.DEFAULT, notesAvailable = false, isDeviceFile = false))
            .doesNotContain(NOTE)
        assertThat(WatchActionOrder.forVideo(WatchActionOrder.DEFAULT, notesAvailable = true, isDeviceFile = false))
            .isEqualTo(WatchActionOrder.DEFAULT)
    }
}
