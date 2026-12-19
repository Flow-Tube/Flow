package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import io.github.aedev.flow.data.local.ImmersiveArtworkLook
import io.github.aedev.flow.data.local.ImmersiveBehindArt
import io.github.aedev.flow.data.local.MusicPlayerBackgroundStyle
import io.github.aedev.flow.ui.components.musicplayer.common.ImmersiveArt
import io.github.aedev.flow.ui.components.musicplayer.common.PlayerBackdropColors
import io.github.aedev.flow.ui.theme.MusicPlayerTrueBlack

@Composable
fun PlayerBackground(
    thumbnailUrl: String?,
    style: MusicPlayerBackgroundStyle,
    backdrop: PlayerBackdropColors,
    modifier: Modifier = Modifier,
    // Landscape layouts put the immersive art on the start side, where the controls are not.
    artworkAtStart: Boolean = false,
    // Immersive only: the album's motion artwork, playing where the still art is.
    animatedArtwork: (@Composable () -> Unit)? = null,
    // Covers to have ready in Coil's memory, for a layout whose artwork box doesn't load its neighbours.
    preloadCovers: List<String> = emptyList(),
    // Shapes only: whose shape the background draws.
    trackId: String = "",
    // Moving colours only: whether the field may drift, false while the player is hidden or the song paused.
    motionRunning: Boolean = false,
    // Immersive only: how far the art fades into the ground, read while drawing so a fade never recomposes.
    dim: () -> Float = { 0f },
    // Immersive only: the art fades under a scrim it shows through, instead of into the ground.
    dimWithScrim: Boolean = false,
    // Immersive only: what the art fades into instead of the ground when it is not dimmed under a scrim.
    hiddenArt: (@Composable () -> Unit)? = null,
    // Immersive only: whether a still cover fills the top of the screen or shows whole, and whether the art shows in full.
    immersiveArt: ImmersiveArt = ImmersiveArt(),
) {
    val context = LocalContext.current
    LaunchedEffect(preloadCovers) { preloadCovers.forEach { context.imageLoader.execute(ImageRequest.Builder(context).data(it).build()) } }
    val ground = backdrop.ground

    val base =
        animateColorAsState(
            targetValue =
                when (style) {
                    MusicPlayerBackgroundStyle.DEFAULT -> MaterialTheme.colorScheme.surface
                    MusicPlayerBackgroundStyle.BLACK -> MusicPlayerTrueBlack
                    else -> ground
                },
            animationSpec = MaterialTheme.motionScheme.slowEffectsSpec(),
            label = "playerBackgroundBase",
        )
    // A cover tap can switch the style while the player is open, so one style fades into the next.
    Crossfade(
        targetState = style,
        modifier = modifier.fillMaxSize().drawBehind { drawRect(base.value) },
        animationSpec = MaterialTheme.motionScheme.slowEffectsSpec(),
        label = "playerBackgroundStyle",
    ) { shown ->
        Box(modifier = Modifier.fillMaxSize()) {
            PlayerBackgroundLayers(
                shown,
                thumbnailUrl,
                backdrop,
                artworkAtStart,
                animatedArtwork,
                trackId,
                motionRunning,
                dim,
                dimWithScrim,
                hiddenArt,
                immersiveArt,
            )
        }
    }
}

