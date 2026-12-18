package io.github.aedev.flow.ui.components.musicplayer.full

import android.graphics.Bitmap
import android.view.TextureView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** About eight mirrors a second: enough for a soft mirror to follow the loop, far below its frame rate. */
private const val SAMPLE_INTERVAL_MS = 125L

/** The square the loop's frame is copied into; the mirror is soft everywhere but its first rows, so this is enough. */
private const val SAMPLE_PX = 128

/**
 * The Reflection look's mirror built from the loop's frames instead of the still cover: a copy of the frame is made
 * into a mirror by [ReflectionBleed] off the main thread, about eight times a second. [image] is read only where the
 * mirror draws, so a new one redraws it without recomposing.
 */
@Stable
internal class ReflectionFrames {
    var image: ImageBitmap? by mutableStateOf(null)
        private set

    /** The room below the cover as a share of its side, set where the mirror is drawn. */
    var belowRatio = 0f

    private var frame: Bitmap? = null

    /** Copies the centre square of the loop's frame, as the cover's square shows it, into [pixels] at [SAMPLE_PX]. */
    fun capture(
        view: PlayerView?,
        pixels: IntArray,
    ): Boolean {
        val texture = view?.videoSurfaceView as? TextureView ?: return false
        if (!texture.isAvailable || texture.width == 0 || texture.height == 0) return false
        val scale = SAMPLE_PX / minOf(texture.width, texture.height).toFloat()
        val width = (texture.width * scale).roundToInt().coerceAtLeast(SAMPLE_PX)
        val height = (texture.height * scale).roundToInt().coerceAtLeast(SAMPLE_PX)
        val target =
            frame?.takeIf { it.width == width && it.height == height }
                ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { frame = it }
        val copy = texture.getBitmap(target)
        copy.getPixels(pixels, 0, SAMPLE_PX, (width - SAMPLE_PX) / 2, (height - SAMPLE_PX) / 2, SAMPLE_PX, SAMPLE_PX)
        return true
    }

    fun publish(mirror: ImageBitmap) {
        image = mirror
    }
}

/** Set by the Reflection look's loop when its mirror moves; the loop then copies its frames into it. */
internal val LocalReflectionFrames = compositionLocalOf<ReflectionFrames?> { null }

/**
 * Turns the loop's frames into mirrors while [running]: the loop runs only while the player is open, shown and not
 * being dragged, and the app is on screen, so the copying stops with it.
 */
@Composable
internal fun ReflectionSampling(
    frames: ReflectionFrames,
    running: Boolean,
    view: () -> PlayerView?,
) {
    val currentView by rememberUpdatedState(view)
    LaunchedEffect(frames, running) {
        if (!running) return@LaunchedEffect
        val pixels = IntArray(SAMPLE_PX * SAMPLE_PX)
        while (isActive) {
            val ratio = frames.belowRatio
            if (ratio > 0f && frames.capture(currentView(), pixels)) {
                val mirror =
                    withContext(Dispatchers.Default) {
                        val below = (ratio * SAMPLE_PX).roundToInt().coerceAtLeast(1)
                        val out = ReflectionBleed.render(pixels, SAMPLE_PX, SAMPLE_PX, below, fadeIn = false)
                        Bitmap.createBitmap(out, SAMPLE_PX, out.size / SAMPLE_PX, Bitmap.Config.ARGB_8888).asImageBitmap()
                    }
                frames.publish(mirror)
            }
            delay(SAMPLE_INTERVAL_MS)
        }
    }
}

/** The latest mirror from the loop, over the still cover's mirror and placed as it is. */
@Composable
internal fun MovingReflectionLayer(frames: ReflectionFrames) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val side = ImmersiveArtGeometry.wholeCoverSide(width, height, atStart = false)
        val offset = ImmersiveArtGeometry.wholeCoverOffset(width, height, atStart = false)
        val ratio = if (side > 0) (height - offset.y - side) / side.toFloat() else 0f
        SideEffect { frames.belowRatio = ratio }
        Box(
            modifier =
                Modifier.fillMaxSize().drawBehind {
                    val image = frames.image ?: return@drawBehind
                    val scale = side / image.width.toFloat()
                    val lead = (ReflectionBleed.leadRows(image.width) * scale).roundToInt()
                    drawImage(
                        image = image,
                        dstOffset = IntOffset(offset.x, offset.y + side - lead),
                        dstSize = IntSize(side, (image.height * scale).roundToInt()),
                        filterQuality = FilterQuality.Low,
                    )
                },
        )
    }
}
