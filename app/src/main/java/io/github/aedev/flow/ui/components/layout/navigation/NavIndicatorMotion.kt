package io.github.aedev.flow.ui.components.layout.navigation

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.launch

/** A bar's one indicator, between [start] and [end] in whatever unit the bar draws it in. Read in draw only. */
@Stable
internal class TravellingSpan(
    initialStart: Float,
    initialEnd: Float,
) {
    internal val startEdge = Animatable(initialStart)
    internal val endEdge = Animatable(initialEnd)

    val start: Float get() = startEdge.value
    val end: Float get() = endEdge.value
}

/**
 * The indicator moving to [targetStart]..[targetEnd]. Its front edge leads on the fast spring and its back edge
 * follows on the default one, so it stretches on the way.
 */
@Composable
internal fun rememberTravellingSpan(
    targetStart: Float,
    targetEnd: Float,
): TravellingSpan {
    val motion = MaterialTheme.motionScheme
    val span = remember { TravellingSpan(targetStart, targetEnd) }
    LaunchedEffect(targetStart, targetEnd) {
        val forward = targetStart > span.start
        launch { span.startEdge.animateTo(targetStart, if (forward) motion.defaultSpatialSpec() else motion.fastSpatialSpec()) }
        launch { span.endEdge.animateTo(targetEnd, if (forward) motion.fastSpatialSpec() else motion.defaultSpatialSpec()) }
    }
    return span
}

/** Which item a drag along a bar is over, or -1 while no drag is under way. */
@Stable
internal class NavScrubState {
    var hover by mutableIntStateOf(-1)
        internal set
    var scrubbing by mutableStateOf(false)
        internal set
}

/**
 * Dragging along a bar scrubs across its items, ticking on each, and opens the one under the finger on
 * release. [itemAt] maps a distance from the bar's start edge to an item.
 */
@Composable
internal fun rememberNavScrubModifier(
    state: NavScrubState,
    enabled: Boolean,
    itemAt: (fromStart: Float, width: Int) -> Int,
    onSelect: (Int) -> Unit,
): Modifier {
    val haptics = LocalHapticFeedback.current
    val ltr by rememberUpdatedState(LocalLayoutDirection.current == LayoutDirection.Ltr)
    val currentItemAt by rememberUpdatedState(itemAt)
    val currentSelect by rememberUpdatedState(onSelect)
    if (!enabled) return Modifier
    return Modifier.pointerInput(state) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val drag =
                awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                    ?: return@awaitEachGesture

            fun hoverAt(x: Float) {
                val index = currentItemAt(if (ltr) x else size.width - x, size.width)
                if (index != state.hover) {
                    state.hover = index
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                }
            }
            state.scrubbing = true
            var chosen = -1
            val finished =
                try {
                    hoverAt(drag.position.x)
                    horizontalDrag(drag.id) { change ->
                        change.consume()
                        hoverAt(change.position.x)
                    }.also { chosen = state.hover }
                } finally {
                    state.hover = -1
                    state.scrubbing = false
                }
            if (finished && chosen >= 0) {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                currentSelect(chosen)
            }
        }
    }
}
