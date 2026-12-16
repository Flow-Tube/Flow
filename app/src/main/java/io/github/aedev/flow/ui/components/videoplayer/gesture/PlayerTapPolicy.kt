package io.github.aedev.flow.ui.components.videoplayer.gesture

import io.github.aedev.flow.data.local.ControlsShowDelay

internal enum class PlayerTapUp { CONTINUE_SEEK, SHOW_CONTROLS, SHOW_AFTER_DELAY, SHOW_AFTER_WINDOW, HIDE_CONTROLS }

/**
 * What a tap on the player does, decided the moment the finger lifts. Hiding happens then. Showing
 * waits as long as the [ControlsShowDelay] asks (#2254): not at all, a fixed delay that a second tap
 * cancels, or until the double-tap window closes, so the first tap of a double tap never flashes the
 * controls (#2751). An edge tap opens no window, so it shows them at once whatever the delay.
 *
 * A double tap that follows still seeks or toggles playback, because the tap shield hands the
 * second tap to the player while the window is open.
 */
internal object PlayerTapPolicy {
    fun onTapUp(
        zone: TapZone,
        controlsShown: Boolean,
        seekBackActive: Boolean,
        seekForwardActive: Boolean,
        showDelay: ControlsShowDelay = ControlsShowDelay.INSTANT,
    ): PlayerTapUp =
        when {
            zone == TapZone.BACK && seekBackActive -> PlayerTapUp.CONTINUE_SEEK
            zone == TapZone.FORWARD && seekForwardActive -> PlayerTapUp.CONTINUE_SEEK
            controlsShown -> PlayerTapUp.HIDE_CONTROLS
            zone == TapZone.EDGE -> PlayerTapUp.SHOW_CONTROLS
            else -> reveal(showDelay)
        }

    private fun reveal(delay: ControlsShowDelay): PlayerTapUp =
        when (delay) {
            ControlsShowDelay.INSTANT -> PlayerTapUp.SHOW_CONTROLS
            ControlsShowDelay.SHORT, ControlsShowDelay.MEDIUM -> PlayerTapUp.SHOW_AFTER_DELAY
            ControlsShowDelay.DOUBLE_TAP -> PlayerTapUp.SHOW_AFTER_WINDOW
        }

    /**
     * A seeking double tap plays over a clear picture, so controls its first tap revealed go again. A
     * centre double tap toggles playback and leaves the controls as its first tap set them.
     */
    fun hidesControlsOnDoubleTap(
        zone: TapZone,
        revealedByFirstTap: Boolean,
    ): Boolean = revealedByFirstTap && zone != TapZone.CENTER
}
