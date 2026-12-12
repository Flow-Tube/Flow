package io.github.aedev.flow.ui.components.videoplayer.gesture

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PlayerTapPolicyTest {
    @Test
    fun `a tap on hidden controls shows them`() {
        TapZone.entries.forEach { zone ->
            assertThat(tapUp(zone, controlsShown = false)).isEqualTo(PlayerTapUp.SHOW_CONTROLS)
        }
    }

    @Test
    fun `a tap on shown controls hides them at once`() {
        TapZone.entries.forEach { zone ->
            assertThat(tapUp(zone, controlsShown = true)).isEqualTo(PlayerTapUp.HIDE_CONTROLS)
        }
    }

    @Test
    fun `a tap on the side of a running seek adds to it`() {
        assertThat(tapUp(TapZone.BACK, controlsShown = true, seekBackActive = true)).isEqualTo(PlayerTapUp.CONTINUE_SEEK)
        assertThat(tapUp(TapZone.FORWARD, controlsShown = false, seekForwardActive = true)).isEqualTo(PlayerTapUp.CONTINUE_SEEK)
    }

    @Test
    fun `a tap on the other side of a running seek is an ordinary tap`() {
        assertThat(tapUp(TapZone.FORWARD, controlsShown = false, seekBackActive = true)).isEqualTo(PlayerTapUp.SHOW_CONTROLS)
        assertThat(tapUp(TapZone.CENTER, controlsShown = true, seekForwardActive = true)).isEqualTo(PlayerTapUp.HIDE_CONTROLS)
    }

    @Test
    fun `waiting for a double tap holds the reveal until the window closes`() {
        listOf(TapZone.BACK, TapZone.CENTER, TapZone.FORWARD).forEach { zone ->
            assertThat(tapUp(zone, controlsShown = false, waitForDoubleTap = true)).isEqualTo(PlayerTapUp.SHOW_AFTER_WINDOW)
        }
    }

    @Test
    fun `waiting for a double tap still shows at once on the edge and hides at once`() {
        assertThat(tapUp(TapZone.EDGE, controlsShown = false, waitForDoubleTap = true)).isEqualTo(PlayerTapUp.SHOW_CONTROLS)
        TapZone.entries.forEach { zone ->
            assertThat(tapUp(zone, controlsShown = true, waitForDoubleTap = true)).isEqualTo(PlayerTapUp.HIDE_CONTROLS)
        }
    }

    @Test
    fun `waiting for a double tap never delays a running seek`() {
        assertThat(tapUp(TapZone.FORWARD, controlsShown = false, seekForwardActive = true, waitForDoubleTap = true))
            .isEqualTo(PlayerTapUp.CONTINUE_SEEK)
    }

    @Test
    fun `a side double tap hides the controls its first tap revealed`() {
        assertThat(PlayerTapPolicy.hidesControlsOnDoubleTap(TapZone.BACK, revealedByFirstTap = true)).isTrue()
        assertThat(PlayerTapPolicy.hidesControlsOnDoubleTap(TapZone.FORWARD, revealedByFirstTap = true)).isTrue()
    }

    @Test
    fun `a centre double tap leaves the controls as the first tap set them`() {
        assertThat(PlayerTapPolicy.hidesControlsOnDoubleTap(TapZone.CENTER, revealedByFirstTap = true)).isFalse()
    }

    @Test
    fun `a double tap after a hiding tap changes nothing`() {
        TapZone.entries.forEach { zone ->
            assertThat(PlayerTapPolicy.hidesControlsOnDoubleTap(zone, revealedByFirstTap = false)).isFalse()
        }
    }

    private fun tapUp(
        zone: TapZone,
        controlsShown: Boolean,
        seekBackActive: Boolean = false,
        seekForwardActive: Boolean = false,
        waitForDoubleTap: Boolean = false,
    ): PlayerTapUp = PlayerTapPolicy.onTapUp(zone, controlsShown, seekBackActive, seekForwardActive, waitForDoubleTap)
}
