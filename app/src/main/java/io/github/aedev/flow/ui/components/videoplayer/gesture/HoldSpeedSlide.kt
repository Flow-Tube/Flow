package io.github.aedev.flow.ui.components.videoplayer.gesture

import androidx.compose.ui.geometry.Offset
import io.github.aedev.flow.ui.components.shared.MAX_SLIDER_PLAYBACK_SPEED
import io.github.aedev.flow.ui.components.shared.MIN_PLAYBACK_SPEED
import io.github.aedev.flow.ui.components.shared.PlayerSpeedSwipe
import kotlin.math.abs
import kotlin.math.sign

/**
 * A sideways slide during a press-and-hold, stepping the held speed from [startSpeed] (#2477).
 *
 * Nothing moves until the finger has travelled [deadZonePx] sideways, so a resting finger never
 * changes the speed. Past that, one [step] for every [stepTravelPx], on the speed swipe's step grid.
 * Forward is to the right, or to the left when [isRtl]. Vertical travel is ignored, which keeps a
 * hold from ever reading as a swipe (#2185), and a live stream stays at its speed.
 */
internal class HoldSpeedSlide(
    val startSpeed: Float,
    private val step: Float,
    private val isLive: Boolean,
    private val isRtl: Boolean,
    private val deadZonePx: Float,
    private val stepTravelPx: Float,
) {
    private var engaged = false
    private var anchorSpeed = startSpeed
    private var anchorTravel = 0f

    var speed = startSpeed
        private set

    /** Moves to [travel] from where the hold started. Returns the new speed when it changed, otherwise null. */
    fun moveTo(travel: Offset): Float? {
        if (isLive) return null
        val forward = if (isRtl) -travel.x else travel.x
        if (!engaged) {
            if (abs(forward) < deadZonePx) return null
            engaged = true
            anchorTravel = sign(forward) * deadZonePx
        }
        val sinceAnchor = forward - anchorTravel
        val next =
            PlayerSpeedSwipe.speedFor(
                startSpeed = anchorSpeed,
                travelUpPx = sinceAnchor,
                stepTravelPx = stepTravelPx,
                step = step,
                minSpeed = MIN_PLAYBACK_SPEED,
                maxSpeed = MAX_SLIDER_PLAYBACK_SPEED,
            )
        // Travel past either end is not banked, so turning back moves the speed after one step.
        if ((next == MAX_SLIDER_PLAYBACK_SPEED && sinceAnchor > 0f) || (next == MIN_PLAYBACK_SPEED && sinceAnchor < 0f)) {
            anchorSpeed = next
            anchorTravel = forward
        }
        if (next == speed) return null
        speed = next
        return next
    }
}
