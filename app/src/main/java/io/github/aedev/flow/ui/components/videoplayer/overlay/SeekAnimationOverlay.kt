package io.github.aedev.flow.ui.components.videoplayer.overlay

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowLeft
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.DoubleTapSeekZone
import io.github.aedev.flow.data.local.SeekIndicatorStyle
import io.github.aedev.flow.ui.theme.PlayerScrimContent

private const val SEEK_RIPPLE_ALPHA = 0.15f
private const val SEEK_RIPPLE_PULSE_ALPHA = 0.28f
private val ChevronTravel = 24.dp
private val ChevronSize = 26.dp
private val ChapterTitleMaxWidth = 200.dp

/** A two-finger double tap that just moved to another chapter. Each skip is a new instance. */
internal class ChapterSkipFeedback(
    val title: String,
    val forward: Boolean,
)

@Composable
internal fun SeekAnimationOverlay(
    showSeekBack: Boolean,
    showSeekForward: Boolean,
    seekSeconds: Int = 10,
    zoneFraction: Float = DoubleTapSeekZone.NORMAL.sideFraction,
    chapterSkip: ChapterSkipFeedback? = null,
    showChapterSkip: Boolean = false,
    style: SeekIndicatorStyle = SeekIndicatorStyle.DOME,
    modifier: Modifier = Modifier,
) {
    val fadeSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val chapterBack = showChapterSkip && chapterSkip?.forward == false
    val chapterForward = showChapterSkip && chapterSkip?.forward == true
    val pulseKey = if (showChapterSkip && chapterSkip != null) chapterSkip.hashCode() else seekSeconds
    val pill = style == SeekIndicatorStyle.PILL
    val seekLabel: @Composable (Boolean) -> Unit = { forward ->
        if (pill) {
            SeekIndicatorPill(forward = forward, text = seekSecondsText(forward, seekSeconds), pulseKey = seekSeconds)
        } else {
            SeekChevronLabel(forward = forward, seconds = seekSeconds)
        }
    }
    val chapterLabel: @Composable (Boolean) -> Unit = { forward ->
        val title = chapterSkip?.title.orEmpty()
        if (pill) {
            SeekIndicatorPill(forward = forward, text = title, pulseKey = pulseKey)
        } else {
            SeekChevronLabel(forward = forward, text = title)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (!pill) {
            SeekZoneRipples(
                showBack = showSeekBack || chapterBack,
                showForward = showSeekForward || chapterForward,
                pulseKey = pulseKey,
                zoneFraction = zoneFraction,
            )
        }

        AnimatedVisibility(
            visible = showSeekBack,
            enter = fadeIn(fadeSpec),
            // Exit instantly when switching to forward (no overlap), otherwise fade normally.
            exit = if (showSeekForward) fadeOut(snap()) else fadeOut(fadeSpec),
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 48.dp),
        ) {
            seekLabel(false)
        }

        AnimatedVisibility(
            visible = showSeekForward,
            enter = fadeIn(fadeSpec),
            // Exit instantly when switching to backward (no overlap), otherwise fade normally.
            exit = if (showSeekBack) fadeOut(snap()) else fadeOut(fadeSpec),
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 48.dp),
        ) {
            seekLabel(true)
        }

        AnimatedVisibility(
            visible = chapterBack,
            enter = fadeIn(fadeSpec),
            exit = fadeOut(fadeSpec),
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 48.dp),
        ) {
            chapterLabel(false)
        }

        AnimatedVisibility(
            visible = chapterForward,
            enter = fadeIn(fadeSpec),
            exit = fadeOut(fadeSpec),
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 48.dp),
        ) {
            chapterLabel(true)
        }
    }
}

/** The dome behind each side of a double-tap seek. */
@Composable
private fun BoxScope.SeekZoneRipples(
    showBack: Boolean,
    showForward: Boolean,
    pulseKey: Int,
    zoneFraction: Float,
) {
    SeekZoneRipple(
        visible = showBack,
        forward = false,
        pulseKey = pulseKey,
        modifier =
            Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .fillMaxWidth(zoneFraction),
    )

    SeekZoneRipple(
        visible = showForward,
        forward = true,
        pulseKey = pulseKey,
        modifier =
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .fillMaxWidth(zoneFraction),
    )
}

