package io.github.aedev.flow.ui.components.musicplayer.lyrics

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

private val DotSize = 10.dp
private val DotGap = 12.dp
private val IndicatorHeight = 64.dp

/**
 * An instrumental break: three dots that fill one after another with the break's progress and
 * breathe while music plays, then fade as the next line approaches.
 */
@Composable
internal fun IntervalIndicator(
    gapStartMs: Long,
    gapEndMs: Long,
    positionProvider: () -> Long,
    visible: Boolean,
    animate: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val shown = remember { Animatable(0f) }
    LaunchedEffect(visible) { shown.animateTo(if (visible) 1f else 0f, tween(240)) }
    val breathe =
        if (animate && visible) {
            val transition = rememberInfiniteTransition(label = "instrumentalBreath")
            transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(1_600, easing = LinearEasing), RepeatMode.Restart),
                label = "instrumentalBreathPhase",
            )
        } else {
            null
        }
    val description = stringResource(R.string.ui_instrumental)

    Box(
        modifier =
            modifier
                .layout { measurable, constraints ->
                    val height = (IndicatorHeight.roundToPx() * shown.value).roundToInt()
                    val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = IndicatorHeight.roundToPx()))
                    layout(placeable.width, height) { placeable.place(0, (height - placeable.height) / 2) }
                }.graphicsLayer { alpha = shown.value }
                .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.width(DotSize * 3 + DotGap * 2).height(DotSize * 2)) {
            val span = (gapEndMs - gapStartMs).coerceAtLeast(1)
            val progress = ((positionProvider() - gapStartMs).toFloat() / span).coerceIn(0f, 1f)
            val handOff = ((1f - progress) / 0.12f).coerceIn(0f, 1f)
            val breath = breathe?.value?.let { 1f + 0.08f * sin(it * 2f * PI.toFloat()) } ?: 1f
            val radius = DotSize.toPx() / 2f
            val step = DotSize.toPx() + DotGap.toPx()
            repeat(3) { i ->
                val fill = (progress * 3f - i).coerceIn(0f, 1f)
                drawCircle(
                    color = color.copy(alpha = (0.22f + 0.78f * fill) * handOff),
                    radius = radius * (0.8f + 0.25f * fill) * breath,
                    center = Offset(radius + step * i, size.height / 2f),
                )
            }
        }
    }
}
