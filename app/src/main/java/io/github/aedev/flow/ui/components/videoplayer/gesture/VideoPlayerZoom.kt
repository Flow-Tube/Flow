package io.github.aedev.flow.ui.components.videoplayer.gesture

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.util.lerp
import io.github.aedev.flow.ui.components.shared.SpeedSwipeDrag
import io.github.aedev.flow.ui.components.shared.SpeedSwipeStepTravel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Resting bounds of the pinch transform. Below [FIT_SCALE] the picture shrinks inside the view. */
private const val ZOOM_MIN = 0.5f
private const val ZOOM_MAX = 6f

/** The unzoomed picture, and the lowest a picture that may not shrink rests at. */
private const val FIT_SCALE = 1f

/** Hard stops for the stretch past the resting bounds the fingers can reach. */
private const val ZOOM_OVERSHOOT_MIN = 0.4f
private const val FIT_OVERSHOOT_MIN = 0.6f
private const val ZOOM_OVERSHOOT_MAX = 8f

/** Share of the pinch honoured once past a bound, so it fights back instead of stopping dead. */
private const val ZOOM_RESISTANCE = 0.35f

/** Scale under which releasing a picture that may not shrink settles it back to unzoomed. */
internal const val ZOOM_RESET_THRESHOLD = 1.02f

/** How close to the fill scale, as a share of it, the pinch locks onto it and a release lands on it. */
private const val FILL_DETENT = 0.04f

/** How close to fit a picture that may shrink locks onto it, so an ordinary pinch still lands there. */
private const val FIT_DETENT = 0.04f

/** Below this fill scale the video already nearly fills the view and there is no detent to offer. */
private const val FILL_MIN = 1.02f

/**
 * The scale at which a video of [videoAspectRatio] fills a [width] by [height] view edge to edge,
 * or null when it already nearly does or the aspect is not known yet.
 */
internal fun fillScaleFor(
    width: Int,
    height: Int,
    videoAspectRatio: Float,
): Float? {
    if (videoAspectRatio <= 0f || width <= 0 || height <= 0) return null
    val ratio = (width.toFloat() / height) / videoAspectRatio
    val fill = maxOf(ratio, 1f / ratio)
    return fill.takeIf { it >= FILL_MIN }
}

/** The snap point a pinch is locked onto, if any. */
enum class ZoomDetent { NONE, FIT, FILL }

/**
 * Which snap point [scale] is within: fill, or fit too when [fitSnaps] (a picture that may shrink).
 * When both are near, the nearer one wins.
 */
internal fun detentOf(
    scale: Float,
    fill: Float?,
    fitSnaps: Boolean,
): ZoomDetent {
    val fromFill = fill?.let { abs(scale / it - 1f) }?.takeIf { it <= FILL_DETENT }
    val fromFit = abs(scale - FIT_SCALE).takeIf { fitSnaps && it <= FIT_DETENT }
    return when {
        fromFill != null && (fromFit == null || fromFill < fromFit) -> ZoomDetent.FILL
        fromFit != null -> ZoomDetent.FIT
        else -> ZoomDetent.NONE
    }
}

/** [scale], or exactly the snap point it is within. */
internal fun snapZoom(
    scale: Float,
    fill: Float?,
    fitSnaps: Boolean,
): Float =
    when (detentOf(scale, fill, fitSnaps)) {
        ZoomDetent.FILL -> fill ?: scale
        ZoomDetent.FIT -> FIT_SCALE
        ZoomDetent.NONE -> scale
    }

/**
 * Where a released pinch comes to rest. A picture that may shrink ([zoomOut]) rests anywhere from
 * [ZOOM_MIN] to [ZOOM_MAX], landing on a snap point it is within; one that may not goes back to fit
 * under [ZOOM_RESET_THRESHOLD].
 */
internal fun settleTarget(
    fromScale: Float,
    fill: Float?,
    zoomOut: Boolean,
): Float =
    when {
        zoomOut && fromScale < ZOOM_MIN -> ZOOM_MIN
        !zoomOut && fromScale < ZOOM_RESET_THRESHOLD -> FIT_SCALE
        fromScale > ZOOM_MAX -> ZOOM_MAX
        else -> snapZoom(fromScale, fill, fitSnaps = zoomOut)
    }

