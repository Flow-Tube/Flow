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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

@Composable
internal fun ImmersiveArtworkLayer(
    thumbnailUrl: String?,
    atStart: Boolean,
    animatedArtwork: (@Composable () -> Unit)?,
    // Off for Full artwork, whose art ends on a clean edge instead of melting into the blur.
    fade: Boolean = true,
    // Full artwork with Fill: the loop covers the whole screen in portrait, the still up to a capped zoom.
    fillScreen: Boolean = false,
    // Hides the still around a loop shown at its own shape.
    ground: Color = Color.Transparent,
) {
    // The still and the loop each carry the same fade-out mask, so both melt into the blurred
    // continuation the same way.
    val box =
        when {
            atStart -> Modifier.fillStartBox()
            fillScreen -> Modifier.fillMaxSize()
            else -> Modifier.immersiveArtBox()
        }
    // The loop is placed by itself, at its own shape in a tall window, and fades on its own node: a fade drawn
    // over a parent box leaves a TextureView's frames unmasked, ending the loop on a hard edge.
    val loopOwnShape = animatedArtwork != null
    Box(modifier = if (fade) box.immersiveFade(atStart) else box) {
        if (fillScreen) {
            FullArtworkStillLayer(thumbnailUrl)
        } else {
            ImmersiveStill(thumbnailUrl, if (atStart) Alignment.Center else Alignment.TopCenter)
        }
        if (!loopOwnShape) animatedArtwork?.invoke()
    }
    if (loopOwnShape) {
        Box(modifier = Modifier.fillMaxSize()) {
            CompositionLocalProvider(
                LocalWholeLoop provides WholeLoop(atStart = atStart, ground = ground, fade = fade, fill = true, fillScreen = fillScreen),
            ) { animatedArtwork?.invoke() }
        }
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
    Box(modifier = if (fade) box.immersiveFade(atStart, whole = true) else box) {
        ImmersiveStill(thumbnailUrl, Alignment.Center)
    }
}

/**
 * The motion loop over [WholeCoverLayer]'s still, shown whole in the art's area at its own shape: Apple's square loop
 * lands on the still, and a tall Canvas keeps its full frame, with [ground] hiding the still around it.
 */
@Composable
internal fun WholeLoopLayer(
    animatedArtwork: @Composable () -> Unit,
    atStart: Boolean,
    ground: Color,
    fade: Boolean = true,
) {
    val box =
        if (atStart) {
            Modifier.fillMaxHeight().fillMaxWidth(ImmersiveArtGeometry.START_WIDTH_FRACTION)
        } else {
            Modifier.fillMaxWidth().fillMaxHeight(ImmersiveArtGeometry.MAX_HEIGHT_FRACTION)
        }
    Box(modifier = box) {
        CompositionLocalProvider(LocalWholeLoop provides WholeLoop(atStart, ground, fade)) { animatedArtwork() }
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

internal fun Modifier.immersiveFade(
    atStart: Boolean,
    whole: Boolean = false,
): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            drawRect(
                brush =
                    if (atStart) {
                        Brush.horizontalGradient(
                            (if (whole) ImmersiveArtGeometry.WHOLE_START_FADE_START else ImmersiveArtGeometry.START_FADE_START) to
                                Color.Black,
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

/** Fill's box at the start of a landscape window, as wide as [ImmersiveArtGeometry.fillStartWidth]. */
private fun Modifier.fillStartBox(): Modifier =
    layout { measurable, constraints ->
        val width = ImmersiveArtGeometry.fillStartWidth(constraints.maxWidth, constraints.maxHeight)
        val placeable = measurable.measure(Constraints.fixed(width, constraints.maxHeight))
        layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
    }

/** The whole cover's square at its [ImmersiveArtGeometry] offset, measured from the parent's start corner. */
private fun Modifier.wholeCoverBox(atStart: Boolean): Modifier =
    layout { measurable, constraints ->
        val side = ImmersiveArtGeometry.wholeCoverSide(constraints.maxWidth, constraints.maxHeight, atStart)
        val offset = ImmersiveArtGeometry.wholeCoverOffset(constraints.maxWidth, constraints.maxHeight, atStart)
        val placeable = measurable.measure(Constraints.fixed(side, side))
        layout(offset.x + side, offset.y + side) { placeable.placeRelative(offset.x, offset.y) }
    }

/**
 * The motion loop cropped to the whole cover's square, so a tall loop never covers the mirror below it. Its bottom
 * fades out where the mirror fades in, so the loop melts into the mirror instead of ending at a line. With
 * [movingFrames] it copies its frames there for a mirror that moves with it.
 */
@Composable
internal fun ReflectionLoopLayer(
    animatedArtwork: @Composable () -> Unit,
    movingFrames: ReflectionFrames? = null,
) {
    Box(modifier = Modifier.wholeCoverBox(atStart = false).reflectionSeamFade()) {
        CompositionLocalProvider(LocalReflectionFrames provides movingFrames) { animatedArtwork() }
    }
}

private fun Modifier.reflectionSeamFade(): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            drawRect(
                brush =
                    Brush.verticalGradient(
                        1f - ReflectionBleed.LEAD to Color.Black,
                        1f to Color.Transparent,
                    ),
                blendMode = BlendMode.DstIn,
            )
        }
