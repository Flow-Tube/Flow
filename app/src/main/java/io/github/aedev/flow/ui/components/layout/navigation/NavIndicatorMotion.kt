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
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.util.packFloats
import io.github.aedev.flow.ui.theme.NavigationMotion
import kotlinx.coroutines.launch
import kotlin.math.abs

// A thousandth of a tab: the default threshold of 0.01 would stop the indicator over a pixel short of its tab.
private const val TAB_POSITION_THRESHOLD = 0.001f

// A bouncing indicator a whole tab behind is 14% wider and 7% shorter.
private const val STRETCH = 0.14f
private const val SQUASH_SHARE = 0.5f

/**
 * A bar's one indicator, its edges at tab positions: 2.4 is 40% of the way from tab 2 to tab 3. The bar maps
 * them onto its tabs as they are laid out at that moment. Read in draw only.
 */
@Stable
internal class TravellingSpan(
    initial: Float,
) {
    internal val startEdge = Animatable(initial, TAB_POSITION_THRESHOLD)
    internal val endEdge = Animatable(initial, TAB_POSITION_THRESHOLD)
    internal val centre = Animatable(initial, TAB_POSITION_THRESHOLD)
    internal var target by mutableFloatStateOf(initial)
    internal var bouncy by mutableStateOf(false)

    val start: Float get() = if (bouncy) centre.value else startEdge.value
    val end: Float get() = if (bouncy) centre.value else endEdge.value

    /** How far a bouncing indicator trails its tab, 0 on it to 1 at a tab or more behind. */
    private val lag: Float get() = if (bouncy) abs(target - centre.value).coerceAtMost(1f) else 0f

    /** The width a bouncing indicator stretches to as it trails its tab, as a multiple of its own. */
    val widthScale: Float get() = 1f + STRETCH * lag

    /** The height it flattens to meanwhile, as a multiple of its own. */
    val heightScale: Float get() = 1f - STRETCH * SQUASH_SHARE * lag
}

/**
 * The indicator moving to tab [target]. Its front edge leads on the fast spring and its back edge follows on the
 * default one, so it stretches on the way. When [bouncy], it moves as one piece on a bouncier spring instead,
 * wider and flatter the further it trails its tab.
 */
@Composable
internal fun rememberTravellingSpan(
    target: Float,
    bouncy: Boolean = false,
): TravellingSpan {
    val motion = MaterialTheme.motionScheme
    val span = remember { TravellingSpan(target) }
    LaunchedEffect(target, bouncy) {
        span.target = target
        span.bouncy = bouncy
        if (bouncy) {
            span.startEdge.snapTo(target)
            span.endEdge.snapTo(target)
            span.centre.animateTo(target, NavigationMotion.TabHighlightBounce)
        } else {
            span.centre.snapTo(target)
            val forward = target > span.startEdge.value
            launch { span.startEdge.animateTo(target, if (forward) motion.defaultSpatialSpec() else motion.fastSpatialSpec()) }
            launch { span.endEdge.animateTo(target, if (forward) motion.fastSpatialSpec() else motion.defaultSpatialSpec()) }
        }
    }
    return span
}

/** The span from [start] to [end] widened about its middle by [scale], packed with [packFloats]. */
internal fun stretchSpan(
    start: Float,
    end: Float,
    scale: Float,
): Long {
    val middle = (start + end) / 2f
    val half = (end - start) / 2f * scale
    return packFloats(middle - half, middle + half)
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
