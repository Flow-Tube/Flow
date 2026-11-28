package io.github.aedev.flow.ui.components.videoplayer.gesture

internal enum class PlayerTapUp { CONTINUE_SEEK, SHOW_CONTROLS, HIDE_CONTROLS }

/**
 * What a tap on the player does, decided the moment the finger lifts: showing and hiding both
 * happen then, so neither waits for the double-tap window to close.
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
    ): PlayerTapUp =
        when {
            zone == TapZone.BACK && seekBackActive -> PlayerTapUp.CONTINUE_SEEK
            zone == TapZone.FORWARD && seekForwardActive -> PlayerTapUp.CONTINUE_SEEK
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
