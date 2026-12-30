package io.github.aedev.flow.ui.components.musicplayer.full

import android.os.Build
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.video.VideoFrameMetadataListener
import kotlin.math.roundToInt

/** Blurring a layer needs Android 12; older phones follow the loop slowly instead. */
internal val liveReflectionSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** The mirror is drawn this wide and scaled up, so its blurs cost a few percent of what they would on screen. */
private const val LIVE_WIDTH = 240
private const val SHARP_LIVE_WIDTH = 720

/** Each blur, as a share of the width, and where it takes over, in widths below the cover's edge. */
private class BlurStep(
    val radius: Float,
    val from: Float,
    val to: Float,
)

private val BlurSteps = listOf(BlurStep(0.012f, 0.0f, 0.12f), BlurStep(0.04f, 0.1f, 0.34f), BlurStep(0.09f, 0.3f, 0.62f))
private const val TINT_STOPS = 8

/** Draws the content through [layer], so the mirror can draw the same frame again. */
internal fun Modifier.recordedIn(layer: GraphicsLayer): Modifier =
    drawWithContent {
        layer.record { this@drawWithContent.drawContent() }
        drawLayer(layer)
    }

/**
 * The Reflection look's mirror of the [loop] itself (#2439): the same frame drawn again flipped and receding, so the
 * two can never be apart. It redraws only when the loop shows a frame, so a held or hidden loop costs nothing. This is
 * the one blur that follows a video, which the listener opts into.
 */
@Composable
internal fun LiveReflectionLayer(
    loop: GraphicsLayer,
    frames: ReflectionFrames,
    atStart: Boolean,
) {
    val mirror = rememberGraphicsLayer()
    val blurred = BlurSteps.map { rememberGraphicsLayer() }
    val masked = BlurSteps.map { rememberGraphicsLayer() }
    val style = frames.style
    val toneStops =
        remember {
            FloatArray(TINT_STOPS + 1) { it / TINT_STOPS.toFloat() }
        }
    Spacer(
        modifier =
            Modifier.fillMaxSize().drawBehind {
                if (frames.shownFrames == 0) return@drawBehind
                val rtl = layoutDirection == LayoutDirection.Rtl
                val place = ReflectionPlace.of(size.width.toInt(), size.height.toInt(), atStart, rtl)
                val side = place.side
                val below = place.room
                if (side <= 0 || below <= 0) return@drawBehind
                frames.edge = place.edge
                frames.belowRatio = below / side.toFloat()
                val work = minOf(side, if (style.blur) LIVE_WIDTH else SHARP_LIVE_WIDTH)
                val shrink = work / side.toFloat()
                val room = IntSize(work, (below * shrink).roundToInt().coerceAtLeast(1))
                mirror.compositingStrategy = CompositingStrategy.Offscreen
                mirror.record(size = room) { mirrorOf(loop, place, shrink) }
                if (style.blur) {
                    BlurSteps.forEachIndexed { i, step ->
                        val radius = step.radius * work
                        blurred[i].renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
                        blurred[i].record(size = room) { drawLayer(mirror) }
                        masked[i].compositingStrategy = CompositingStrategy.Offscreen
                        masked[i].record(size = room) {
                            drawLayer(blurred[i])
                            drawRect(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black),
                                    startY = step.from * work,
                                    endY = step.to * work,
                                ),
                                blendMode = BlendMode.DstIn,
                            )
                        }
                    }
                }
                fromEdge(place) {
                    scale(1f / shrink, pivot = Offset.Zero) {
                        drawLayer(mirror)
                        if (style.blur) masked.forEach { drawLayer(it) }
                    }
                    if (style.tint && frames.source != null) {
                        val tone = Color(frames.tone)
                        val reach = side.toFloat()
                        drawRect(
                            Brush.verticalGradient(
                                *Array(toneStops.size) {
                                    toneStops[it] to tone.copy(alpha = ReflectionBleed.toneShare(toneStops[it]))
                                },
                                startY = 0f,
                                endY = reach,
                            ),
                            size = Size(side.toFloat(), below.toFloat()),
                        )
                    }
                }
            },
    )
}

/**
 * Counts the frames [player]'s loop shows into [ReflectionFrames.shownFrames] while [running]. A video's new frame redraws
 * only its own view, so nothing else would tell the mirror to draw it.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun LiveFrameCounter(
    frames: ReflectionFrames,
    player: ExoPlayer,
    running: Boolean,
) {
    if (!frames.live || !running) return
    DisposableEffect(frames, player) {
        val listener = VideoFrameMetadataListener { _, _, _, _ -> frames.shownFrames++ }
        player.setVideoFrameMetadataListener(listener)
        onDispose { player.clearVideoFrameMetadataListener(listener) }
    }
}

/** The bottom of [loop]'s square of [side], upside down and stretched as [ReflectionBleed] recedes it. */
private fun DrawScope.mirrorOf(
    loop: GraphicsLayer,
    place: ReflectionPlace,
    shrink: Float,
) {
    withTransform({
        scale(shrink, -shrink / ReflectionBleed.RECEDE, Offset.Zero)
        translate(0f, -place.side.toFloat())
        transform(place.edgeToBottom())
    }) { drawLayer(loop) }
}

/** Draws in the mirror's own space, which starts at the cover's edge and runs down, wherever that edge is. */
private fun DrawScope.fromEdge(
    place: ReflectionPlace,
    block: DrawScope.() -> Unit,
) = withTransform({
    translate(place.cover.x.toFloat(), place.cover.y.toFloat())
    transform(place.edgeToBottom().apply { invert() })
    translate(0f, place.side.toFloat())
}, block)

/** Turns the cover's square so the mirrored edge is its bottom one, the way [ReflectionEdge.toBottom] turns its pixels. */
private fun ReflectionPlace.edgeToBottom(): Matrix {
    val matrix = Matrix()
    if (edge == ReflectionEdge.BOTTOM) return matrix
    matrix[0, 0] = 0f
    matrix[1, 1] = 0f
    matrix[1, 0] = 1f
    matrix[0, 1] = if (edge == ReflectionEdge.RIGHT) 1f else -1f
    if (edge == ReflectionEdge.LEFT) matrix[3, 1] = side.toFloat()
    return matrix
}
