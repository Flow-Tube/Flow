package io.github.aedev.flow.ui.components.videoplayer.gesture

internal enum class PlayerTapUp { CONTINUE_SEEK, SHOW_CONTROLS, SHOW_AFTER_WINDOW, HIDE_CONTROLS }

/**
 * What a tap on the player does, decided the moment the finger lifts. Hiding happens then. Showing
 * happens then too, unless [onTapUp] is asked to wait for a double tap: the reveal then waits for
 * the double-tap window to close, so the first tap of a double tap never flashes the controls
 * (#2751). An edge tap opens no window, so it shows them at once either way.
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
        waitForDoubleTap: Boolean = false,
    ): PlayerTapUp =
        when {
            zone == TapZone.BACK && seekBackActive -> PlayerTapUp.CONTINUE_SEEK
            zone == TapZone.FORWARD && seekForwardActive -> PlayerTapUp.CONTINUE_SEEK
            !controlsShown && waitForDoubleTap && zone != TapZone.EDGE -> PlayerTapUp.SHOW_AFTER_WINDOW
            !controlsShown -> PlayerTapUp.SHOW_CONTROLS
            else -> PlayerTapUp.HIDE_CONTROLS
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
