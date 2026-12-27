package io.github.aedev.flow.ui.components.videoplayer.gesture

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sign

/** How many touch slops more the fingers must spread or close than travel together before a pinch is called. */
private const val PINCH_SLOPS = 2f

/** What a two-finger gesture has shown itself to be so far, while the two-finger speed swipe is on. */
internal enum class TwoFingerMove { Undecided, SpeedSwipe, Pinch }

/**
 * What a two-finger gesture is once it has [moved] past touch slop. Without the speed swipe ([swipeOn])
 * or on a zoomed-in picture ([scale]) every movement is a pinch or pan, as it always was; otherwise
 * [classifyTwoFinger] decides.
 */
internal fun twoFingerMove(
    moved: Boolean,
    swipeOn: Boolean,
    scale: Float,
    first: Offset,
    second: Offset,
    spanChange: Float,
    slop: Float,
): TwoFingerMove =
    when {
        !moved -> TwoFingerMove.Undecided
        !swipeOn || scale > ZOOM_RESET_THRESHOLD -> TwoFingerMove.Pinch
        else -> classifyTwoFinger(first, second, spanChange, slop)
    }

/**
 * Reads a two-finger gesture from each finger's own travel since both were down ([first], [second])
 * and the change in the distance between them ([spanChange]), against touch [slop].
 *
 * A speed swipe is both fingers moving up or down together: the travel they share vertically passes
 * slop and beats both their sideways travel and the span change. A pinch is the fingers moving in
 * opposite directions, a shared sideways drag, or a span change that outgrows the shared vertical
 * travel by [PINCH_SLOPS] slops. Anything in between waits for more movement, so one finger leading
 * the other or the fingers drifting apart a little no longer settles a swipe as a pinch.
 */
internal fun classifyTwoFinger(
    first: Offset,
    second: Offset,
    spanChange: Float,
    slop: Float,
): TwoFingerMove {
    val sharedY = if (first.y.sign == second.y.sign) min(abs(first.y), abs(second.y)) else 0f
    val sideways = abs(first.x + second.x) / 2f
    val apart =
        first.getDistance() > slop &&
            second.getDistance() > slop &&
            first.x * second.x + first.y * second.y < 0f
    return when {
        sharedY > slop && sharedY > sideways && sharedY > abs(spanChange) -> TwoFingerMove.SpeedSwipe
        apart -> TwoFingerMove.Pinch
        sideways > slop && sideways >= sharedY -> TwoFingerMove.Pinch
        abs(spanChange) - sharedY > PINCH_SLOPS * slop -> TwoFingerMove.Pinch
        else -> TwoFingerMove.Undecided
    }
}
