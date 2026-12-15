package io.github.aedev.flow.ui.components.shared

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.ui.theme.PlayerScrimAffordance
import io.github.aedev.flow.ui.theme.PlayerScrimContent
import io.github.aedev.flow.ui.theme.PlayerScrimGestureHud

private val VerticalTrackLength = 168.dp
private val VerticalHudWidth = 56.dp
private val HorizontalTrackLength = 132.dp
private val HudIconSize = 22.dp
private val SlimTrackLength = 96.dp
private val SlimIconSize = 18.dp

/**
 * The ring stays a [CircularProgressIndicator]: it reports a level, not a wait, and the M3
 * Expressive `LoadingIndicator` has no determinate ring shape to put in its place.
 */
@Composable
internal fun CircularLevelHud(
    icon: ImageVector,
    valueLabel: String,
    progress: () -> Float,
    indicatorColor: Color,
) {
    Column(
        modifier =
            Modifier
                .width(148.dp)
                .padding(horizontal = 18.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier.size(104.dp),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(
                progress = progress,
                modifier = Modifier.fillMaxSize(),
                color = indicatorColor,
                strokeWidth = 8.dp,
                trackColor = PlayerScrimAffordance,
                strokeCap = StrokeCap.Round,
            )
            Box(
                modifier =
                    Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(PlayerScrimGestureHud),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = PlayerScrimContent,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        LevelValue(valueLabel)
    }
}

/**
 * A standing column: value, track, icon.
 *
 * The Expressive wavy indicator has no vertical form, so the horizontal one is laid out at its own
 * length and turned a quarter turn in the draw layer — the component still owns the wave, the
 * stroke and the stop indicator. It is placed against the edge opposite the swiping thumb, so the
 * hand adjusting the level is never on top of the read-out.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun VerticalLevelHud(
    icon: ImageVector,
    valueLabel: String,
    progress: () -> Float,
    indicatorColor: Color,
) {
    HudSurface(
        modifier = Modifier.width(VerticalHudWidth),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 14.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            LevelValue(valueLabel)
            Box(
                modifier = Modifier.size(width = VerticalHudWidth / 2, height = VerticalTrackLength),
                contentAlignment = Alignment.Center,
            ) {
                LinearWavyProgressIndicator(
                    progress = progress,
                    color = indicatorColor,
                    trackColor = PlayerScrimAffordance,
                    modifier =
                        Modifier
                            .requiredWidth(VerticalTrackLength)
                            .graphicsLayer { rotationZ = -90f },
                )
            }
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = PlayerScrimContent,
                modifier = Modifier.size(HudIconSize),
            )
        }
    }
}

/** Icon, track and value in a row, sitting under the top bar like the speed badge. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HorizontalLevelHud(
    icon: ImageVector,
    valueLabel: String,
    progress: () -> Float,
    indicatorColor: Color,
) {
    HudSurface(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = PlayerScrimContent,
                modifier = Modifier.size(HudIconSize),
            )
            LinearWavyProgressIndicator(
                progress = progress,
                color = indicatorColor,
                trackColor = PlayerScrimAffordance,
                modifier = Modifier.width(HorizontalTrackLength),
            )
            LevelValue(valueLabel)
        }
    }
}

/** Icon and number only — the smallest thing that still answers "what am I changing, and to what". */
@Composable
internal fun MinimalLevelHud(
    icon: ImageVector,
    valueLabel: String,
) {
    HudSurface(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = PlayerScrimContent,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = valueLabel,
                color = PlayerScrimContent,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

/**
 * Icon, a thin flat track and the value in a pill: the Bar's read-out at about half its size, for a
 * swipe that should cover as little of the picture as it can (#2254).
 */
@Composable
internal fun SlimLevelHud(
    icon: ImageVector,
    valueLabel: String,
    progress: () -> Float,
    indicatorColor: Color,
) {
    HudSurface(
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        shape = CircleShape,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = PlayerScrimContent,
                modifier = Modifier.size(SlimIconSize),
            )
            LinearProgressIndicator(
                progress = progress,
                color = indicatorColor,
                trackColor = PlayerScrimAffordance,
                modifier = Modifier.width(SlimTrackLength),
            )
            LevelValue(valueLabel)
        }
    }
}

@Composable
internal fun HudSurface(
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.largeIncreased,
    content: @Composable () -> Unit,
) {
    Surface(
        color = PlayerScrimGestureHud,
        shape = shape,
        modifier = modifier,
    ) {
        Box(modifier = Modifier.padding(contentPadding)) {
            content()
        }
    }
}

@Composable
internal fun LevelValue(valueLabel: String) {
    Text(
        text = valueLabel,
        color = PlayerScrimContent,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
    )
}
