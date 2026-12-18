package io.github.aedev.flow.ui.components.videoplayer.info

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.ui.components.videoplayer.info.WatchAction.BACKGROUND
import io.github.aedev.flow.ui.components.videoplayer.info.WatchAction.COPY_AT_TIME
import io.github.aedev.flow.ui.components.videoplayer.info.WatchAction.COPY_LINK
import io.github.aedev.flow.ui.components.videoplayer.info.WatchAction.DOWNLOAD
import io.github.aedev.flow.ui.components.videoplayer.info.WatchAction.LIKE_DISLIKE
import io.github.aedev.flow.ui.components.videoplayer.info.WatchAction.NOTE
import io.github.aedev.flow.ui.components.videoplayer.info.WatchAction.REPORT_AI
import io.github.aedev.flow.ui.components.videoplayer.info.WatchAction.SAVE
import io.github.aedev.flow.ui.components.videoplayer.info.WatchAction.SHARE
import io.github.aedev.flow.ui.components.videoplayer.info.WatchAction.WATCHED
import org.junit.Test

class WatchActionOrderTest {
    @Test
    fun `the default puts sharing ahead of background and note`() {
        assertThat(WatchActionOrder.DEFAULT)
            .containsExactly(LIKE_DISLIKE, SAVE, DOWNLOAD, WATCHED, SHARE, COPY_LINK, COPY_AT_TIME, BACKGROUND, NOTE, REPORT_AI)
            .inOrder()
    }

    @Test
    fun `the legacy default is the order the row had before`() {
        assertThat(WatchActionOrder.LEGACY_DEFAULT)
            .containsExactly(LIKE_DISLIKE, SAVE, DOWNLOAD, WATCHED, NOTE, BACKGROUND, SHARE, COPY_LINK, COPY_AT_TIME, REPORT_AI)
            .inOrder()
    }

    @Test
    fun `both defaults hold every button once`() {
        assertThat(WatchActionOrder.DEFAULT).containsExactlyElementsIn(WatchAction.entries)
        assertThat(WatchActionOrder.LEGACY_DEFAULT).containsExactlyElementsIn(WatchAction.entries)
    }

    @Test
    fun `the legacy order survives a save and a read`() {
        assertThat(WatchActionOrder.ordered(WatchActionOrder.serialize(WatchActionOrder.LEGACY_DEFAULT)))
            .isEqualTo(WatchActionOrder.LEGACY_DEFAULT)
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
            .containsExactly(SHARE, LIKE_DISLIKE, SAVE, DOWNLOAD, WATCHED, BACKGROUND, NOTE, REPORT_AI, COPY_LINK, COPY_AT_TIME)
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
            .containsExactly(SHARE, LIKE_DISLIKE, DOWNLOAD, WATCHED, NOTE, REPORT_AI, BACKGROUND, COPY_AT_TIME)
            .inOrder()
    }

    @Test
    fun `every button can be hidden`() {
        val all = WatchAction.entries.map { it.name }.toSet()

        assertThat(WatchActionOrder.resolve("", all)).isEmpty()
    }

    @Test
    fun `a device file keeps like, background and share in the user's order`() {
        val actions = WatchActionOrder.resolve("SHARE,COPY_LINK,BACKGROUND,LIKE_DISLIKE", emptySet())

        assertThat(WatchActionOrder.forVideo(actions, notesAvailable = true, isDeviceFile = true))
            .containsExactly(SHARE, BACKGROUND, LIKE_DISLIKE)
            .inOrder()
    }

    @Test
    fun `a device file respects a hidden button`() {
        val actions = WatchActionOrder.resolve("", setOf("SHARE", "LIKE_DISLIKE"))

        assertThat(WatchActionOrder.forVideo(actions, notesAvailable = false, isDeviceFile = true)).containsExactly(BACKGROUND)
    }

    @Test
    fun `the note button needs notes switched on`() {
        assertThat(WatchActionOrder.forVideo(WatchActionOrder.DEFAULT, notesAvailable = false, isDeviceFile = false))
            .doesNotContain(NOTE)
        assertThat(
            WatchActionOrder.forVideo(WatchActionOrder.DEFAULT, notesAvailable = true, isDeviceFile = false, aiReportAvailable = true),
        ).isEqualTo(WatchActionOrder.DEFAULT)
    }