/**
 * Two-finger pinch-to-zoom with pan, for the fullscreen video surface.
 *
 * Only claims the gesture once a second pointer arrives, so single-finger taps and the
 * brightness/volume/seek drags in [videoPlayerControls] are untouched.
 *
 * With [panEnabled] off the pinch only scales, about the centre.
 *
 * The transform starts once the fingers move past touch slop, so two fingers that land and lift
 * without moving are a two-finger tap instead. Two of those in a row call [onTwoFingerDoubleTap]
 * with the side they landed on; null leaves two-finger taps alone.
 *
 * The pinch scales about the fingers' focal point. Within a few percent of the scale at which the
 * video fills the view ([videoAspectRatio] against the view's own shape) it locks onto that scale,
 * and [onDetent] reports entering and leaving the lock; a release inside it lands exactly there.
 *
 * When [pinchEnabled] says no as the gesture starts, a pinch leaves the picture alone, but the
 * second finger is still claimed so two-finger taps and the speed swipe keep working.
 *
 * When [zoomOut] says so as the pinch starts, the picture may also shrink below fit, down to half,
 * with a second lock at fit itself. Otherwise it springs back to fit, as a cropped picture must for
 * [onPinchResize] to take a pinch-in back to fit.
 *
 * [onPinchResize] can take a pinch over as a switch of resize mode: it hears the scale the pinch
 * started at and its span against the starting one as the fingers move, and once more as they lift
 * with whether the lift was inside the fill detent. Returning true means the caller has redrawn the
 * picture itself, so the pinch stops transforming and nothing settles.
 *
 * With [twoFingerSpeed] set, two fingers moving up or down together at 1x drive that speed swipe
 * instead, for the whole gesture, and the transform is left alone. Until each finger's travel tells
 * the two apart ([classifyTwoFinger]) neither starts.
 *
 * [scale] and [offsetX]/[offsetY] read back the transform the caller is currently applying;
 * [onTransform] publishes the next one. They are plain values rather than a state object because
 * the transform lives in the player screen state and is read in the draw phase — routing it through
 * a callback keeps it out of composition.
 */
