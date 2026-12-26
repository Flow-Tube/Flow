package io.github.aedev.flow.ui.components.shared

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeMute
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.GestureOverlayStyle
import io.github.aedev.flow.utils.formatMultiplierLabel

/**
 * The brightness read-out shown mid-swipe.
 *
 * The level is read inside the `AnimatedVisibility` content, so the swipe recomposes the read-out
 * and nothing above it, and the whole thing — including the spring that chases the level — stops
 * existing the moment the gesture ends.
 */
@Composable
fun BrightnessOverlay(
    isVisible: Boolean,
    brightnessLevel: () -> Float,
    style: GestureOverlayStyle,
    modifier: Modifier = Modifier,
) {
    GestureLevelHud(isVisible = isVisible, modifier = modifier) {
        val level = brightnessLevel()
        val isAuto = level < 0f
        val animatedBrightness =
            animateFloatAsState(
                targetValue = if (isAuto) 0f else level.coerceIn(0f, 1f),
                animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                label = "brightness",
            )
        val iconVector =
            if (isAuto) {
                Icons.Rounded.BrightnessAuto
            } else if (level > 0.7f) {
                Icons.Rounded.BrightnessHigh
            } else if (level > 0.3f) {
                Icons.Rounded.BrightnessMedium
            } else {
                Icons.Rounded.BrightnessLow
            }

        GestureLevelHudContent(
            style = style,
            icon = iconVector,
            valueLabel =
                if (isAuto) {
                    stringResource(R.string.player_brightness_auto)
                } else {
                    stringResource(R.string.player_gesture_level_percent, (level.coerceIn(0f, 1f) * 100).toInt())
                },
            progress = { animatedBrightness.value.coerceIn(0f, 1f) },
            indicatorColor = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
fun VolumeOverlay(
    isVisible: Boolean,
    volumeLevel: () -> Float,
    style: GestureOverlayStyle,
    maxVolumeLevel: Float = 2f,
    modifier: Modifier = Modifier,
) {
    GestureLevelHud(isVisible = isVisible, modifier = modifier) {
        val level = volumeLevel()
        val ceiling = maxVolumeLevel.coerceAtLeast(1f)
        val animatedVolume =
            animateFloatAsState(
                targetValue = level.coerceIn(0f, ceiling),
                animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                label = "volume",
            )
        val iconVector =
            if (level > 0.6f) {
                Icons.AutoMirrored.Rounded.VolumeUp
            } else if (level > 0.1f) {
                Icons.AutoMirrored.Rounded.VolumeDown
            } else {
                Icons.AutoMirrored.Rounded.VolumeMute
            }
        val indicatorColor =
            if (level > 1f) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.primary
            }

        GestureLevelHudContent(
            style = style,
            icon = iconVector,
            valueLabel = stringResource(R.string.player_gesture_level_percent, (level * 100).toInt()),
            // The track runs to system maximum, not to the boost ceiling: scaled to the ceiling a
            // full-volume bar sits at half while the label reads 100%, which reads as a bug. Past
            // the ceiling the bar stays full and turns to the error colour while the number climbs.
            progress = { animatedVolume.value.coerceIn(0f, 1f) },
            indicatorColor = indicatorColor,
        )
    }
}

/** The speed read-out shown mid speed swipe, on the same track as brightness and volume. */
@Composable
fun SpeedSwipeOverlay(
    isVisible: Boolean,
    speed: () -> Float,
    style: GestureOverlayStyle,
    modifier: Modifier = Modifier,
) {
    GestureLevelHud(isVisible = isVisible, modifier = modifier) {
        val value = speed()
        val animatedProgress =
            animateFloatAsState(
                targetValue = ((value - MIN_PLAYBACK_SPEED) / (MAX_SLIDER_PLAYBACK_SPEED - MIN_PLAYBACK_SPEED)).coerceIn(0f, 1f),
                animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                label = "speed",
            )
        GestureLevelHudContent(
            style = style,
            icon = Icons.Rounded.Speed,
            valueLabel = formatMultiplierLabel(value, maxValue = MAX_SLIDER_PLAYBACK_SPEED),
            progress = { animatedProgress.value },
            indicatorColor = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun GestureLevelHud(
    isVisible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(
        visible = isVisible,
        enter =
            fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) +
                scaleIn(
                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                    initialScale = 0.86f,
                ),
        exit =
            fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()) +
                scaleOut(MaterialTheme.motionScheme.fastSpatialSpec(), targetScale = 0.92f),
        modifier = modifier,
        content = { content() },
    )
}

/**
 * The read-out itself, in whichever shape the user picked (#1029).
 *
 * Every style takes the same four inputs, and the icon always sits outside the track rather than on
 * top of it — an icon over the filled part of a bar loses its contrast the moment the level passes
 * it. The fraction arrives as a provider throughout, so the spring driving it repaints the
 * indicator without recomposing the HUD around it.
 */
@Composable
private fun GestureLevelHudContent(
    style: GestureOverlayStyle,
    icon: ImageVector,
    valueLabel: String,
    progress: () -> Float,
    indicatorColor: Color,
) {
    when (style) {
        GestureOverlayStyle.CIRCULAR -> {
            CircularLevelHud(icon, valueLabel, progress, indicatorColor)
        }

        GestureOverlayStyle.VERTICAL -> {
            VerticalLevelHud(icon, valueLabel, progress, indicatorColor)
        }

        GestureOverlayStyle.HORIZONTAL -> {
            HorizontalLevelHud(icon, valueLabel, progress, indicatorColor)
        }

        GestureOverlayStyle.MINIMAL -> {
            MinimalLevelHud(icon, valueLabel)
        }

        GestureOverlayStyle.SLIM -> {
            SlimLevelHud(icon, valueLabel, progress, indicatorColor)
        }
    }
}

/**
 * Where a read-out that is not the standing Vertical bar sits. The ring is a badge, not a bar: it
 * belongs in the middle of the picture, where the eye is. The others read out at the top.
 */
fun centredGestureHudAlignment(style: GestureOverlayStyle): Alignment =
    if (style == GestureOverlayStyle.CIRCULAR) Alignment.Center else Alignment.TopCenter

/** The level every style previews at, so the picker compares shapes rather than numbers. */
private const val PREVIEW_LEVEL = 0.62f
private const val PREVIEW_LEVEL_PERCENT = 62

/** The standing bar is half again as tall as the rest; scaled so all four preview at one height. */
private const val VERTICAL_PREVIEW_SCALE = 0.62f

/**
 * One style's read-out on its own, for the picker that chooses between them.
 *
 * The real component rather than a drawing of it, so the picker keeps showing what the gesture
 * actually draws however these are changed later.
 */
@Composable
fun GestureLevelHudPreview(
    style: GestureOverlayStyle,
    modifier: Modifier = Modifier,
) {
    val previewScale = if (style == GestureOverlayStyle.VERTICAL) VERTICAL_PREVIEW_SCALE else 1f
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Box(
            modifier =
                Modifier.graphicsLayer {
                    scaleX = previewScale
                    scaleY = previewScale
                },
        ) {
            GestureLevelHudContent(
                style = style,
                icon = Icons.AutoMirrored.Rounded.VolumeUp,
                valueLabel = stringResource(R.string.player_gesture_level_percent, PREVIEW_LEVEL_PERCENT),
                progress = { PREVIEW_LEVEL },
                indicatorColor = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
