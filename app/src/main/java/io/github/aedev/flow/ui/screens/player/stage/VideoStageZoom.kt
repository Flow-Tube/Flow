package io.github.aedev.flow.ui.screens.player.stage

import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import io.github.aedev.flow.data.local.PinchZoomMode
import io.github.aedev.flow.ui.components.shared.SpeedSwipeDrag
import io.github.aedev.flow.ui.components.videoplayer.gesture.ZoomDetent
import io.github.aedev.flow.ui.components.videoplayer.gesture.videoPlayerZoom
import io.github.aedev.flow.ui.screens.player.state.PlayerResizeMode
import io.github.aedev.flow.ui.screens.player.state.PlayerScreenState
import io.github.aedev.flow.ui.screens.player.state.pinchResizeTarget
import kotlinx.coroutines.CoroutineScope

/** Whether a pinch may transform the picture at all under [mode]. */
internal fun pinchTransforms(mode: PinchZoomMode): Boolean = mode != PinchZoomMode.OFF

/** Whether a pinch may shrink the picture below fit: only a fitted, flat one, and only when [mode] allows zooming out. */
internal fun pinchShrinks(
    mode: PinchZoomMode,
    spherical: Boolean,
    resizeMode: Int,
): Boolean = mode == PinchZoomMode.ZOOM_IN_OUT && !spherical && resizeMode == PlayerResizeMode.FIT

/**
 * The stage's pinch: a free zoom wherever the gestures run, which in fullscreen also switches
 * between the fitted picture and the one zoomed to fill (see [pinchResizeTarget]). Only a fitted,
 * flat picture may shrink below fit; a cropped one pinched in goes back to fit instead (#2753).
 * [pinchZoom] can turn the pinch off or keep it to zooming in (#2859).
 *
 * The gesture outlives recompositions, so [fillAspectRatio], [pinchResizes] and [pinchZoom] are read
 * when it runs rather than captured.
 */
internal fun Modifier.videoStageZoom(
    scope: CoroutineScope,
    screenState: PlayerScreenState,
    haptics: HapticFeedback,
    spherical: Boolean,
    fillAspectRatio: () -> Float,
    pinchResizes: () -> Boolean,
    pinchZoom: () -> PinchZoomMode,
    onTwoFingerDoubleTap: ((forward: Boolean) -> Unit)?,
    twoFingerSpeed: SpeedSwipeDrag?,
): Modifier =
    videoPlayerZoom(
        scope = scope,
        scale = { screenState.zoomScale },
        offsetX = { screenState.zoomOffsetX },
        offsetY = { screenState.zoomOffsetY },
        // A 360 video is moved by looking around, so a pinch only zooms it.
        panEnabled = !spherical,
        videoAspectRatio = fillAspectRatio,
        zoomOut = { pinchShrinks(pinchZoom(), spherical, screenState.resizeModeOnScreen) },
        pinchEnabled = { pinchTransforms(pinchZoom()) },
        onDetent = { detent ->
            screenState.isZoomAtFill = detent == ZoomDetent.FILL
            if (detent != ZoomDetent.NONE) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        },
        onPinchResize = { startScale, spanRatio, releasedAtFill ->
            val target =
                pinchResizeTarget(screenState.resizeModeOnScreen, startScale, spanRatio, releasedAtFill)
                    ?.takeIf { pinchResizes() }
            if (target != null) {
                // The fill snap already ticked on the way in; the pinch back to fit has no detent of its own.
                if (!releasedAtFill) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                screenState.pinchToResizeMode(target)
            }
            target != null
        },
        onTwoFingerDoubleTap = onTwoFingerDoubleTap,
        twoFingerSpeed = twoFingerSpeed,
        onTransform = { newScale, newOffsetX, newOffsetY ->
            screenState.zoomScale = newScale
            screenState.zoomOffsetX = newOffsetX
            screenState.zoomOffsetY = newOffsetY
            screenState.zoomIndicatorLabel = null
            screenState.zoomIndicatorFromButton = false
            screenState.showZoomIndicator = true
            screenState.zoomIndicatorSequence += 1
        },
    )
