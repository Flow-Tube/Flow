package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.LayoutDirection
import io.github.aedev.flow.data.local.ImmersiveArtworkLook
import io.github.aedev.flow.data.local.ImmersiveBehindArt
import io.github.aedev.flow.data.local.ReflectionMotion
import io.github.aedev.flow.ui.components.musicplayer.common.ImmersiveArt
import io.github.aedev.flow.ui.components.musicplayer.common.PlayerBackdropColors

/** The Immersive background style: the art itself at the top of the screen, what sits behind it, its shade and its dim. */
@Composable
internal fun ImmersiveBackground(
    thumbnailUrl: String?,
    backdrop: PlayerBackdropColors,
    artworkAtStart: Boolean,
    animatedArtwork: (@Composable () -> Unit)?,
    motionRunning: Boolean,
    dim: () -> Float,
    dimWithScrim: Boolean,
    hiddenArt: (@Composable () -> Unit)?,
    immersiveArt: ImmersiveArt,
) {
    // Issue #954: full-bleed artwork holds the top of the screen, then hands off to
    // its own blurred continuation and a scrim so the controls stay readable. Fill
    // (#2439) drops all three and shows the art itself behind the controls.
    val ground = backdrop.ground
    val cover = rememberLoadedCover(thumbnailUrl)
    val layers = immersiveLayers(immersiveArt, artworkAtStart)
    // Liquid stops while lyrics in place hide the whole background.
    val currentDim by rememberUpdatedState(dim)
    val hidesArt by rememberUpdatedState(hiddenArt != null && !dimWithScrim)
    val artHidden by remember { derivedStateOf { hidesArt && currentDim() >= 1f } }
    val behindRunning = motionRunning && !artHidden
    if (layers.blur) {
        BehindArt(immersiveArt.behind, cover, backdrop, behindRunning)
    } else if (layers.reflection) {
        BesideReflection(artworkAtStart) { BehindArt(immersiveArt.behind, cover, backdrop, behindRunning) }
    }
    when {
        // Fade stays in this one layer as the phone turns: moving its loop to another would blank the video.
        immersiveArt.look.fills() -> {
            ImmersiveArtworkLayer(
                thumbnailUrl = cover,
                atStart = artworkAtStart,
                animatedArtwork = animatedArtwork,
                fade = layers.fade,
                fillScreen = layers.fillScreen,
                cropped = layers.cropped,
            )
        }

        layers.ambient -> {
            AmbientArtworkLayer(thumbnailUrl = cover, atStart = artworkAtStart, animatedArtwork = animatedArtwork)
        }

        else -> {
            val reflectionStyle = ReflectionStyle(tint = layers.shade, blur = immersiveArt.reflectionBlur)
            val live = immersiveArt.reflectionMotion == ReflectionMotion.REAL_TIME && liveReflectionSupported
            val slowMotion = immersiveArt.reflectionMotion != ReflectionMotion.OFF && !live
            val loopFrames =
                if (layers.reflection && animatedArtwork != null) {
                    remember(cover, slowMotion, live, reflectionStyle, artworkAtStart) {
                        ReflectionFrames(slowMotion, reflectionStyle, live)
                    }
                } else {
                    null
                }
            val stillUnderLoop = remember { StillUnderLoop() }
            WholeCoverLayer(
                thumbnailUrl = cover,
                atStart = artworkAtStart,
                fade = layers.fade,
                square = layers.reflection,
                stillUnderLoop = stillUnderLoop,
            )
            // Over the cover: the mirror fades in across its edge, so the two meet with no line.
            if (layers.reflection) ReflectionBleedLayer(thumbnailUrl = cover, atStart = artworkAtStart, style = reflectionStyle)
            val liveLoop = if (loopFrames != null && live) rememberGraphicsLayer() else null
            if (loopFrames != null && liveLoop != null) {
                LiveReflectionLayer(liveLoop, loopFrames, artworkAtStart)
            } else if (loopFrames != null) {
                LoopReflectionLayer(loopFrames, artworkAtStart)
            }
            when {
                animatedArtwork == null -> {
                    Unit
                }

                layers.reflection -> {
                    ReflectionLoopLayer(animatedArtwork, artworkAtStart, loopFrames, liveLoop)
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

/** What sits behind the art; only Liquid moves, and only while [running]. */
@Composable
private fun BehindArt(
    behind: ImmersiveBehindArt,
    cover: String?,
    backdrop: PlayerBackdropColors,
    running: Boolean,
) {
    when (behind) {
        ImmersiveBehindArt.BLUR -> BlurredArtworkLayer(thumbnailUrl = cover, alpha = 0.85f, crossfadeMillis = 450)
        ImmersiveBehindArt.COVER_COLOURS -> CoverColoursLayer(cover, backdrop.ground, moving = false, running = false)
        ImmersiveBehindArt.PLAIN -> Unit
        ImmersiveBehindArt.LIQUID -> LiquidCoverLayer(thumbnailUrl = cover, ground = backdrop.ground, running = running)
        ImmersiveBehindArt.BLUR_GRADIENT -> BlurGradientBackgroundLayer(cover, backdrop)
    }
}

/** Reflection's mirror is only as wide as the cover, so a wider window shows [content] on both sides of it. */
@Composable
private fun BesideReflection(
    atStart: Boolean,
    content: @Composable () -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        if (ImmersiveArtGeometry.coverLeavesSides(constraints.maxWidth, constraints.maxHeight, atStart)) content()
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

/** The same shade under the full-screen cover's text in a landscape window. */
internal fun Modifier.coverTextShade(): Modifier = drawBehind { drawRect(WholeCoverShadeBrush) }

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
