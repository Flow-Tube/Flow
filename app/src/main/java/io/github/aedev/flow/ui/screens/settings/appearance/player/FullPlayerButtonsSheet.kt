package io.github.aedev.flow.ui.screens.settings.appearance.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.MAX_PLAYER_ROW_BUTTONS
import io.github.aedev.flow.data.local.PlayerRowButton
import io.github.aedev.flow.ui.components.musicplayer.controls.icon
import io.github.aedev.flow.ui.components.musicplayer.controls.labelRes
import io.github.aedev.flow.ui.components.musicplayer.controls.segmentPosition
import io.github.aedev.flow.ui.components.musicplayer.controls.shape

private val RowHeight = 42.dp
private val PreviewIconSize = 20.dp

/** The full music player's action row, up to [MAX_PLAYER_ROW_BUTTONS] beside More, under a row that shows them as they will look. */
@Composable
internal fun FullPlayerButtonsSheet(
    chosen: List<PlayerRowButton>,
    onChange: (List<PlayerRowButton>) -> Unit,
    onDismiss: () -> Unit,
) {
    PlayerButtonsSheet(
        title = stringResource(R.string.player_appearance_player_buttons_title),
        subtitle = stringResource(R.string.player_appearance_player_buttons_subtitle),
        all = PlayerRowButton.entries,
        chosen = chosen,
        max = MAX_PLAYER_ROW_BUTTONS,
        icon = { it.icon() },
        label = { it.labelRes() },
        onChange = onChange,
        onDismiss = onDismiss,
        preview = { RowPreview(it, Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) },
    )
}

/** The row as it will look: the buttons as one connected group in their order, then More, which always stays. */
@Composable
private fun RowPreview(
    buttons: List<PlayerRowButton>,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(10.dp)
                .height(RowHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (buttons.isEmpty()) {
            Text(
                text = stringResource(R.string.player_appearance_mini_buttons_none),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
            )
        }
        buttons.forEachIndexed { index, button ->
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(segmentPosition(index, buttons.size).shape())
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = button.icon(),
                    contentDescription = stringResource(button.labelRes()),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(PreviewIconSize),
                )
            }
        }
        Box(
            modifier =
                Modifier
                    .size(RowHeight)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.MoreVert,
                contentDescription = stringResource(R.string.more_options),
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(PreviewIconSize),
            )
        }
    }
}