@Composable
private fun PlayerBackgroundLayers(
    style: MusicPlayerBackgroundStyle,
    thumbnailUrl: String?,
    backdrop: PlayerBackdropColors,
    artworkAtStart: Boolean,
    animatedArtwork: (@Composable () -> Unit)?,
    trackId: String,
    motionRunning: Boolean,
    dim: () -> Float,
    dimWithScrim: Boolean,
    hiddenArt: (@Composable () -> Unit)?,
    immersiveArt: ImmersiveArt,
) {
    val baseColor = backdrop.base.copy(alpha = 0.78f)
    val accentColor = backdrop.accent.copy(alpha = 0.72f)
    val ground = backdrop.ground
    when (style) {
        MusicPlayerBackgroundStyle.DEFAULT, MusicPlayerBackgroundStyle.BLACK -> {
            Unit
        }

        MusicPlayerBackgroundStyle.COLOR -> {
            Box(modifier = Modifier.fillMaxSize().background(baseColor))
        }

        MusicPlayerBackgroundStyle.COVER_COLOURS, MusicPlayerBackgroundStyle.MOVING_COLOURS -> {
            CoverColoursLayer(
                thumbnailUrl = thumbnailUrl,
                ground = ground,
                moving = style == MusicPlayerBackgroundStyle.MOVING_COLOURS,
                running = motionRunning,
            )
        }

        MusicPlayerBackgroundStyle.LIQUID -> {
            LiquidCoverLayer(thumbnailUrl = thumbnailUrl, ground = ground, running = motionRunning)
        }

        MusicPlayerBackgroundStyle.SHAPES -> {
            CoverShapesLayer(trackId = trackId, own = backdrop.accent, partner = backdrop.base)
        }

        MusicPlayerBackgroundStyle.BLUR -> {
            BlurredArtworkLayer(thumbnailUrl = rememberLoadedCover(thumbnailUrl), alpha = 0.62f)
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(ground.copy(alpha = 0.58f)),
            )
        }

        MusicPlayerBackgroundStyle.GRADIENT -> {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops =
                                    arrayOf(
                                        0.00f to accentColor,
                                        0.38f to baseColor,
                                        0.72f to ground.copy(alpha = 0.88f),
                                        1.00f to ground,
                                    ),
                            ),
                        ),
            )
        }

        MusicPlayerBackgroundStyle.IMMERSIVE -> {
            // Issue #954: full-bleed artwork holds the top of the screen, then hands off to
            // its own blurred continuation and a scrim so the controls stay readable. Full
            // artwork (#2439) drops all three and shows the art itself behind the controls.
            val cover = rememberLoadedCover(thumbnailUrl)
            val layers = immersiveLayers(immersiveArt, artworkAtStart)
            if (layers.blur) {
                when (immersiveArt.behind) {
                    ImmersiveBehindArt.BLUR -> BlurredArtworkLayer(thumbnailUrl = cover, alpha = 0.85f, crossfadeMillis = 450)
                    ImmersiveBehindArt.COVER_COLOURS -> CoverColoursLayer(cover, ground, moving = false, running = false)
                    ImmersiveBehindArt.PLAIN -> Unit
                }
            }
            when (immersiveArt.look) {
                ImmersiveArtworkLook.FILL -> {
                    ImmersiveArtworkLayer(
                        thumbnailUrl = cover,
                        atStart = artworkAtStart,
                        animatedArtwork = animatedArtwork,
                        fade = layers.fade,
                        fillScreen = layers.fillScreen,
                    )
                }

                ImmersiveArtworkLook.WHOLE_COVER, ImmersiveArtworkLook.REFLECTION -> {
                    val loopFrames =
                        if (layers.reflection && animatedArtwork != null) {
                            remember(cover, immersiveArt.movingReflection) { ReflectionFrames(immersiveArt.movingReflection) }
                        } else {
                            null
                        }
                    val stillUnderLoop = remember { StillUnderLoop() }
                    WholeCoverLayer(
                        thumbnailUrl = cover,
                        atStart = artworkAtStart,
                        fade = layers.fade,
                        stillUnderLoop = stillUnderLoop,
                    )
                    // Over the cover: the mirror fades in across its bottom, so the two meet with no line.
                    if (layers.reflection) ReflectionBleedLayer(thumbnailUrl = cover)
                    if (loopFrames != null) LoopReflectionLayer(loopFrames)
                    when {
                        animatedArtwork == null -> {
                            Unit
                        }

                        layers.reflection -> {
                            ReflectionLoopLayer(animatedArtwork, loopFrames)
                        }

                        else -> {
                            WholeLoopLayer(
                                animatedArtwork = animatedArtwork,
                                atStart = artworkAtStart,
                                stillUnderLoop = stillUnderLoop,
                                fade = layers.fade,
                            )
                        }
                    }
                }
            }
            if (layers.shade) ImmersiveShade(atStart = artworkAtStart, art = immersiveArt.look, look = layers.shadeLook)
            // Lyrics in place hide or dim the art behind them, which would otherwise make them hard to read.
            if (hiddenArt != null && !dimWithScrim) {
                HiddenArtLayer(dim, hiddenArt)
            } else {
                val dimColor = if (dimWithScrim) MaterialTheme.colorScheme.scrim else ground
                Box(
                    modifier =
                        Modifier.fillMaxSize().drawBehind {
                            val alpha = dim()
                            if (alpha > 0f) drawRect(dimColor, alpha = alpha)
                        },
                )
            }
        }

        MusicPlayerBackgroundStyle.BLUR_GRADIENT -> {
            BlurredArtworkLayer(thumbnailUrl = rememberLoadedCover(thumbnailUrl), alpha = 0.55f)
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops =
                                    arrayOf(
                                        0.00f to ground.copy(alpha = 0.40f),
                                        0.30f to accentColor.copy(alpha = 0.22f),
                                        0.55f to baseColor.copy(alpha = 0.34f),
                                        0.80f to ground.copy(alpha = 0.80f),
                                        1.00f to ground.copy(alpha = 0.95f),
                                    ),
                            ),
                        ),
            )
        }
    }
}

