package io.github.aedev.flow.ui.components.shared

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Sideways travel before a press on the bar becomes a drag; YouTube's watch player uses the same. */
private val DragStartSlop = 5.dp

/** How far the thumb has to go before coming back to its start can call the drag off. */
private val CancelAway = 25.dp

/** How close to its start the thumb has to come back to offer that. */
private val CancelBack = 20.dp

/**
 * Touch handling for [MediaSeekBar] when it drags from the playhead (#2823): a press only grabs the
 * bar, a sideways drag moves the thumb by the finger's travel ([RelativeScrub]), and a tap seeks
 * nowhere.
 *
 * It sits in front of the bar rather than inside it because Material's `Slider` moves to the press
 * on its own and has no way to turn that off (`sliderTapModifier` is internal in material3
 * 1.5.0-rc01). The `Slider` stays underneath for keys and accessibility, which should stay absolute.
 * [trackInset] is the part of the width the thumb's travel does not cover.
 */
internal fun Modifier.relativeSeekDrag(
    value: () -> Float,
    trackInset: Dp,
    interactionSource: MutableInteractionSource,
    onScrub: (Float) -> Unit,
    onScrubFinished: () -> Unit,
    onCancelArmedChange: (Boolean) -> Unit,
): Modifier =
    pointerInput(interactionSource) {
        val slopPx = DragStartSlop.toPx()
        val awayPx = CancelAway.toPx()
        val backPx = CancelBack.toPx()
        val insetPx = trackInset.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val press = PressInteraction.Press(down.position)
            interactionSource.tryEmit(press)
            var drag: DragInteraction.Start? = null
            var scrub: RelativeScrub? = null
            var armed = false
            var lastMs = down.uptimeMillis
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    lastMs = change.uptimeMillis
                    if (!change.pressed) {
                        // A tap on the bar is the bar's, so it neither seeks nor reaches the video's tap.
                        change.consume()
                        break
                    }
                    // Fine scrubbing claims a pull up from the outer pass; the drag ends there.
                    if (change.isConsumed) break
                    var active = scrub
                    if (active == null) {
                        val travel = change.position - down.position
                        if (RelativeScrub.leavesBar(travel.x, travel.y, slopPx)) break
                        if (!RelativeScrub.startsDrag(travel.x, travel.y, slopPx)) continue
                        active = RelativeScrub(value(), down.position.x, awayPx, backPx)
                        scrub = active
                        drag = DragInteraction.Start().also { interactionSource.tryEmit(it) }
                    }
                    onScrub(active.fractionAt(change.position.x, size.width - insetPx, change.uptimeMillis))
                    if (active.cancelArmed != armed) {
                        armed = active.cancelArmed
                        onCancelArmedChange(armed)
                    }
                    change.consume()
                }
            } finally {
                interactionSource.tryEmit(PressInteraction.Release(press))
                drag?.let { interactionSource.tryEmit(DragInteraction.Stop(it)) }
                scrub?.let { finished ->
                    if (finished.cancelsAt(lastMs)) onScrub(finished.startFraction)
                    if (armed) onCancelArmedChange(false)
                    onScrubFinished()
                }
            }
        }
    }
