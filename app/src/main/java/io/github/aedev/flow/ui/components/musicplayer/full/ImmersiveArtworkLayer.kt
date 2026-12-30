package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.unit.LayoutDirection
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
    // Off for Fade beside a landscape window's details, which shows the art whole.
    cropped: Boolean = true,
) {
    val stillUnderLoop = remember { StillUnderLoop() }
    // The still and the loop each carry the same fade-out mask, so both melt into the blurred
    // continuation the same way.
    Box(modifier = Modifier.fillMaxSize().hiddenUnderLoop(stillUnderLoop)) {
        ImmersiveStill(thumbnailUrl, if (atStart || fillScreen) Alignment.Center else Alignment.TopCenter) { shape ->
            val box =
                when {
                    !cropped -> Modifier.wholeArtBox(atStart) { shape.aspect }
                    atStart -> Modifier.fillStartBox()
                    fillScreen -> Modifier.fillMaxSize()
                    else -> Modifier.immersiveArtBox { shape.aspect }
                }
            if (fade) box.immersiveFade(atStart, whole = !cropped) else box
        }
    }
    // The loop is placed by itself, at its own shape in a tall window, and fades on its own node: a fade drawn
    // over a parent box leaves a TextureView's frames unmasked, ending the loop on a hard edge.
    if (animatedArtwork != null) {
        Box(modifier = Modifier.fillMaxSize()) {
            CompositionLocalProvider(
                LocalWholeLoop provides WholeLoop(atStart, fade, stillUnderLoop, fill = cropped, fillScreen = fillScreen),
            ) { animatedArtwork() }
        }
    }
}

/**
 * The still cover uncropped at its own shape, fading out the way the filled art does unless [fade] is off. [square]
 * crops it to a square, which Reflection's mirror continues.
 */
@Composable
internal fun WholeCoverLayer(
    thumbnailUrl: String?,
    atStart: Boolean,
    fade: Boolean = true,
    square: Boolean = false,
    stillUnderLoop: StillUnderLoop? = null,
) {
    Box(modifier = Modifier.fillMaxSize().hiddenUnderLoop(stillUnderLoop)) {
        ImmersiveStill(thumbnailUrl, Alignment.Center) { shape ->
            val box = if (square) Modifier.wholeCoverBox(atStart) else Modifier.wholeArtBox(atStart) { shape.aspect }
            if (fade) box.immersiveFade(atStart, whole = true) else box
        }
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
    Box(modifier = Modifier.fillMaxSize()) {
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
    placement: (StillShape) -> Modifier,
) {
    AnimatedContent(
        targetState = thumbnailUrl,
        // The old cover stays solid under the new one, so the dark ground never shows through.
        transitionSpec = { fadeIn(tween(400)) togetherWith fadeOut(tween(durationMillis = 1, delayMillis = 400)) },
        label = "playerImmersiveArt",
    ) { targetUrl ->
        val shape = rememberStillShape(targetUrl)
        AsyncImage(
            model = rememberStillModel(targetUrl),
            contentDescription = null,
            onSuccess = shape::onLoaded,
            modifier = Modifier.fillMaxSize().then(remember(shape, placement) { placement(shape) }),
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
                        val from = if (whole) ImmersiveArtGeometry.WHOLE_START_FADE_START else ImmersiveArtGeometry.START_FADE_START
                        if (layoutDirection == LayoutDirection.Rtl) {
                            Brush.horizontalGradient(0f to Color.Transparent, 1f - from to Color.Black)
                        } else {
                            Brush.horizontalGradient(from to Color.Black, 1f to Color.Transparent)
                        }
                    } else {
                        Brush.verticalGradient(
                            ImmersiveArtGeometry.FADE_START to Color.Black,
                            1.00f to Color.Transparent,
                        )
                    },
                blendMode = BlendMode.DstIn,
            )
        }

/** Fade's box at the top of a tall window, [ImmersiveArtGeometry.fillHeight] tall for art of [aspect]. */
private fun Modifier.immersiveArtBox(aspect: () -> Float): Modifier =
    layout { measurable, constraints ->
        val height = ImmersiveArtGeometry.fillHeight(constraints.maxWidth, constraints.maxHeight, aspect())
        val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, height))
        layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, 0) }
    }

/** Whole art of [aspect] at its [ImmersiveArtGeometry.wholeArtRect]. */
private fun Modifier.wholeArtBox(
    atStart: Boolean,
    aspect: () -> Float,
): Modifier =
    layout { measurable, constraints ->
        val rect = ImmersiveArtGeometry.wholeArtRect(constraints.maxWidth, constraints.maxHeight, aspect(), atStart)
        val placeable = measurable.measure(Constraints.fixed(rect.width, rect.height))
        layout(constraints.maxWidth, constraints.maxHeight) { placeable.placeRelative(rect.left, rect.top) }
    }

/** Fill's box at the start of a landscape window, as wide as [ImmersiveArtGeometry.fillStartWidth]. */
private fun Modifier.fillStartBox(): Modifier =
    layout { measurable, constraints ->
        val width = ImmersiveArtGeometry.fillStartWidth(constraints.maxWidth, constraints.maxHeight)
        val placeable = measurable.measure(Constraints.fixed(width, constraints.maxHeight))
        layout(constraints.maxWidth, constraints.maxHeight) { placeable.placeRelative(0, 0) }
    }

/** The whole cover's square at its [ImmersiveArtGeometry] offset, measured from the parent's start corner. */
private fun Modifier.wholeCoverBox(atStart: Boolean): Modifier =
    layout { measurable, constraints ->
        val side = ImmersiveArtGeometry.wholeCoverSide(constraints.maxWidth, constraints.maxHeight, atStart)
        val offset = ImmersiveArtGeometry.wholeCoverOffset(constraints.maxWidth, constraints.maxHeight, atStart)
        val placeable = measurable.measure(Constraints.fixed(side, side))
        layout(constraints.maxWidth, constraints.maxHeight) { placeable.placeRelative(offset.x, offset.y) }
    }

/**
 * The motion loop cropped to the whole cover's square, so a tall loop never covers the mirror below it. Its bottom
 * fades out where the mirror fades in, so the loop melts into the mirror instead of ending at a line. It copies its
 * frames into [frames] for a mirror of its own, and records itself into [live] for one that follows every frame.
 */
@Composable
internal fun ReflectionLoopLayer(
    animatedArtwork: @Composable () -> Unit,
    atStart: Boolean,
    frames: ReflectionFrames? = null,
    live: GraphicsLayer? = null,
) {
    // A mirror of the very same frame meets the loop with no line, so only a slower one needs the seam faded.
    val edge = if (live != null) Modifier.recordedIn(live) else Modifier.reflectionSeamFade(atStart)
    Box(modifier = Modifier.wholeCoverBox(atStart).then(edge)) {
        CompositionLocalProvider(LocalReflectionFrames provides frames) { animatedArtwork() }
    }
}

private fun Modifier.reflectionSeamFade(atStart: Boolean): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            drawRect(
                brush =
                    when {
                        !atStart -> {
                            Brush.verticalGradient(1f - ReflectionBleed.LEAD to Color.Black, 1f to Color.Transparent)
                        }

                        layoutDirection == LayoutDirection.Rtl -> {
                            Brush.horizontalGradient(0f to Color.Transparent, ReflectionBleed.LEAD to Color.Black)
                        }

                        else -> {
                            Brush.horizontalGradient(1f - ReflectionBleed.LEAD to Color.Black, 1f to Color.Transparent)
                        }
                    },
                blendMode = BlendMode.DstIn,
            )
        }