fun Modifier.videoPlayerZoom(
    scope: CoroutineScope,
    scale: () -> Float,
    offsetX: () -> Float,
    offsetY: () -> Float,
    panEnabled: Boolean = true,
    videoAspectRatio: () -> Float = { 0f },
    zoomOut: () -> Boolean = { false },
    pinchEnabled: () -> Boolean = { true },
    onDetent: (ZoomDetent) -> Unit = {},
    onPinchResize: (startScale: Float, spanRatio: Float, releasedAtFill: Boolean) -> Boolean = { _, _, _ -> false },
    onTwoFingerDoubleTap: ((forward: Boolean) -> Unit)? = null,
    twoFingerSpeed: SpeedSwipeDrag? = null,
    onTransform: (scale: Float, offsetX: Float, offsetY: Float) -> Unit,
): Modifier =
    pointerInput("playerZoom", panEnabled, onTwoFingerDoubleTap != null, twoFingerSpeed) {
        var settleJob: Job? = null
        var lastTwoFingerTapUpMs: Long? = null

        awaitEachGesture {
            val firstDown = awaitFirstDown(requireUnconsumed = false)

            // Two fingers landing in the same frame arrive in one event.
            var secondDown: PointerInputChange? =
                currentEvent.changes.firstOrNull { it.id != firstDown.id && it.pressed }
            while (secondDown == null) {
                val event = awaitPointerEvent()
                val first = event.changes.firstOrNull { it.id == firstDown.id }
                if (first == null || !first.pressed) return@awaitEachGesture
                secondDown =
                    event.changes.firstOrNull {
                        it.id != firstDown.id && it.pressed && !it.previousPressed
                    }
            }
            val second = secondDown ?: return@awaitEachGesture
            second.consume()

            // Picking the pinch back up mid-settle continues from wherever it got to.
            settleJob?.cancel()

            val firstId = firstDown.id
            val secondId = second.id
            // The first finger may have moved before the second landed, so measure from where it is now.
            val firstStart = currentEvent.changes.firstOrNull { it.id == firstId }?.position ?: firstDown.position
            val secondStart = second.position
            val startSpan = (firstStart - secondStart).getDistance().coerceAtLeast(1f)
            val startCentroid = (firstStart + secondStart) / 2f
            var previousSpan = startSpan
            var previousCentroid = startCentroid
            // Tracked unresisted so that pushing past a bound and easing off retraces the same path.
            var rawScale = scale()
            val startScale = rawScale
            var moved = false
            var transforming = false
            var speedSwipe = false
            var resized = false
            var liftedAtMs = firstDown.uptimeMillis
            val fill = fillScaleFor(size.width, size.height, videoAspectRatio())
            val pinches = pinchEnabled()
            val shrinks = zoomOut()
            val restMin = if (shrinks) ZOOM_MIN else FIT_SCALE
            val overshootMin = if (shrinks) ZOOM_OVERSHOOT_MIN else FIT_OVERSHOOT_MIN
            var detent = detentOf(scale(), fill, fitSnaps = shrinks)

            while (true) {
                val event = awaitPointerEvent()
                val p1 = event.changes.firstOrNull { it.id == firstId }
                val p2 = event.changes.firstOrNull { it.id == secondId }
                if (p1 == null || p2 == null || !p1.pressed || !p2.pressed) {
                    // The lift is ours too, or a still two-finger tap would reach the tap detector as a one-finger tap.
                    p1?.consume()
                    p2?.consume()
                    liftedAtMs = event.changes.maxOf { it.uptimeMillis }
                    if (speedSwipe) twoFingerSpeed?.end()
                    break
                }
                p1.consume()
                p2.consume()
                if (resized) continue

                val span = (p1.position - p2.position).getDistance().coerceAtLeast(1f)
                val centroid = (p1.position + p2.position) / 2f
                if (!transforming) {
                    val slop = viewConfiguration.touchSlop
                    moved = moved || abs(span - startSpan) > slop || (centroid - startCentroid).getDistance() > slop
                    val move =
                        twoFingerMove(
                            moved = moved,
                            swipeOn = twoFingerSpeed != null,
                            scale = scale(),
                            first = p1.position - firstStart,
                            second = p2.position - secondStart,
                            spanChange = span - startSpan,
                            slop = slop,
                        )
                    transforming = move != TwoFingerMove.Undecided
                    speedSwipe = move == TwoFingerMove.SpeedSwipe
                    if (speedSwipe) twoFingerSpeed?.begin()
                    previousSpan = span
                    previousCentroid = centroid
                    continue
                }
                if (speedSwipe) {
                    twoFingerSpeed?.drag(centroid.y - previousCentroid.y, SpeedSwipeStepTravel.toPx())
                    previousCentroid = centroid
                    continue
                }
                if (!pinches) continue
                if (onPinchResize(startScale, span / startSpan, false)) {
                    resized = true
                    continue
                }
                val pan = if (panEnabled) centroid - previousCentroid else Offset.Zero

                rawScale =
                    (rawScale * (span / previousSpan))
                        .coerceIn(overshootMin, ZOOM_OVERSHOOT_MAX)
                val appliedScale = snapZoom(resistedZoom(rawScale, restMin), fill, fitSnaps = shrinks)
                val nowDetent = detentOf(appliedScale, fill, fitSnaps = shrinks)
                if (nowDetent != detent) {
                    detent = nowDetent
                    onDetent(nowDetent)
                }
                // The point under the fingers stays under them as the scale changes.
                val ratio = appliedScale / scale().coerceAtLeast(0.01f)
                val focal = if (panEnabled) centroid - Offset(size.width / 2f, size.height / 2f) else Offset.Zero
                val panned =
                    clampPan(
                        Offset(offsetX() * ratio + focal.x * (1f - ratio) + pan.x, offsetY() * ratio + focal.y * (1f - ratio) + pan.y),
                        appliedScale,
                        size.width,
                        size.height,
                        videoAspectRatio(),
                    )
                onTransform(appliedScale, panned.x, panned.y)

                previousSpan = span
                previousCentroid = centroid
            }

            val tapped = !moved && liftedAtMs - firstDown.uptimeMillis <= viewConfiguration.longPressTimeoutMillis
            val previousTapUpMs = lastTwoFingerTapUpMs
            lastTwoFingerTapUpMs = null
            if (tapped && onTwoFingerDoubleTap != null) {
                if (previousTapUpMs != null && firstDown.uptimeMillis - previousTapUpMs <= viewConfiguration.doubleTapTimeoutMillis) {
                    onTwoFingerDoubleTap(previousCentroid.x >= size.width / 2f)
                } else {
                    lastTwoFingerTapUpMs = liftedAtMs
                }
            }

            val releasedToMode =
                transforming && !speedSwipe && !resized && pinches &&
                    onPinchResize(startScale, previousSpan / startSpan, detent == ZoomDetent.FILL)
            // A speed swipe never touched the transform, and a switch of resize mode redrew it, so there is nothing to settle.
            if (pinches && !speedSwipe && !resized && !releasedToMode) {
                settleJob =
                    scope.launch {
                        settleZoom(
                            fromScale = scale(),
                            targetScale = settleTarget(scale(), fill, shrinks),
                            fromOffset = Offset(offsetX(), offsetY()),
                            width = size.width,
                            height = size.height,
                            aspect = videoAspectRatio(),
                            onTransform = onTransform,
                        )
                    }
            }

            // The finger still down after the other lifts must not start a tap or a drag of its own.
            while (currentEvent.changes.any { it.pressed }) {
                awaitPointerEvent().changes.forEach { it.consume() }
            }
        }
    }

