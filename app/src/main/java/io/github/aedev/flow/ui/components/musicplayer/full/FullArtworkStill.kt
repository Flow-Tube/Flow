package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntRect
import coil3.compose.AsyncImage

/** Where Full artwork's still cover sits in a tall window under Fill. */
internal object FullArtworkStill {
    /** Metrolist's cap too: past it a square cover is visibly soft and loses most of its sides. */
    const val MAX_ZOOM = 1.6f

    /** Where the cover starts melting into the blurred copy below it. */
    const val FADE_START = 0.82f

    /**
     * A cover of [aspect] (width over height) in a [width] x [height] window: a wide one whole at full width,
     * centred in the space a capped square would take; any other at full width, cropped at the sides by at most
     * [MAX_ZOOM] towards the window's height.
     */
    fun rect(
        width: Int,
        height: Int,
        aspect: Float,
    ): IntRect {
        val capHeight = minOf(height, (width * MAX_ZOOM).toInt())
        if (aspect <= 0f) return IntRect(0, 0, width, capHeight)
        val fitHeight = (width / aspect).toInt()
        if (aspect > 1f) {
            val top = (capHeight - fitHeight) / 2
            return IntRect(0, top, width, top + fitHeight)
        }
        return IntRect(0, 0, width, minOf(height, (fitHeight * MAX_ZOOM).toInt()))
    }
}

/**
 * Full artwork's still under Fill: placed by [FullArtworkStill.rect] and, when it ends above the bottom, melting
 * into the blurred cover behind it instead of zooming further to cover the screen (#2439).
 */
@Composable
internal fun FullArtworkStillLayer(thumbnailUrl: String?) {
    AnimatedContent(
        targetState = thumbnailUrl,
        transitionSpec = { fadeIn(tween(400)) togetherWith fadeOut(tween(durationMillis = 1, delayMillis = 400)) },
        label = "fullArtworkStill",
    ) { targetUrl ->
        var aspect by remember(targetUrl) { mutableFloatStateOf(1f) }
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = targetUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onSuccess = { state ->
                    val size = state.painter.intrinsicSize
                    if (size.width > 0f && size.height > 0f) aspect = size.width / size.height
                },
                modifier = Modifier.fullStillBox { aspect }.fullStillFade { aspect > 1f },
            )
        }
    }
}

private fun Modifier.fullStillBox(aspect: () -> Float): Modifier =
    layout { measurable, constraints ->
        val rect = FullArtworkStill.rect(constraints.maxWidth, constraints.maxHeight, aspect())
        val placeable = measurable.measure(Constraints.fixed(rect.width, rect.height))
        layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(rect.left, rect.top) }
    }

/** Melts the bottom edge of Full artwork into the blurred cover behind it. */
internal fun Modifier.fullArtworkBottomFade(): Modifier = fullStillFade { false }

/** Melts the bottom edge into the blur, and the top edge too for a wide cover, which starts below the top. */
private fun Modifier.fullStillFade(wide: () -> Boolean): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val brush =
                if (wide()) {
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        1f - FullArtworkStill.FADE_START to Color.Black,
                        FullArtworkStill.FADE_START to Color.Black,
                        1f to Color.Transparent,
                    )
                } else {
                    Brush.verticalGradient(FullArtworkStill.FADE_START to Color.Black, 1f to Color.Transparent)
                }
            drawRect(brush = brush, blendMode = BlendMode.DstIn)
        }
