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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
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
    // Moving colours, Liquid and Immersive's Liquid behind the art: whether they may move, false while the player is hidden or the song paused.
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
            BlurBackgroundLayer(rememberLoadedCover(thumbnailUrl), ground)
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
            ImmersiveBackground(
                thumbnailUrl,
                backdrop,
                artworkAtStart,
                animatedArtwork,
                motionRunning,
                dim,
                dimWithScrim,
                hiddenArt,
                immersiveArt,
            )
        }

        MusicPlayerBackgroundStyle.BLUR_GRADIENT -> {
            BlurGradientBackgroundLayer(rememberLoadedCover(thumbnailUrl), backdrop)
        }
    }
}

/**
 * The cover to draw for [url]: the previous one until [url] is in Coil's memory, so a crossfade always
 * has both pictures. A failed load lets go too, so the art can't stay stuck on the old song.
 */
@Composable
internal fun rememberLoadedCover(url: String?): String? {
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

/** The Blur style: the blurred cover under the ground, so the controls keep their contrast. */
@Composable
internal fun BlurBackgroundLayer(
    cover: String?,
    ground: Color,
) {
    BlurredArtworkLayer(thumbnailUrl = cover, alpha = 0.62f)
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(ground.copy(alpha = 0.58f)),
    )
}

/** The Blur + gradient style: the blurred cover under a scrim in the cover's tones, darkest behind the controls. */
@Composable
internal fun BlurGradientBackgroundLayer(
    cover: String?,
    backdrop: PlayerBackdropColors,
) {
    val ground = backdrop.ground
    BlurredArtworkLayer(thumbnailUrl = cover, alpha = 0.55f)
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops =
                            arrayOf(
                                0.00f to ground.copy(alpha = 0.40f),
                                0.30f to backdrop.accent.copy(alpha = 0.22f),
                                0.55f to backdrop.base.copy(alpha = 0.34f),
                                0.80f to ground.copy(alpha = 0.80f),
                                1.00f to ground.copy(alpha = 0.95f),
                            ),
                    ),
                ),
    )
}
