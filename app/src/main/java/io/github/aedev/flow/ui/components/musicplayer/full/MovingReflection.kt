package io.github.aedev.flow.ui.components.musicplayer.full

import android.graphics.Bitmap
import android.view.TextureView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import io.github.aedev.flow.data.music.artwork.LoopVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** About eight mirrors a second: enough for a soft mirror to follow the loop, far below its frame rate. */
private const val SAMPLE_INTERVAL_MS = 125L

/** The square the loop's frame is copied into: fine enough for the mirror's sharp first rows to meet the loop. */
private const val SAMPLE_PX = 192

/** The same for a mirror without its blur, which stays sharp all the way down. */
private const val SHARP_SAMPLE_PX = 480

/** How many samples a still mirror waits for a frame that isn't black, as a music video's first often is. */
private const val DARK_FRAME_TRIES = 12

/** Long enough for a music video's bars to have been measured, so they stay out of its mirror. */
private const val MUSIC_VIDEO_SETTLE_MS = 900L

/**
 * The Reflection look's mirror built from the loop's frames instead of the still cover, which a Canvas or a music
 * video may look nothing like (#2439): a copy of a frame is made into a mirror by [ReflectionBleed] off the main
 * thread, once per loop or, when [moving], about eight times a second. [image] is read only where the mirror draws,
 * so a new one redraws it without recomposing.
 */
@Stable
internal class ReflectionFrames(
    val moving: Boolean,
    val style: ReflectionStyle,
    val live: Boolean = false,
) {
    val samplePx = if (style.blur) SAMPLE_PX else SHARP_SAMPLE_PX

    var image: ImageBitmap? by mutableStateOf(null)
        private set

    /** The loop [image] was made from, or null once that loop is gone and the cover's own mirror shows again. */
    var source: Any? by mutableStateOf(null)
        private set

    /** The calm dark colour the mirror settles into, from the same frame as [image]. */
    var tone by mutableIntStateOf(0)
        private set

    /** Counts the loop's frames as they show, for a mirror that draws the loop itself and must redraw with it. */
    var shownFrames by mutableIntStateOf(0)

    /** The room below the cover as a share of its side, set where the mirror is drawn. */
    var belowRatio = 0f

    private var frame: Bitmap? = null

    /** The bar that was left out of [image], so a mirror made before the bars were measured is made again. */
    private var sourceBars = FrameBars.NONE

    /**
     * Copies the centre square of the loop's frame, as the cover's square shows it without its [bars],
     * into [pixels] at [samplePx].
     */
    fun capture(
        view: PlayerView?,
        bars: FrameBars,
        pixels: IntArray,
    ): Boolean {
        val texture = view?.videoSurfaceView as? TextureView ?: return false
        if (!texture.isAvailable || texture.width == 0 || texture.height == 0) return false
        val scale = samplePx / minOf(texture.width * (1f - 2f * bars.columns), texture.height * (1f - 2f * bars.rows))
        val width = (texture.width * scale).roundToInt().coerceAtLeast(samplePx)
        val height = (texture.height * scale).roundToInt().coerceAtLeast(samplePx)
        val target =
            frame?.takeIf { it.width == width && it.height == height }
                ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { frame = it }
        val copy = texture.getBitmap(target)
        copy.getPixels(pixels, 0, samplePx, (width - samplePx) / 2, (height - samplePx) / 2, samplePx, samplePx)
        return true
    }

    fun publish(
        loop: Any,
        mirror: ImageBitmap,
        bars: FrameBars,
        newTone: Int,
    ) {
        image = mirror
        tone = newTone
        source = loop
        sourceBars = bars
    }

    fun holds(
        loop: Any,
        bars: FrameBars,
    ): Boolean = source == loop && sourceBars == bars

    /** Hands back to the cover's own mirror, unless another loop has taken over by now. */
    fun release(loop: Any) {
        if (source == loop) source = null
    }
}

/** Set where the Reflection look places the loop, which then copies its frames into it. */
internal val LocalReflectionFrames = compositionLocalOf<ReflectionFrames?> { null }

/**
 * Turns the frames of the [loop] in [view] into mirrors while [running]: the loop runs only while the player is open,
 * shown and not being dragged, and the app is on screen, so the copying stops with it. Without
 * [ReflectionFrames.moving] it makes one mirror for the loop and is done.
 */
@Composable
internal fun ReflectionSampling(
    frames: ReflectionFrames,
    loop: LoopVideo,
    running: Boolean,
    bars: () -> FrameBars,
    view: () -> PlayerView?,
) {
    val currentView by rememberUpdatedState(view)
    val currentBars by rememberUpdatedState(bars)
    val barsNow = bars()
    DisposableEffect(frames, loop) { onDispose { frames.release(loop) } }
    LaunchedEffect(frames, loop, running, barsNow) {
        if (!running) return@LaunchedEffect
        if (loop.musicVideo != null) delay(MUSIC_VIDEO_SETTLE_MS)
        val side = frames.samplePx
        val pixels = IntArray(side * side)
        var darkFrames = 0
        while (isActive && (frames.moving || !frames.holds(loop, currentBars()))) {
            val ratio = frames.belowRatio
            val barsUsed = currentBars()
            val captured = ratio > 0f && frames.capture(currentView(), barsUsed, pixels)
            val tooDark = captured && !frames.moving && darkFrames < DARK_FRAME_TRIES && LetterboxTrim.isDark(pixels)
            if (tooDark) darkFrames++
            if (captured && !tooDark) {
                val mirror =
                    withContext(Dispatchers.Default) {
                        val below = (ratio * side).roundToInt().coerceAtLeast(1)
                        val out = ReflectionBleed.render(pixels, side, side, below, fadeIn = false, style = frames.style)
                        Bitmap.createBitmap(out, side, out.size / side, Bitmap.Config.ARGB_8888).asImageBitmap()
                    }
                frames.publish(loop, mirror, barsUsed, ReflectionBleed.tone(pixels, side, side))
            }
            delay(SAMPLE_INTERVAL_MS)
        }
    }
}

/** The loop's mirror, fading in over the still cover's mirror and placed as it is. */
@Composable
internal fun LoopReflectionLayer(frames: ReflectionFrames) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val side = ImmersiveArtGeometry.wholeCoverSide(width, height, atStart = false)
        val offset = ImmersiveArtGeometry.wholeCoverOffset(width, height, atStart = false)
        val ratio = if (side > 0) (height - offset.y - side) / side.toFloat() else 0f
        SideEffect { frames.belowRatio = ratio }
        val alpha =
            animateFloatAsState(
                targetValue = if (frames.source != null) 1f else 0f,
                animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                label = "loopReflection",
            )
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
                        alpha = alpha.value,
                        filterQuality = FilterQuality.Low,
                    )
                },
        )
    }
}
