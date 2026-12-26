package io.github.aedev.flow.ui.components.videoplayer

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.ui.components.videoplayer.motion.DraggablePlayerGeometry
import io.github.aedev.flow.ui.components.videoplayer.motion.OpenOriginRect
import io.github.aedev.flow.ui.components.videoplayer.motion.lerpClamped
import io.github.aedev.flow.ui.components.videoplayer.motion.liveVisualMiniScale
import io.github.aedev.flow.ui.components.videoplayer.motion.morphCornerRadiusPx
import io.github.aedev.flow.ui.theme.PlayerGround

private val MiniPlayerShadowElevation = 8.dp

/**
 * Sizes the video box once at its expanded size and morphs it toward the mini player or an open's
 * origin card with a graphics layer, reading every animated value in the layout and draw phases.
 */
internal fun Modifier.draggablePlayerVideoBox(
    state: PlayerDraggableState,
    geometry: DraggablePlayerGeometry,
    statusBarHeight: Float,
    videoHeight: () -> Float,
    portraitFsTravel: () -> Float,
    openRect: () -> OpenOriginRect?,
    miniRestingY: () -> Float,
    cornerRadius: () -> Float,
): Modifier =
    this
        .layout { measurable, constraints ->
            val boxHeight = videoHeight()
            state.portraitFsTravel = portraitFsTravel()
            val targetW =
                geometry.expandedVideoWidth
                    .toInt()
                    .coerceIn(1, constraints.maxWidth.coerceAtLeast(1))
            val targetH =
                boxHeight
                    .toInt()
                    .coerceIn(1, constraints.maxHeight.coerceAtLeast(1))
            val placeable =
                measurable.measure(
                    constraints.copy(
                        minWidth = targetW,
                        maxWidth = targetW,
                        minHeight = targetH,
                        maxHeight = targetH,
                    ),
                )
            layout(targetW, targetH) { placeable.place(0, 0) }
        }.graphicsLayer {
            val origin = openRect()
            val transform =
                videoBoxTransform(state, geometry, statusBarHeight, size.height, portraitFsTravel(), origin, miniRestingY())
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = transform.scale
            scaleY = transform.scale
            translationX = transform.translationX
            translationY = transform.translationY
            shadowElevation =
                if (origin == null && state.expandFraction.value > 0.95f) {
                    MiniPlayerShadowElevation.toPx() / transform.visualScale.coerceAtLeast(0.01f)
                } else {
                    0f
                }
            shape = RoundedCornerShape(cornerRadius())
            clip = false
        }.drawBehind {
            val r = cornerRadius()
            drawRoundRect(
                color = PlayerGround,
                cornerRadius = CornerRadius(r, r),
            )
        }

/** The video box's graphics-layer transform from its top-left corner, and the top it starts from when expanded. */
internal class VideoBoxTransform(
    val visualScale: Float,
    val scale: Float,
    val translationX: Float,
    val translationY: Float,
    val expandedTop: Float,
)

internal val IdentityVideoBoxTransform = VideoBoxTransform(1f, 1f, 0f, 0f, 0f)

internal fun videoBoxTransform(
    state: PlayerDraggableState,
    geometry: DraggablePlayerGeometry,
    statusBarHeight: Float,
    boxHeight: Float,
    portraitFsTravel: Float,
    origin: OpenOriginRect?,
    miniRestingY: Float,
): VideoBoxTransform {
    val fraction = state.expandFraction.value
    val endWidth =
        origin?.width ?: geometry
            .miniBoxWidth(geometry.baseMiniWidth * state.miniSizeScale.value)
            .coerceAtMost(geometry.maxWideWidth)
    val visualScale = lerpClamped(1f, endWidth / geometry.expandedVideoWidth.coerceAtLeast(1f), fraction)
    val drag = if (fraction > 0.6f) 1f else state.expandDragScale.value
    val windowW = geometry.expandedVideoWidth * visualScale
    val windowH = boxHeight * visualScale
    val expandedTopY = statusBarHeight + state.portraitFsFraction.coerceAtLeast(0f) * portraitFsTravel - state.scrollAwayPx
    return VideoBoxTransform(
        visualScale = visualScale,
        scale = visualScale * drag,
        translationX = lerpClamped(0f, origin?.left ?: state.offsetX.value, fraction) + windowW * (1f - drag) / 2f,
        translationY = lerpClamped(expandedTopY, origin?.top ?: miniRestingY, fraction) + windowH * (1f - drag) / 2f,
        expandedTop = expandedTopY,
    )
}

/**
 * Moves and scales a layer laid out over the expanded video with the video box itself, so what
 * floats on the video leaves with it on a collapse instead of standing still.
 */
internal fun Modifier.ridesVideoBox(state: PlayerDraggableState): Modifier =
    graphicsLayer {
        val transform = state.videoBoxTransform()
        transformOrigin = TransformOrigin(0f, 0f)
        scaleX = transform.scale
        scaleY = transform.scale
        translationX = transform.translationX
        translationY = transform.translationY - transform.scale * transform.expandedTop
    }

/** The video box's corner radius in its own pre-scale px, morphing from the expanded square corners to the mini's. */
@Composable
internal fun rememberMorphCornerRadius(
    state: PlayerDraggableState,
    openRect: () -> OpenOriginRect?,
    expandedVideoWidth: Float,
    miniCornerRadiusPx: Float,
    geometry: DraggablePlayerGeometry,
): () -> Float =
    remember(openRect, expandedVideoWidth, miniCornerRadiusPx, geometry) {
        {
            morphCornerRadiusPx(
                fraction = state.expandFraction.value,
                origin = openRect(),
                expandedVideoWidth = expandedVideoWidth,
                miniCornerRadiusPx = miniCornerRadiusPx,
                visualMiniScale = geometry.liveVisualMiniScale(state.miniSizeScale.value),
            )
        }
    }
