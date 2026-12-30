package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Constraints
import coil3.compose.AsyncImage
import coil3.request.ImageRequest

@Composable
internal fun ImmersiveArtworkLayer(
    thumbnailUrl: String?,
    atStart: Boolean,
    animatedArtwork: (@Composable () -> Unit)?,
    // Off for a portrait Fill, whose art covers the screen and so has no edge to melt.
    fade: Boolean = true,
    // Fill in portrait: the loop and the still cover the whole screen, cropped to fit.
    fillScreen: Boolean = false,
) {
    val stillUnderLoop = remember { StillUnderLoop() }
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
    Box(modifier = box.hiddenUnderLoop(stillUnderLoop).then(if (fade) Modifier.immersiveFade(atStart) else Modifier)) {
        ImmersiveStill(thumbnailUrl, if (atStart || fillScreen) Alignment.Center else Alignment.TopCenter)
        if (!loopOwnShape) animatedArtwork?.invoke()
    }
    if (loopOwnShape) {
        Box(modifier = Modifier.fillMaxSize()) {
            CompositionLocalProvider(
                LocalWholeLoop provides WholeLoop(atStart, fade, stillUnderLoop, fill = true, fillScreen = fillScreen),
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
    stillUnderLoop: StillUnderLoop? = null,
) {
    val box = Modifier.wholeCoverBox(atStart).hiddenUnderLoop(stillUnderLoop)
    Box(modifier = if (fade) box.immersiveFade(atStart, whole = true) else box) {
        ImmersiveStill(thumbnailUrl, Alignment.Center)
    }
}

/**
 * The motion loop over [WholeCoverLayer]'s still, shown whole in the art's area at its own shape: Apple's square loop
 * lands on the still, and a tall Canvas keeps its full frame, with the still hidden so none of it shows beside the loop.
 */
@Composable
internal fun WholeLoopLayer(
    animatedArtwork: @Composable () -> Unit,
    atStart: Boolean,
    stillUnderLoop: StillUnderLoop,
    fade: Boolean = true,
) {
    val box =
        if (atStart) {
            Modifier.fillMaxHeight().fillMaxWidth(ImmersiveArtGeometry.START_WIDTH_FRACTION)
        } else {
            Modifier.fillMaxWidth().fillMaxHeight(ImmersiveArtGeometry.MAX_HEIGHT_FRACTION)
        }
    Box(modifier = box) {
        CompositionLocalProvider(LocalWholeLoop provides WholeLoop(atStart, fade, stillUnderLoop)) { animatedArtwork() }
    }
}

/**
 * Whether the still cover under a motion loop is hidden: once the loop has faded in, so what shows beside the loop
 * or through its faded edge is what the look puts behind the art, and never the album cover.
 */
@Stable
internal class StillUnderLoop {
    private var coveredBy by mutableStateOf<Any?>(null)
    val hidden: Boolean get() = coveredBy != null

    fun cover(loop: Any) {
        coveredBy = loop
    }

    /** Shows the still again, unless another loop covers it by now. */
    fun uncover(loop: Any) {
        if (coveredBy == loop) coveredBy = null
    }
}

@Composable
internal fun Modifier.hiddenUnderLoop(still: StillUnderLoop?): Modifier {
    if (still == null) return this
    val alpha =
        animateFloatAsState(
            targetValue = if (still.hidden) 0f else 1f,
            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
            label = "stillUnderLoop",
        )
    return graphicsLayer { this.alpha = alpha.value }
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
            model = rememberStillModel(targetUrl),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            alignment = alignment,
        )
    }
}

/** The request for the still at [url], without a video thumbnail's black bars. */
@Composable
internal fun rememberStillModel(url: String?): ImageRequest? {
    val context = LocalContext.current
    return remember(url) {
        url?.let {
            ImageRequest
                .Builder(context)
                .data(it)
                .withoutStillBars(it)
                .build()
        }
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
 * fades out where the mirror fades in, so the loop melts into the mirror instead of ending at a line. It copies its
 * frames into [frames] for a mirror of its own, and records itself into [live] for one that follows every frame.
 */
@Composable
internal fun ReflectionLoopLayer(
    animatedArtwork: @Composable () -> Unit,
    frames: ReflectionFrames? = null,
    live: GraphicsLayer? = null,
) {
    // A mirror of the very same frame meets the loop with no line, so only a slower one needs the seam faded.
    val edge = if (live != null) Modifier.recordedIn(live) else Modifier.reflectionSeamFade()
    Box(modifier = Modifier.wholeCoverBox(atStart = false).then(edge)) {
        CompositionLocalProvider(LocalReflectionFrames provides frames) { animatedArtwork() }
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
