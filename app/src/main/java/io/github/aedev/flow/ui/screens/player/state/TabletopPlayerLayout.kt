package io.github.aedev.flow.ui.screens.player.state

import androidx.compose.material3.adaptive.Posture
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize

internal data class TabletopPlayerLayout(
    val width: Dp,
    val videoHeight: Dp,
    val controlsHeight: Dp,
) {
    val portraitVideo: Boolean get() = videoHeight > width
    val portraitControls: Boolean get() = controlsHeight > width
}

/** The immersive stage fills the window. A crease can be zero pixels tall, a hinge need not be. */
internal fun tabletopPlayerLayout(
    posture: Posture,
    window: DpSize,
    density: Density,
): TabletopPlayerLayout? {
    if (!posture.isTabletop) return null
    val hinge = posture.hingeList.firstOrNull { !it.isVertical && !it.isFlat }?.bounds ?: return null
    return with(density) {
        if (!hinge.isFinite || hinge.top <= 0f || hinge.bottom < hinge.top || hinge.bottom >= window.height.roundToPx()) return null
        TabletopPlayerLayout(width = window.width, videoHeight = hinge.top.toDp(), controlsHeight = window.height - hinge.bottom.toDp())
    }
}
