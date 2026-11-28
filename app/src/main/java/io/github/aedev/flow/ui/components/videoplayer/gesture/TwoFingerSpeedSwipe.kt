package io.github.aedev.flow.ui.components.videoplayer.gesture

import kotlin.math.abs

/** How much more the fingers must travel together than apart for a two-finger drag to read as a speed swipe. */
private const val TRAVEL_OVER_SPAN = 2f

/**
 * Whether a two-finger gesture that has just passed touch slop is a speed swipe rather than a pinch
 * or pan. It only is when the swipe is [available], the video is not zoomed in ([scale]), and both
 * fingers moved up or down together: the centroid travelled more vertically ([centroidDy]) than
 * sideways ([centroidDx]), and at least twice as far as the fingers spread or closed ([spanChange]).
 * The answer holds for the whole gesture.
 */
internal fun isTwoFingerSpeedSwipe(
    available: Boolean,
    scale: Float,
    centroidDx: Float,
    centroidDy: Float,
    spanChange: Float,
): Boolean =
    available &&
        scale <= ZOOM_RESET_THRESHOLD &&
        abs(centroidDy) > abs(centroidDx) &&
        abs(centroidDy) >= TRAVEL_OVER_SPAN * abs(spanChange)
