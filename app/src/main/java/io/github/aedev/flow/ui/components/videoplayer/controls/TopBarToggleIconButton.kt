package io.github.aedev.flow.ui.components.videoplayer.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import io.github.aedev.flow.ui.theme.PlayerScrimAffordance
import io.github.aedev.flow.ui.theme.PlayerScrimContent
import io.github.aedev.flow.ui.theme.PlayerScrimContentDisabled

/**
 * A top-bar action that is on or off.
 *
 * Over arbitrary video a tint shift is close to invisible against a bright frame, so checked state
 * takes a container and the Expressive checked shape instead of a colour alone. A toggle whose glyph
 * itself changes with its state can pass [showCheckedContainer] false to drop both.
 */
@Composable
internal fun TopBarToggleIconButton(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    buttonSize: Dp,
    iconSize: Dp,
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    showCheckedContainer: Boolean = true,
) {
    val haptics = LocalHapticFeedback.current
    val toggle: (Boolean) -> Unit = { next ->
        haptics.performHapticFeedback(
            if (next) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff,
        )
        onCheckedChange(next)
    }
    val checkedContainerColor = if (showCheckedContainer) PlayerScrimAffordance else Color.Transparent

    if (onLongClick != null) {
        Box(
            modifier =
                Modifier
                    .size(buttonSize)
                    .clip(CircleShape)
                    .background(
                        color = if (checked) checkedContainerColor else Color.Transparent,
                        shape = CircleShape,
                    ).combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(bounded = false, radius = buttonSize / 2),
                        onClick = { toggle(!checked) },
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onLongClick()
                        },
                        onClickLabel = contentDescription,
                    ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (checked) MaterialTheme.colorScheme.primary else PlayerScrimContent,
                modifier = Modifier.size(iconSize),
            )
        }
        return
    }

    val toggleShapes = IconButtonDefaults.toggleableShapes()
    IconToggleButton(
        checked = checked,
        onCheckedChange = toggle,
        enabled = enabled,
        shapes = if (showCheckedContainer) toggleShapes else toggleShapes.copy(checkedShape = toggleShapes.shape),
        colors =
            IconButtonDefaults.iconToggleButtonColors(
                contentColor = PlayerScrimContent,
                disabledContentColor = PlayerScrimContentDisabled,
                checkedContainerColor = checkedContainerColor,
                checkedContentColor = MaterialTheme.colorScheme.primary,
            ),
        modifier = Modifier.size(buttonSize),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(iconSize),
        )
    }
}