private fun resistedZoom(
    rawScale: Float,
    restMin: Float,
): Float =
    when {
        rawScale < restMin -> restMin - (restMin - rawScale) * ZOOM_RESISTANCE
        rawScale > ZOOM_MAX -> ZOOM_MAX + (rawScale - ZOOM_MAX) * ZOOM_RESISTANCE
        else -> rawScale
    }

/**
 * Keeps the pan inside the area the zoom actually reveals. With the video's [aspect] known, the
 * bounds come from the picture fitted in the box rather than the box itself, so a pan never brings
 * the letterbox bars back in. The bounds collapse to zero below 1x — they must not be allowed to go
 * negative, or the clamp itself throws.
 */
private fun clampPan(
    offset: Offset,
    scale: Float,
    width: Int,
    height: Int,
    aspect: Float = 0f,
): Offset {
    val fitWidth = if (aspect > 0f) minOf(width.toFloat(), height * aspect) else width.toFloat()
    val fitHeight = if (aspect > 0f) fitWidth / aspect else height.toFloat()
    val maxX = ((scale * fitWidth - width) / 2f).coerceAtLeast(0f)
    val maxY = ((scale * fitHeight - height) / 2f).coerceAtLeast(0f)
    return Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY))
}

/**
 * Springs an over-pinched transform back to the nearest resting one. Scale and pan are driven off a
 * single fraction so they cannot disagree part-way and slide the video out of its own bounds.
 */
private suspend fun settleZoom(
    fromScale: Float,
    targetScale: Float,
    fromOffset: Offset,
    width: Int,
    height: Int,
    aspect: Float,
    onTransform: (scale: Float, offsetX: Float, offsetY: Float) -> Unit,
) {
    val targetOffset =
        if (targetScale <= FIT_SCALE) {
            Offset.Zero
        } else {
            clampPan(fromOffset, targetScale, width, height, aspect)
        }
    if (targetScale == fromScale && targetOffset == fromOffset) return

    animate(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
    ) { fraction, _ ->
        onTransform(
            lerp(fromScale, targetScale, fraction),
            lerp(fromOffset.x, targetOffset.x, fraction),
            lerp(fromOffset.y, targetOffset.y, fraction),
        )
    }
}
