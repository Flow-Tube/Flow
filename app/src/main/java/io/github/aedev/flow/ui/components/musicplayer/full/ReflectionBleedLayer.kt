package io.github.aedev.flow.ui.components.musicplayer.full

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** The mirror is built at this width at most and drawn scaled up: it is soft everywhere but its first rows. */
private const val WORK_WIDTH = 360

private const val CACHE_SIZE = 4

private const val BAR_SAMPLE_ROWS = 180

private data class BleedKey(
    val url: String,
    val side: Int,
    val below: Int,
)

// Reopening the player or turning back to a song finds its mirror built; touched from the main thread only.
private val bleedCache = LinkedHashMap<BleedKey, ImageBitmap>()

/**
 * The Reflection look's mirror under the whole cover (#2439): one still image built from the cover by
 * [ReflectionBleed], faded in over the cover's bottom so the two never meet at a line. It changes only with the
 * song, so nothing here redraws while the player plays.
 */
@Composable
internal fun ReflectionBleedLayer(thumbnailUrl: String?) {
    AnimatedContent(
        targetState = thumbnailUrl,
        transitionSpec = { fadeIn(tween(450)) togetherWith fadeOut(tween(450)) },
        label = "immersiveReflection",
    ) { url ->
        if (url != null) ReflectionBleedImage(url)
    }
}

@Composable
private fun ReflectionBleedImage(url: String) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val side = ImmersiveArtGeometry.wholeCoverSide(width, height, atStart = false)
        val offset = ImmersiveArtGeometry.wholeCoverOffset(width, height, atStart = false)
        val below = height - offset.y - side
        if (side <= 0 || below <= 0) return@BoxWithConstraints
        val key = BleedKey(url, side, below)
        val context = LocalContext.current
        val bleed by produceState(bleedCache[key], key) {
            if (value != null) return@produceState
            value =
                buildBleed(context, url, side, below)?.also { built ->
                    bleedCache[key] = built
                    if (bleedCache.size > CACHE_SIZE) bleedCache.remove(bleedCache.keys.first())
                }
        }
        Canvas(modifier = Modifier.fillMaxSize()) {
            val image = bleed ?: return@Canvas
            val scale = side / image.width.toFloat()
            val lead = (ReflectionBleed.leadRows(image.width) * scale).roundToInt()
            drawImage(
                image = image,
                dstOffset = IntOffset(offset.x, offset.y + side - lead),
                dstSize = IntSize(side, (image.height * scale).roundToInt()),
                filterQuality = FilterQuality.Low,
            )
        }
    }
}

/** The cover cropped to its square as the whole cover shows it, at [WORK_WIDTH] at most, made into its mirror. */
private suspend fun buildBleed(
    context: Context,
    url: String,
    side: Int,
    below: Int,
): ImageBitmap? {
    val work = minOf(WORK_WIDTH, side)
    val request =
        ImageRequest
            .Builder(context)
            .data(url)
            .allowHardware(false)
            .size(work)
            .build()
    val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult ?: return null
    return withContext(Dispatchers.Default) {
        val source = withoutBars(result.image.toBitmap())
        val crop = minOf(source.width, source.height)
        val square = Bitmap.createBitmap(source, (source.width - crop) / 2, (source.height - crop) / 2, crop, crop)
        val scaled = Bitmap.createScaledBitmap(square, work, work, true)
        val cover = IntArray(work * work)
        scaled.getPixels(cover, 0, work, 0, 0, work, work)
        val belowRows = (below * work / side.toFloat()).roundToInt().coerceAtLeast(1)
        val pixels = ReflectionBleed.render(cover, work, work, belowRows)
        val rows = pixels.size / work
        Bitmap.createBitmap(pixels, work, rows, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
}

/** A video thumbnail can carry a film's black bars; mirrored, the bottom one would open the reflection with a black band. */
private fun withoutBars(source: Bitmap): Bitmap {
    val sample = Bitmap.createScaledBitmap(source, LetterboxTrim.SAMPLE_WIDTH, BAR_SAMPLE_ROWS, true)
    val rows = IntArray(sample.height) { y -> (0 until sample.width).maxOf { x -> LetterboxTrim.luma(sample.getPixel(x, y)) } }
    if (sample !== source) sample.recycle()
    val picture = LetterboxTrim.pictureRows(rows, source.height)
    if (picture.first == 0 && picture.last == source.height - 1) return source
    return Bitmap.createBitmap(source, 0, picture.first, source.width, picture.last - picture.first + 1)
}
