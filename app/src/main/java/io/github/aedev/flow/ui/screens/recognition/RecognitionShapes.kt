@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.aedev.flow.ui.screens.recognition

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.aedev.flow.ui.components.shared.drawMorph
import io.github.aedev.flow.ui.components.shared.fittedToCircle
import io.github.aedev.flow.ui.utils.rememberSystemAnimationsEnabled
import kotlin.math.cos
import kotlin.math.sin

private val ShapesMaxSize = 320.dp
private val MicIconSize = 64.dp
private const val CENTRE_SHARE = 0.55f
private const val OUTER_RING = 0.43f
private const val INNER_RING = 0.36f
private const val SATELLITE_SHARE = 0.1f
private const val SATELLITE_SHRINK = 0.6f
private const val SATELLITE_STEP_DEGREES = 60f
private const val SATELLITE_TURN_STEP_DEGREES = 30f
private const val LEVEL_SCALE = 0.06f
private const val PULSE_SCALE = 0.06f
private const val PULSE_SLOW_WEIGHT = 0.5f
private const val PULSE_FAST_WEIGHT = 0.3f
private const val PULSE_SLOW_RADIANS_PER_SECOND = 4.3f
private const val PULSE_FAST_RADIANS_PER_SECOND = 10.3f
private const val GATHER_GROWTH = 0.09f
private const val LEVEL_FOLLOW = 0.15f
private const val LEVEL_MORPH_SHARE = 0.4f
private const val CENTRE_DEGREES_PER_SECOND = 14f
private const val ORBIT_DEGREES_PER_SECOND = 22f
private const val SPIN_DEGREES_PER_SECOND = 38f
private const val BREATH_RADIANS_PER_SECOND = 1.1f
private const val NANOS_PER_SECOND = 1_000_000_000f

private val CentreMorph: Morph by lazy {
    Morph(MaterialShapes.Cookie12Sided.fittedToCircle(), MaterialShapes.Cookie9Sided.fittedToCircle())
}

private val SatelliteMorphs: List<Morph> by lazy {
    val target = MaterialShapes.Cookie9Sided.fittedToCircle()
    listOf(
        MaterialShapes.Sunny,
        MaterialShapes.Clover4Leaf,
        MaterialShapes.Pentagon,
        MaterialShapes.Gem,
        MaterialShapes.Pill,
        MaterialShapes.SoftBurst,
    ).map { Morph(it.fittedToCircle(), target) }
}

/**
 * The listening mic: a cookie that pulses on its own and swells with the room's loudness while six
 * small shapes orbit it. Once the clip is sent they pull in and fade, and the centre settles on the artist cookie the
 * cover then lands in. The clock runs only while this is composed and the screen is resumed, and
 * not at all when the system's animations are off. [level] and every animated value are read in
 * the draw phase, so the tree never recomposes per frame.
 */
@Composable
internal fun RecognitionShapes(
    stage: RecognitionStage,
    level: () -> Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val animationsEnabled = rememberSystemAnimationsEnabled()
    var resumed by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        resumed = true
        onPauseOrDispose { resumed = false }
    }

    val seconds = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(animationsEnabled, resumed) {
        if (!animationsEnabled || !resumed) return@LaunchedEffect
        val resumedAt = seconds.floatValue
        val start = withFrameNanos { it }
        while (true) {
            withFrameNanos { seconds.floatValue = resumedAt + (it - start) / NANOS_PER_SECOND }
        }
    }

    val gatherTarget = if (stage == RecognitionStage.LISTENING) 0f else 1f
    val gather = remember { Animatable(gatherTarget) }
    val gatherSpec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(gatherTarget) { gather.animateTo(gatherTarget, gatherSpec) }

    val centreColor = MaterialTheme.colorScheme.primary
    val satelliteColor = MaterialTheme.colorScheme.primaryContainer

    Box(
        modifier =
            modifier
                .widthIn(max = ShapesMaxSize)
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(CircleShape)
                .clickable(onClick = onClick, role = Role.Button)
                .drawWithCache {
                    val path = Path()
                    var smoothedLevel = 0f
                    onDrawBehind {
                        val t = seconds.floatValue
                        val gathered = gather.value.coerceIn(0f, 1f)
                        val base = size.minDimension
                        smoothedLevel += ((if (animationsEnabled) level() else 0f) - smoothedLevel) * LEVEL_FOLLOW
                        val live = smoothedLevel * (1f - gathered)

                        SatelliteMorphs.forEachIndexed { index, morph ->
                            val outer = index % 2 == 0
                            val direction = if (outer) 1f else -1f
                            val angle =
                                Math.toRadians(
                                    (index * SATELLITE_STEP_DEGREES + t * ORBIT_DEGREES_PER_SECOND * direction).toDouble(),
                                )
                            val radius = base * (if (outer) OUTER_RING else INNER_RING) * (1f - gathered)
                            drawMorph(
                                morph = morph,
                                progress = gathered,
                                path = path,
                                center = Offset(center.x + radius * cos(angle).toFloat(), center.y + radius * sin(angle).toFloat()),
                                extent = base * SATELLITE_SHARE * (1f - gathered * SATELLITE_SHRINK),
                                degrees = t * SPIN_DEGREES_PER_SECOND + index * SATELLITE_TURN_STEP_DEGREES,
                                color = satelliteColor.copy(alpha = 1f - gathered),
                            )
                        }

                        val pulse =
                            (
                                sin(t * PULSE_SLOW_RADIANS_PER_SECOND) * PULSE_SLOW_WEIGHT +
                                    sin(t * PULSE_FAST_RADIANS_PER_SECOND) * PULSE_FAST_WEIGHT
                            ) * PULSE_SCALE * (1f - gathered)
                        val breath = (sin(t * BREATH_RADIANS_PER_SECOND) + 1f) / 2f
                        val listeningProgress = breath * (1f - LEVEL_MORPH_SHARE) + live * LEVEL_MORPH_SHARE
                        drawMorph(
                            morph = CentreMorph,
                            progress = (listeningProgress * (1f - gathered) + gathered).coerceIn(0f, 1f),
                            path = path,
                            center = center,
                            extent = base * CENTRE_SHARE * (1f + pulse + LEVEL_SCALE * live + GATHER_GROWTH * gathered),
                            degrees = t * CENTRE_DEGREES_PER_SECOND,
                            color = centreColor,
                        )
                    }
                },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Mic,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(MicIconSize),
        )
    }
}
