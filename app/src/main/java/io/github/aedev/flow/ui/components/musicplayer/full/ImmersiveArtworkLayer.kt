package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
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

@Composable
internal fun ImmersiveArtworkLayer(
    thumbnailUrl: String?,
    atStart: Boolean,
    animatedArtwork: (@Composable () -> Unit)?,
    // Off when the whole cover is drawn on its own beneath, so this box holds only the loop.
    still: Boolean = true,
    // Off for Full artwork, whose art ends on a clean edge instead of melting into the blur.
    fade: Boolean = true,
    // Full artwork with Fill: the art covers the whole screen in portrait, cropped from the centre.
    fillScreen: Boolean = false,
) {
    // The fade-out mask is drawn over the still art and the loop together, so both melt into the
    // blurred continuation the same way.
    val box =
        when {
            atStart -> Modifier.fillMaxHeight().fillMaxWidth(ImmersiveArtGeometry.START_WIDTH_FRACTION)
            fillScreen -> Modifier.fillMaxSize()
            else -> Modifier.immersiveArtBox()
        }
    Box(modifier = if (fade) box.immersiveFade(atStart) else box) {
        if (still) ImmersiveStill(thumbnailUrl, if (atStart || fillScreen) Alignment.Center else Alignment.TopCenter)
        animatedArtwork?.invoke()
    }
}

/** The still cover uncropped, in a square that fades out the way the filled art does, unless [fade] is off. */
@Composable
internal fun WholeCoverLayer(
    thumbnailUrl: String?,
    atStart: Boolean,
    fade: Boolean = true,
) {
    val box = Modifier.wholeCoverBox(atStart)
    Box(modifier = if (fade) box.immersiveFade(atStart) else box) {
        ImmersiveStill(thumbnailUrl, Alignment.Center)
    }
}

@Composable
private fun ImmersiveStill(
    thumbnailUrl: String?,
    alignment: Alignment,
) {
    AnimatedContent(
        targetState = thumbnailUrl,
        // The old cover stays solid under the new one, so the dark ground never shows through.
        transitionSpec = { fadeIn(tween(400)) togetherWith fadeOut(tween(durationMillis = 1, delayMillis = 400)) },
        label = "playerImmersiveArt",
    ) { targetUrl ->
        AsyncImage(
            model = targetUrl,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            alignment = alignment,
        )
    }
}

private fun Modifier.immersiveFade(atStart: Boolean): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            drawRect(
                brush =
                    if (atStart) {
                        Brush.horizontalGradient(
                            ImmersiveArtGeometry.START_FADE_START to Color.Black,
                            1.00f to Color.Transparent,
                        )
                    } else {
                        Brush.verticalGradient(
                            ImmersiveArtGeometry.FADE_START to Color.Black,
                            1.00f to Color.Transparent,
                        )
                    },
                blendMode = BlendMode.DstIn,
            )
        }

/** Full width at the 3:4 of the album's tall loop, so nothing is cropped, unless the window is too short for it. */
private fun Modifier.immersiveArtBox(): Modifier =
    layout { measurable, constraints ->
        val height = ImmersiveArtGeometry.fillHeight(constraints.maxWidth, constraints.maxHeight)
        val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, height))
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }

/** The whole cover's square at its [ImmersiveArtGeometry] offset, measured from the parent's start corner. */
private fun Modifier.wholeCoverBox(atStart: Boolean): Modifier =
    layout { measurable, constraints ->
        val side = ImmersiveArtGeometry.wholeCoverSide(constraints.maxWidth, constraints.maxHeight, atStart)
        val offset = ImmersiveArtGeometry.wholeCoverOffset(constraints.maxWidth, constraints.maxHeight, atStart)
        val placeable = measurable.measure(Constraints.fixed(side, side))
        layout(offset.x + side, offset.y + side) { placeable.placeRelative(offset.x, offset.y) }
    }
