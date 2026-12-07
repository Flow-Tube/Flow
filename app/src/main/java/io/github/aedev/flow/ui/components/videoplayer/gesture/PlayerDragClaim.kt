package io.github.aedev.flow.ui.components.videoplayer.gesture

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * How far a finger has to travel before a sideways swipe on the video becomes a seek, and how far a
 * press may drift while it waits to become a hold for speed. They match, so a thumb that rolls a
 * little before the hold starts stays a hold instead of turning into a seek (#2644).
 */
internal val SeekClaimTravel = 24.dp

internal object PlayerDragClaim {
    /** Whether a sideways drag that has moved [travel] from its down may take the touch as a seek. */
    fun horizontalClaims(
        travel: Offset,
        claimPx: Float,
    ): Boolean = abs(travel.x) >= claimPx

    /** Whether a press that has drifted [travel] is still within [slopPx] of where it went down. */
    fun withinSlop(
        travel: Offset,
        slopPx: Float,
    ): Boolean = travel.getDistance() <= slopPx
}
