package io.github.aedev.flow.ui.components.musicplayer.full

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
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

/** Without its blur the whole mirror is sharp, so it needs more of the cover. */
private const val SHARP_WORK_WIDTH = 720

private const val CACHE_SIZE = 4

private data class BleedKey(
    val url: String,
    val place: ReflectionPlace,
    val style: ReflectionStyle,
)

private fun BleedKey.standsInFor(other: BleedKey) = url == other.url && style == other.style && place.edge == other.place.edge

// Reopening the player or turning back to a song finds its mirror built; touched from the main thread only.
private val bleedCache = LinkedHashMap<BleedKey, ImageBitmap>()

/**
 * The Reflection look's mirror past the whole cover, or beside it with [atStart] (#2439): one still image built from the cover by
 * [ReflectionBleed], faded in over the cover's edge so the two never meet at a line. It changes only with the
 * song, so nothing here redraws while the player plays.
 */
@Composable
internal fun ReflectionBleedLayer(
    thumbnailUrl: String?,
    atStart: Boolean,
    style: ReflectionStyle,
) {
    AnimatedContent(
        targetState = thumbnailUrl,
        transitionSpec = { fadeIn(tween(450)) togetherWith fadeOut(tween(450)) },
        label = "immersiveReflection",
    ) { url ->
        if (url != null) ReflectionBleedImage(url, atStart, style)
    }
}

@Composable
private fun ReflectionBleedImage(
    url: String,
    atStart: Boolean,
    style: ReflectionStyle,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val place = reflectionPlace(atStart)
        if (place.side <= 0 || place.room <= 0) return@BoxWithConstraints
        // A mirror made for the other edge is turned the wrong way, so turning the phone never keeps it (#2439).
        key(place.edge) { PlacedReflection(url, place, style) }
    }
}

@Composable
private fun PlacedReflection(
    url: String,
    place: ReflectionPlace,
    style: ReflectionStyle,
) {
    val key = BleedKey(url, place, style)
    val context = LocalContext.current
    // Another size's mirror of the same cover stands in while this one is built, so opening the full screen never
    // blinks (#2439).
    val bleed by produceState(
        bleedCache[key] ?: bleedCache.entries.lastOrNull { it.key.standsInFor(key) }?.value,
        key,
    ) {
        bleedCache[key]?.let {
            value = it
            return@produceState
        }
        val built =
            buildBleed(context, key)?.also {
                bleedCache[key] = it
                if (bleedCache.size > CACHE_SIZE) bleedCache.remove(bleedCache.keys.first())
            }
        if (built != null) value = built
    }
    val alpha =
        animateFloatAsState(
            targetValue = if (bleed != null) 1f else 0f,
            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
            label = "reflectionReady",
        )
    Canvas(modifier = Modifier.fillMaxSize()) {
        val image = bleed ?: return@Canvas
        drawMirror(image, place, alpha.value.coerceIn(0f, 1f))
    }
}

/** The mirror of [cover], a square of [side], past its [edge]. */
internal fun mirrorImage(
    cover: IntArray,
    side: Int,
    belowRows: Int,
    edge: ReflectionEdge,
    fadeIn: Boolean,
    style: ReflectionStyle,
): ImageBitmap {
    val out = ReflectionBleed.render(edge.toBottom(cover, side), side, side, belowRows, fadeIn, style)
    val rows = out.size / side
    val pixels = edge.fromBottom(out, side, rows)
    val (width, height) = if (edge == ReflectionEdge.BOTTOM) side to rows else rows to side
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888).asImageBitmap()
}

internal fun DrawScope.drawMirror(
    image: ImageBitmap,
    place: ReflectionPlace,
    alpha: Float,
) {
    val across = place.edge != ReflectionEdge.BOTTOM
    val work = if (across) image.height else image.width
    val scale = place.side / work.toFloat()
    val length = ((if (across) image.width else image.height) * scale).roundToInt()
    val rect = place.mirrorRect(length, (ReflectionBleed.leadRows(work) * scale).roundToInt())
    drawImage(image, dstOffset = rect.topLeft, dstSize = rect.size, alpha = alpha, filterQuality = FilterQuality.Low)
}

@Composable
internal fun BoxWithConstraintsScope.reflectionPlace(atStart: Boolean): ReflectionPlace =
    ReflectionPlace.of(constraints.maxWidth, constraints.maxHeight, atStart, LocalLayoutDirection.current == LayoutDirection.Rtl)

/** The cover cropped to its square as the whole cover shows it, at [WORK_WIDTH] at most, made into its mirror. */
private suspend fun buildBleed(
    context: Context,
    key: BleedKey,
): ImageBitmap? {
    val work = minOf(if (key.style.blur) WORK_WIDTH else SHARP_WORK_WIDTH, key.place.side)
    val request =
        ImageRequest
            .Builder(context)
            .data(key.url)
            .withoutStillBars(key.url)
            .allowHardware(false)
            .size(work)
            .build()
    val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult ?: return null
    return withContext(Dispatchers.Default) {
        val source = result.image.toBitmap()
        val crop = minOf(source.width, source.height)
        val square = Bitmap.createBitmap(source, (source.width - crop) / 2, (source.height - crop) / 2, crop, crop)
        val scaled = Bitmap.createScaledBitmap(square, work, work, true)
        val cover = IntArray(work * work)
        scaled.getPixels(cover, 0, work, 0, 0, work, work)
        val belowRows = (key.place.room * work / key.place.side.toFloat()).roundToInt().coerceAtLeast(1)
        mirrorImage(cover, work, belowRows, key.place.edge, fadeIn = true, key.style)
    }
}
