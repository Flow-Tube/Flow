package io.github.aedev.flow.ui.components.shared

import kotlin.math.abs
import kotlin.math.max

/**
 * One drag along a seek bar that moves the thumb by the finger's travel instead of to the finger,
 * the way YouTube's watch player drags its bar (#2823).
 *
 * Past either end of the track the anchor moves with the finger, so turning back moves the thumb at
 * once rather than after the finger has made up the distance it went past the end.
 *
 * Coming back near the start after going well away from it offers to call the drag off: [cancelArmed]
 * holds for [cancelWindowMs], and [cancelsAt] says whether letting go then should leave playback where
 * it was. Distances are pixels along the track, times milliseconds.
 */
internal class RelativeScrub(
    val startFraction: Float,
    anchorX: Float,
    private val cancelAwayPx: Float,
    private val cancelBackPx: Float,
    private val cancelWindowMs: Long = CANCEL_WINDOW_MS,
) {
    private var anchorX = anchorX
    private var anchorFraction = startFraction
    private var farthestPx = 0f
    private var armedAtMs = -1L

    val cancelArmed: Boolean get() = armedAtMs >= 0L

    fun fractionAt(
        x: Float,
        trackWidthPx: Float,
        nowMs: Long,
    ): Float {
        if (trackWidthPx <= 0f) return anchorFraction
        val raw = anchorFraction + (x - anchorX) / trackWidthPx
        val fraction =
            when {
                raw < 0f -> reanchor(x, 0f)
                raw > 1f -> reanchor(x, 1f)
                else -> raw
            }
        updateCancel(abs(fraction - startFraction) * trackWidthPx, nowMs)
        return fraction
    }

    fun cancelsAt(nowMs: Long): Boolean = cancelArmed && nowMs - armedAtMs <= cancelWindowMs

    private fun reanchor(
        x: Float,
        fraction: Float,
    ): Float {
        anchorX = x
        anchorFraction = fraction
        return fraction
    }

    private fun updateCancel(
        travelPx: Float,
        nowMs: Long,
    ) {
        farthestPx = max(farthestPx, travelPx)
        val back = farthestPx >= cancelAwayPx && travelPx <= cancelBackPx
        when {
            back && !cancelArmed -> {
                armedAtMs = nowMs
            }

            cancelArmed && (!back || nowMs - armedAtMs > cancelWindowMs) -> {
                armedAtMs = -1L
                farthestPx = travelPx
            }
        }
    }

    companion object {
        const val CANCEL_WINDOW_MS = 2_000L

        /** Whether a press that has moved by [dx], [dy] has become a sideways drag. */
        fun startsDrag(
            dx: Float,
            dy: Float,
            slopPx: Float,
        ): Boolean = abs(dx) > slopPx && abs(dx) >= abs(dy)

        /** Whether a press that has moved by [dx], [dy] has become something other than a drag along the bar. */
        fun leavesBar(
            dx: Float,
            dy: Float,
            slopPx: Float,
        ): Boolean = abs(dy) > slopPx && abs(dy) > abs(dx)
    }
}
