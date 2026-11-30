package io.github.aedev.flow.ui.components.videoplayer.overlay

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.ui.theme.PlayerScrimAffordance
import io.github.aedev.flow.ui.theme.PlayerScrimContent
import kotlin.math.abs

private const val CHEVRON_COUNT = 3
private const val PULSE_SCALE = 1.08f
private val RestAlpha = listOf(0.4f, 0.7f, 1f)
private val ChevronSize = 22.dp
private val ChevronStep = 12.dp
private val PillPadding = 16.dp
private val PillVerticalPadding = 10.dp
private val ContentSpacing = 8.dp
private val TextMaxWidth = 200.dp

/**
 * The compact double-tap seek indicator: three chevrons and the running count on the player's
 * scrim affordance. Each new [pulseKey] (a tap, a chapter) runs one animation that sweeps a
 * highlight along the chevrons toward the seek and settles the pill from a small pulse. Its value
 * is read in `graphicsLayer`, so the sweep repaints without recomposing, and nothing runs once it
 * settles; the pill lives inside the overlay's `AnimatedVisibility`, so it leaves with it.
 */
@Composable
internal fun SeekIndicatorPill(
    forward: Boolean,
    text: String,
    pulseKey: Any,
    modifier: Modifier = Modifier,
) {
    val progress = remember { Animatable(1f) }
    val sweepSpec = MaterialTheme.motionScheme.slowEffectsSpec<Float>()
    LaunchedEffect(pulseKey) {
        progress.snapTo(0f)
        progress.animateTo(1f, sweepSpec)
    }

    Row(
        modifier =
            modifier
                .graphicsLayer {
                    val scale = PULSE_SCALE + (1f - PULSE_SCALE) * progress.value
                    scaleX = scale
                    scaleY = scale
                }.background(PlayerScrimAffordance, CircleShape)
                .padding(horizontal = PillPadding, vertical = PillVerticalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ContentSpacing),
    ) {
        if (!forward) SeekChevrons(forward = false, progress = { progress.value })
        SeekCount(text)
        if (forward) SeekChevrons(forward = true, progress = { progress.value })
    }
}

@Composable
private fun SeekChevrons(
    forward: Boolean,
    progress: () -> Float,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        repeat(CHEVRON_COUNT) { slot ->
            // Order along the seek: the chevron nearest the count first, the leading one last.
            val step = if (forward) slot else CHEVRON_COUNT - 1 - slot
            Icon(
                imageVector =
                    if (forward) {
                        Icons.AutoMirrored.Rounded.KeyboardArrowRight
                    } else {
                        Icons.AutoMirrored.Rounded.KeyboardArrowLeft
                    },
                contentDescription = null,
                tint = PlayerScrimContent,
                modifier =
                    Modifier
                        .width(ChevronStep)
                        .wrapContentWidth(unbounded = true)
                        .size(ChevronSize)
                        .graphicsLayer {
                            val head = progress() * (CHEVRON_COUNT + 1)
                            val highlight = (1f - abs(head - (step + 1))).coerceIn(0f, 1f)
                            alpha = maxOf(RestAlpha[step], highlight)
                        },
            )
        }
    }
}

@Composable
private fun SeekCount(text: String) {
    val fade = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val slide = MaterialTheme.motionScheme.fastSpatialSpec<IntOffset>()
    AnimatedContent(
        targetState = text,
        transitionSpec = {
            (slideInVertically(slide) { it / 2 } + fadeIn(fade))
                .togetherWith(slideOutVertically(slide) { -it / 2 } + fadeOut(fade))
                .using(SizeTransform(clip = false))
        },
        label = "seekCount",
    ) { value ->
        Text(
            text = value,
            color = PlayerScrimContent,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = TextMaxWidth),
        )
    }
}
