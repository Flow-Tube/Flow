package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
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
import coil3.compose.AsyncImage

/** The share of Ambient's art at its top and at its bottom that melts into what is behind it. */
private const val AMBIENT_FADE = 0.18f

/**
 * Ambient (#2439): the whole cover, or its motion loop, centred in the upper screen at [ImmersiveArtGeometry.ambientRect],
 * with its top and bottom melting into what is behind it. With [atStart] it sits in the start half of a landscape window
 * and its sides melt too.
 */
@Composable
internal fun AmbientArtworkLayer(
    thumbnailUrl: String?,
    atStart: Boolean,
    animatedArtwork: (@Composable () -> Unit)?,
) {
    val stillUnderLoop = remember { StillUnderLoop() }
    Box(modifier = Modifier.fillMaxSize().hiddenUnderLoop(stillUnderLoop)) { AmbientStill(thumbnailUrl, atStart) }
    if (animatedArtwork != null) {
        Box(modifier = Modifier.fillMaxSize()) {
            CompositionLocalProvider(
                LocalWholeLoop provides WholeLoop(atStart = atStart, fade = false, still = stillUnderLoop, ambient = true),
            ) { animatedArtwork() }
        }
    }
}

@Composable
private fun AmbientStill(
    thumbnailUrl: String?,
    atStart: Boolean,
) {
    AnimatedContent(
        targetState = thumbnailUrl,
        transitionSpec = { fadeIn(tween(400)) togetherWith fadeOut(tween(durationMillis = 1, delayMillis = 400)) },
        label = "ambientStill",
    ) { targetUrl ->
        val shape = rememberStillShape(targetUrl)
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = rememberStillModel(targetUrl),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onSuccess = shape::onLoaded,
                modifier = Modifier.ambientBox(atStart) { shape.aspect }.ambientFade(atStart),
            )
        }
    }
}

private fun Modifier.ambientBox(
    atStart: Boolean,
    aspect: () -> Float,
): Modifier =
    layout { measurable, constraints ->
        val rect = ImmersiveArtGeometry.ambientRect(constraints.maxWidth, constraints.maxHeight, aspect(), atStart)
        val placeable = measurable.measure(Constraints.fixed(rect.width, rect.height))
        layout(constraints.maxWidth, constraints.maxHeight) { placeable.placeRelative(rect.left, rect.top) }
    }

/** Melts Ambient's art into what is behind it at its top and bottom edges, and at its [sides] in a landscape window. */
internal fun Modifier.ambientFade(sides: Boolean): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            drawRect(brush = Brush.verticalGradient(*AmbientEdges), blendMode = BlendMode.DstIn)
            if (sides) drawRect(brush = Brush.horizontalGradient(*AmbientEdges), blendMode = BlendMode.DstIn)
        }

private val AmbientEdges =
    arrayOf(
        0f to Color.Transparent,
        AMBIENT_FADE to Color.Black,
        1f - AMBIENT_FADE to Color.Black,
        1f to Color.Transparent,
    )