/**
 * Immersive's shade, darkest at the bottom where the controls sit. In a landscape window it comes in across
 * [ImmersiveArtGeometry.landscapeShadeRamp] on the details side, so the cover beside them keeps its own colours (#2439).
 */
@Composable
private fun ImmersiveShade(
    atStart: Boolean,
    art: ImmersiveArtworkLook,
    look: ImmersiveShadeLook,
) {
    val brush =
        when (look) {
            ImmersiveShadeLook.FILL -> ImmersiveShadeBrush
            ImmersiveShadeLook.WHOLE_COVER -> WholeCoverShadeBrush
            ImmersiveShadeLook.REFLECTION -> ReflectionShadeBrush
        }
    if (!atStart) {
        Box(modifier = Modifier.fillMaxSize().drawBehind { drawRect(brush) })
        return
    }
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawBehind {
                    val ramp = ImmersiveArtGeometry.landscapeShadeRamp(size.width.toInt(), size.height.toInt(), art)
                    val rtl = layoutDirection == LayoutDirection.Rtl
                    drawRect(brush)
                    drawRect(
                        brush =
                            Brush.horizontalGradient(
                                0f to Color.Transparent,
                                1f to Color.Black,
                                startX = if (rtl) size.width - ramp.first else ramp.first.toFloat(),
                                endX = if (rtl) size.width - ramp.last else ramp.last.toFloat(),
                            ),
                        blendMode = BlendMode.DstIn,
                    )
                },
    )
}

/**
 * A whole cover sits over its own blurred copy, which can be light: this starts below the cover, is enough for the
 * title by the time it gets there, and barely grows from there, so the lower half never turns dark.
 */
private val WholeCoverShadeBrush =
    Brush.verticalGradient(
        colorStops =
            arrayOf(
                0.00f to Color.Transparent,
                0.44f to Color.Transparent,
                0.60f to Color.Black.copy(alpha = 0.34f),
                1.00f to Color.Black.copy(alpha = 0.5f),
            ),
    )

/** Reflection's mirror already fades into the ground, so its shade only starts at the title, and stays light. */
private val ReflectionShadeBrush =
    Brush.verticalGradient(
        colorStops =
            arrayOf(
                0.00f to Color.Transparent,
                0.55f to Color.Transparent,
                0.70f to Color.Black.copy(alpha = 0.12f),
                1.00f to Color.Black.copy(alpha = 0.5f),
            ),
    )

private val ImmersiveShadeBrush =
    Brush.verticalGradient(
        colorStops =
            arrayOf(
                0.00f to Color.Transparent,
                0.52f to Color.Black.copy(alpha = 0.28f),
                1.00f to Color.Black.copy(alpha = 0.86f),
            ),
    )

/**
 * The cover to draw for [url]: the previous one until [url] is in Coil's memory, so a crossfade always
 * has both pictures. A failed load lets go too, so the art can't stay stuck on the old song.
 */
@Composable
private fun rememberLoadedCover(url: String?): String? {
    val context = LocalContext.current
    var loaded by remember { mutableStateOf(url) }
    LaunchedEffect(url) {
        if (url != null) context.imageLoader.execute(ImageRequest.Builder(context).data(url).build())
        loaded = url
    }
    return loaded
}

@Composable
internal fun BlurredArtworkLayer(
    thumbnailUrl: String?,
    alpha: Float,
    crossfadeMillis: Int = 800,
) {
    AnimatedContent(
        targetState = thumbnailUrl,
        transitionSpec = { fadeIn(tween(crossfadeMillis)) togetherWith fadeOut(tween(crossfadeMillis)) },
        label = "playerBackgroundArt",
    ) { targetUrl ->
        AsyncImage(
            model = targetUrl,
            contentDescription = null,
            modifier =
                Modifier
                    .fillMaxSize()
                    .blur(150.dp),
            alpha = alpha,
            contentScale = ContentScale.Crop,
        )
    }
}

/** Composed only while any of it shows, and faded in the draw phase so the fade never recomposes. */
@Composable
private fun HiddenArtLayer(
    dim: () -> Float,
    content: @Composable () -> Unit,
) {
    val currentDim by rememberUpdatedState(dim)
    val shown by remember { derivedStateOf { currentDim() > 0f } }
    if (!shown) return
    Box(modifier = Modifier.fillMaxSize().graphicsLayer { alpha = currentDim() }) { content() }
}
