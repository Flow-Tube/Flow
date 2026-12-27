package io.github.aedev.flow.ui.components.videoplayer.gesture

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.ControlsShowDelay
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
            assertThat(tapUp(zone, controlsShown = false, showDelay = ControlsShowDelay.DOUBLE_TAP))
                .isEqualTo(PlayerTapUp.SHOW_AFTER_WINDOW)
        }
    }

    @Test
    fun `a fixed delay holds the reveal for that delay`() {
        listOf(ControlsShowDelay.SHORT, ControlsShowDelay.MEDIUM).forEach { delay ->
            listOf(TapZone.BACK, TapZone.CENTER, TapZone.FORWARD).forEach { zone ->
                assertThat(tapUp(zone, controlsShown = false, showDelay = delay)).isEqualTo(PlayerTapUp.SHOW_AFTER_DELAY)
            }
        }
    }

    @Test
    fun `no delay shows at once`() {
        TapZone.entries.forEach { zone ->
            assertThat(tapUp(zone, controlsShown = false, showDelay = ControlsShowDelay.INSTANT)).isEqualTo(PlayerTapUp.SHOW_CONTROLS)
        }
    }

    @Test
    fun `any delay still shows at once on the edge and hides at once`() {
        ControlsShowDelay.entries.forEach { delay ->
            assertThat(tapUp(TapZone.EDGE, controlsShown = false, showDelay = delay)).isEqualTo(PlayerTapUp.SHOW_CONTROLS)
            TapZone.entries.forEach { zone ->
                assertThat(tapUp(zone, controlsShown = true, showDelay = delay)).isEqualTo(PlayerTapUp.HIDE_CONTROLS)
            }
        }
    }

    @Test
    fun `a delay never holds up a running seek`() {
        ControlsShowDelay.entries.forEach { delay ->
            assertThat(tapUp(TapZone.FORWARD, controlsShown = false, seekForwardActive = true, showDelay = delay))
                .isEqualTo(PlayerTapUp.CONTINUE_SEEK)
        }
    }

    @Test
    fun `the fixed delays stay inside the stock double-tap window`() {
        listOf(ControlsShowDelay.SHORT, ControlsShowDelay.MEDIUM).forEach { delay ->
            assertThat(delay.storedMs).isLessThan(STOCK_DOUBLE_TAP_TIMEOUT_MS)
        }
    }

    @Test
    fun `an unset delay follows the switch it replaced`() {
        assertThat(ControlsShowDelay.resolve(storedMs = null, waitForDoubleTap = null)).isEqualTo(ControlsShowDelay.DOUBLE_TAP)
        assertThat(ControlsShowDelay.resolve(storedMs = null, waitForDoubleTap = true)).isEqualTo(ControlsShowDelay.DOUBLE_TAP)
        assertThat(ControlsShowDelay.resolve(storedMs = null, waitForDoubleTap = false)).isEqualTo(ControlsShowDelay.INSTANT)
    }

    @Test
    fun `a stored delay wins over the old switch`() {
        ControlsShowDelay.entries.forEach { delay ->
            assertThat(ControlsShowDelay.resolve(storedMs = delay.storedMs, waitForDoubleTap = false)).isEqualTo(delay)
            assertThat(ControlsShowDelay.resolve(storedMs = delay.storedMs, waitForDoubleTap = true)).isEqualTo(delay)
        }
    }

    @Test
    fun `a stored value no option has falls back to the old switch`() {
        assertThat(ControlsShowDelay.resolve(storedMs = 150, waitForDoubleTap = false)).isEqualTo(ControlsShowDelay.INSTANT)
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
        showDelay: ControlsShowDelay = ControlsShowDelay.INSTANT,
    ): PlayerTapUp = PlayerTapPolicy.onTapUp(zone, controlsShown, seekBackActive, seekForwardActive, showDelay)

    private companion object {
        const val STOCK_DOUBLE_TAP_TIMEOUT_MS = 300
    }
}