    @Test
    fun `report AI shows only while reporting is on`() {
        assertThat(WatchActionOrder.forVideo(WatchActionOrder.DEFAULT, notesAvailable = true, isDeviceFile = false))
            .doesNotContain(REPORT_AI)
        assertThat(
            WatchActionOrder.forVideo(WatchActionOrder.DEFAULT, notesAvailable = true, isDeviceFile = false, aiReportAvailable = true),
        ).contains(REPORT_AI)
        assertThat(WatchActionOrder.available(WatchActionOrder.DEFAULT, aiReportEnabled = false)).doesNotContain(REPORT_AI)
    }

    @Test
    fun `a device file never offers report AI`() {
        assertThat(
            WatchActionOrder.forVideo(WatchActionOrder.DEFAULT, notesAvailable = true, isDeviceFile = true, aiReportAvailable = true),
        ).doesNotContain(REPORT_AI)
    }

    @Test
    fun `an order saved before report AI existed gets it after note`() {
        val order = WatchActionOrder.ordered("SHARE,LIKE_DISLIKE,SAVE,DOWNLOAD,BACKGROUND,COPY_LINK,COPY_AT_TIME,NOTE")

        assertThat(order.last()).isEqualTo(REPORT_AI)
    }

    @Test
    fun `report AI follows note wherever the user moved it`() {
        val order = WatchActionOrder.ordered("NOTE,LIKE_DISLIKE,SAVE,DOWNLOAD,BACKGROUND,SHARE,COPY_LINK,COPY_AT_TIME")

        assertThat(order.take(2)).containsExactly(NOTE, REPORT_AI).inOrder()
    }

    @Test
    fun `one share button drops both copy buttons and keeps the rest in order`() {
        assertThat(WatchActionOrder.withShare(WatchActionOrder.DEFAULT, combineShare = true))
            .containsExactly(LIKE_DISLIKE, SAVE, DOWNLOAD, WATCHED, SHARE, BACKGROUND, NOTE, REPORT_AI)
            .inOrder()
        assertThat(WatchActionOrder.withShare(WatchActionOrder.DEFAULT, combineShare = false)).isEqualTo(WatchActionOrder.DEFAULT)
    }

    @Test
    fun `reordering the shown buttons keeps the hidden ones in their slots`() {
        val all = listOf(LIKE_DISLIKE, SAVE, SHARE, COPY_LINK, BACKGROUND, COPY_AT_TIME, NOTE)
        val shown = listOf(SHARE, LIKE_DISLIKE, NOTE, SAVE, BACKGROUND)

        assertThat(WatchActionOrder.reorderShown(all, shown))
            .containsExactly(SHARE, LIKE_DISLIKE, NOTE, COPY_LINK, SAVE, COPY_AT_TIME, BACKGROUND)
            .inOrder()
    }

    @Test
    fun `reordering every button is the new order itself`() {
        val shown = WatchActionOrder.DEFAULT.reversed()

        assertThat(WatchActionOrder.reorderShown(WatchActionOrder.DEFAULT, shown)).isEqualTo(shown)
    }

    @Test
    fun `report AI left out of the list keeps its place`() {
        val all = WatchActionOrder.DEFAULT
        val shown = WatchActionOrder.available(all, aiReportEnabled = false).reversed()

        assertThat(WatchActionOrder.reorderShown(all, shown).last()).isEqualTo(REPORT_AI)
    }

    @Test
    fun `an order saved before mark watched existed gets it after download`() {
        val order = WatchActionOrder.ordered("SHARE,LIKE_DISLIKE,SAVE,DOWNLOAD,BACKGROUND,COPY_LINK,COPY_AT_TIME,NOTE,REPORT_AI")

        assertThat(order.indexOf(WATCHED)).isEqualTo(order.indexOf(DOWNLOAD) + 1)
    }

    @Test
    fun `mark watched leaves the row when the video cannot be marked`() {
        assertThat(
            WatchActionOrder.forVideo(WatchActionOrder.DEFAULT, notesAvailable = true, isDeviceFile = false, markWatchedAvailable = false),
        ).doesNotContain(WATCHED)
        assertThat(WatchActionOrder.forVideo(WatchActionOrder.DEFAULT, notesAvailable = true, isDeviceFile = true)).doesNotContain(WATCHED)
    }
}
