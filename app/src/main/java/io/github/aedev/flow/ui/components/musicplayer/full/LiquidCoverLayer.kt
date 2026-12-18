package io.github.aedev.flow.ui.components.musicplayer.full

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.core.graphics.scale
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import io.github.aedev.flow.ui.components.musicplayer.lyrics.lyricsCoverColors
import io.github.aedev.flow.ui.components.musicplayer.lyrics.lyricsCoverMesh
import io.github.aedev.flow.ui.utils.rememberAnimationsEnabled
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.hypot

/** Enough cells that the cover's shapes still show once smoothed, where Moving Colors keeps only its colours. */
private const val LIQUID_CELLS = 16
private const val LIQUID_MESH = 128
private const val LIQUID_SATURATION = 1.8f
private const val LIQUID_SCRIM_ALPHA = 0.12f

/** The player's text contrast, rather than the lyrics sheet's stricter one, so the pools keep their colour. */
private const val LIQUID_TEXT_CONTRAST = 4.5f
private const val FRAME_MS = 41L
private const val MILLIS_PER_SECOND = 1000f
private const val FULL_TURN = 360f

/** Every period divides this, so wrapping the clock never makes a layer jump. */
private const val LIQUID_CYCLE_SECONDS = 420f

/** Each layer is this many times the window's diagonal, so its edges stay off screen however it turns and moves. */
private const val LAYER_SIZE = 1.6f

/**
 * One copy of the cover's field: [periodSeconds] per turn, negative to turn the other way, its centre moved by
 * [shiftX] and [shiftY] shares of the window's diagonal so the three copies flow through each other.
 */
private class LiquidLayer(
    val periodSeconds: Float,
    val shiftX: Float,
    val shiftY: Float,
    val alpha: Float,
)

private val LiquidLayers =
    listOf(
        LiquidLayer(periodSeconds = -140f, shiftX = 0f, shiftY = 0f, alpha = 1f),
        LiquidLayer(periodSeconds = 105f, shiftX = 0.15f, shiftY = -0.12f, alpha = 0.75f),
        LiquidLayer(periodSeconds = 70f, shiftX = -0.12f, shiftY = 0.15f, alpha = 0.6f),
    )

/**
 * The cover as slowly turning, saturated pools of its own shapes and colours. The field is drawn once per cover;
 * [running] turns the three copies on the draw phase only, at a capped rate, and stops with the sheet, the song
 * or the screen.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LiquidCoverLayer(
    thumbnailUrl: String?,
    ground: Color,
    running: Boolean,
) {
    val field = rememberLiquidField(thumbnailUrl)
    val elapsedSeconds = remember { mutableFloatStateOf(0f) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val animate = running && rememberAnimationsEnabled()
    LaunchedEffect(animate, lifecycleOwner) {
        if (!animate) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var last = withFrameMillis { it }
            while (isActive) {
                delay(FRAME_MS)
                val now = withFrameMillis { it }
                elapsedSeconds.floatValue = (elapsedSeconds.floatValue + (now - last) / MILLIS_PER_SECOND) % LIQUID_CYCLE_SECONDS
                last = now
            }
        }
    }
    val saturation = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(LIQUID_SATURATION) }) }
    Crossfade(
        targetState = field,
        animationSpec = MaterialTheme.motionScheme.slowEffectsSpec(),
        label = "liquidCover",
        modifier = Modifier.fillMaxSize().clipToBounds(),
    ) { shown ->
        if (shown == null) return@Crossfade
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val diagonal = Dp(hypot(maxWidth.value, maxHeight.value))
            LiquidLayers.forEach { layer ->
                Image(
                    bitmap = shown,
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    alpha = layer.alpha,
                    colorFilter = saturation,
                    modifier =
                        Modifier.requiredSize(diagonal * LAYER_SIZE).graphicsLayer {
                            val side = size.width / LAYER_SIZE
                            translationX = layer.shiftX * side
                            translationY = layer.shiftY * side
                            rotationZ = FULL_TURN * elapsedSeconds.floatValue / layer.periodSeconds
                        },
                )
            }
        }
    }
    Box(Modifier.fillMaxSize().background(ground.copy(alpha = LIQUID_SCRIM_ALPHA)))
}

@Composable
private fun rememberLiquidField(thumbnailUrl: String?): ImageBitmap? {
    val context = LocalContext.current
    val field by produceState<ImageBitmap?>(null, thumbnailUrl) {
        if (thumbnailUrl.isNullOrBlank()) return@produceState
        val request =
            ImageRequest
                .Builder(context)
                .data(thumbnailUrl)
                .allowHardware(false)
                .size(LIQUID_CELLS)
                .build()
        val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult ?: return@produceState
        value = withContext(Dispatchers.Default) { liquidField(result.image.toBitmap()) }
    }
    return field
}

private fun liquidField(source: Bitmap): ImageBitmap {
    val pixels = IntArray(LIQUID_CELLS * LIQUID_CELLS)
    source.scale(LIQUID_CELLS, LIQUID_CELLS).getPixels(pixels, 0, LIQUID_CELLS, 0, 0, LIQUID_CELLS, LIQUID_CELLS)
    val mesh = lyricsCoverMesh(lyricsCoverColors(pixels, LIQUID_TEXT_CONTRAST).cells, LIQUID_CELLS, LIQUID_MESH)
    return Bitmap.createBitmap(mesh, LIQUID_MESH, LIQUID_MESH, Bitmap.Config.ARGB_8888).asImageBitmap()
}