@Composable
private fun seekSecondsText(
    forward: Boolean,
    seconds: Int,
): String =
    stringResource(
        if (forward) R.string.player_seek_seconds_forward else R.string.player_seek_seconds_back,
        seconds,
    )

@Composable
private fun SeekChevronLabel(
    forward: Boolean,
    seconds: Int,
) {
    SeekChevronLabel(forward = forward, text = seekSecondsText(forward, seconds))
}

/**
 * The tinted zone that flashes behind a double-tap seek.
 *
 * Drawn as an oversized circle clipped to the zone so the outer edge sits flush against the screen
 * while the inner edge bulges — the shape reads as "this side of the player reacted" without any
 * shadow or glow. The animated alpha is read inside `graphicsLayer`, so repeated taps repaint
 * without recomposing anything.
 */
@Composable
private fun SeekZoneRipple(
    visible: Boolean,
    forward: Boolean,
    pulseKey: Int,
    modifier: Modifier = Modifier,
) {
    val rippleAlpha = remember { Animatable(0f) }
    val fadeSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()

    LaunchedEffect(visible, pulseKey) {
        if (visible) {
            rippleAlpha.snapTo(SEEK_RIPPLE_PULSE_ALPHA)
            rippleAlpha.animateTo(SEEK_RIPPLE_ALPHA, fadeSpec)
        } else {
            rippleAlpha.animateTo(0f, fadeSpec)
        }
    }

    Canvas(
        modifier = modifier.graphicsLayer { alpha = rippleAlpha.value },
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        // Smallest radius whose circle still covers both corners on the flush edge, so the shape
        // never leaves a sliver of untinted video at the screen border.
        val radius = w / 2f + (h * h) / (8f * w)
        val centerX = if (forward) radius else w - radius

        clipRect(left = 0f, top = 0f, right = w, bottom = h) {
            drawCircle(
                color = PlayerScrimContent,
                radius = radius,
                center = Offset(centerX, h / 2f),
            )
        }
    }
}

/**
 * The chevrons that chase the seek direction.
 *
 * The transition lives inside the `AnimatedVisibility` content, so it is cancelled with the label
 * once the seek indicator leaves; while it runs, its travel and alpha are applied in
 * `graphicsLayer` so the 800ms loop repaints without recomposing or re-laying out the row.
 */
@Composable
private fun SeekChevronLabel(
    forward: Boolean,
    text: String,
) {
    val infiniteTransition = rememberInfiniteTransition(label = "chevron")

    val progress =
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(800, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
            label = "chevronProgress",
        )

    val chevronModifier =
        Modifier.graphicsLayer {
            val value = progress.value
            val travel = ChevronTravel.toPx() * LinearOutSlowInEasing.transform(value)
            translationX = if (forward) travel else -travel
            alpha =
                when {
                    value < 0.2f -> value * 5f
                    value > 0.5f -> (1f - value) * 2f
                    else -> 1f
                }.coerceIn(0f, 1f)
        }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (!forward) {
            SeekChevron(forward = false, modifier = chevronModifier)
        }
        Text(
            text = text,
            color = PlayerScrimContent,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = ChapterTitleMaxWidth),
        )
        if (forward) {
            SeekChevron(forward = true, modifier = chevronModifier)
        }
    }
}

@Composable
private fun SeekChevron(
    forward: Boolean,
    modifier: Modifier = Modifier,
) {
    Icon(
        imageVector =
            if (forward) {
                Icons.Rounded.KeyboardDoubleArrowRight
            } else {
                Icons.Rounded.KeyboardDoubleArrowLeft
            },
        contentDescription = null,
        tint = PlayerScrimContent,
        modifier = modifier.size(ChevronSize),
    )
}
