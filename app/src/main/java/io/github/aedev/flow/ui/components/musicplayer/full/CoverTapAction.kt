package io.github.aedev.flow.ui.components.musicplayer.full

import io.github.aedev.flow.data.local.MusicCoverTap

/** What a tap on the full player's cover does. */
internal enum class CoverTapAction {
    FULLSCREEN,
    IMMERSIVE_ON,
    IMMERSIVE_OFF,
}

/**
 * The cover tap's action, or null when it does nothing. A music video showing there takes no tap. A player a tap
 * switched to Immersive goes back on the next tap whatever the setting says now; one that is already Immersive by
 * choice has nothing to switch to.
 */
internal fun coverTapAction(
    tap: MusicCoverTap,
    videoShowing: Boolean,
    immersive: Boolean,
    immersiveByTap: Boolean,
): CoverTapAction? =
    when {
        videoShowing -> null
        immersiveByTap -> CoverTapAction.IMMERSIVE_OFF
        tap == MusicCoverTap.FULLSCREEN -> CoverTapAction.FULLSCREEN
        tap == MusicCoverTap.IMMERSIVE && !immersive -> CoverTapAction.IMMERSIVE_ON
        else -> null
    }
