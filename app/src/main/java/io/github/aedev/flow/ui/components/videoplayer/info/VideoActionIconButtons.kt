package io.github.aedev.flow.ui.components.videoplayer.info

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

/**
 * The icon-only form of a toggle in the action row: the label moves into a tooltip and the
 * accessibility name, and the button keeps the colours and press morph of the labelled one.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ActionIconToggle(
    icon: ImageVector,
    label: String,
    checked: Boolean,
    onCheckedChange: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    LabelTooltip(label) {
        FilledTonalIconToggleButton(
            checked = checked,
            onCheckedChange = {
                haptics.performHapticFeedback(if (checked) HapticFeedbackType.ToggleOff else HapticFeedbackType.Confirm)
                onCheckedChange()
            },
            shapes =
                IconButtonDefaults.toggleableShapes(
                    shape = CircleShape,
                    pressedShape = MaterialTheme.shapes.medium,
                    checkedShape = CircleShape,
                ),
            colors =
                IconButtonDefaults.filledTonalIconToggleButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
            modifier = Modifier.size(IconButtonDefaults.smallContainerSize()),
        ) {
            Icon(imageVector = icon, contentDescription = label, modifier = Modifier.size(IconButtonDefaults.smallIconSize))
        }
    }
}

/** The icon-only form of a one-tap action in the row. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ActionIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    haptic: HapticFeedbackType,
) {
    val haptics = LocalHapticFeedback.current
    LabelTooltip(label) {
        FilledTonalIconButton(
            onClick = {
                haptics.performHapticFeedback(haptic)
                onClick()
            },
            shapes = IconButtonDefaults.shapes(),
            colors =
                IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
            modifier = Modifier.size(IconButtonDefaults.smallContainerSize()),
        ) {
            Icon(imageVector = icon, contentDescription = label, modifier = Modifier.size(IconButtonDefaults.smallIconSize))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LabelTooltip(
    label: String,
    content: @Composable () -> Unit,
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(text = label) } },
        state = rememberTooltipState(),
        content = content,
    )
}
