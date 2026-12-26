package io.github.aedev.flow.ui.screens.settings.appearance.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import io.github.aedev.flow.data.local.MAX_MINI_BAR_BUTTONS
import io.github.aedev.flow.data.local.MiniBarButton
import io.github.aedev.flow.ui.components.musicplayer.mini.icon
import io.github.aedev.flow.ui.components.musicplayer.mini.labelRes
import io.github.aedev.flow.ui.components.shared.MediaMiniBarDefaults

private val CoverSize = 44.dp
private val PreviewIconSize = 24.dp

/** The mini player's buttons, up to [MAX_MINI_BAR_BUTTONS], under a bar that shows them as they will look. */
@Composable
internal fun MiniButtonsSheet(
    chosen: List<MiniBarButton>,
    onChange: (List<MiniBarButton>) -> Unit,
    onDismiss: () -> Unit,
) {
    PlayerButtonsSheet(
        title = stringResource(R.string.player_appearance_mini_buttons_title),
        subtitle = stringResource(R.string.player_appearance_mini_buttons_subtitle),
        all = MiniBarButton.entries,
        chosen = chosen,
        max = MAX_MINI_BAR_BUTTONS,
        icon = { it.icon() },
        label = { it.labelRes() },
        onChange = onChange,
        onDismiss = onDismiss,
        preview = { ButtonsPreview(it, Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) },
    )
}

/** The bar as it will look: a cover, then the buttons in their order, or a note when there are none. */
@Composable
private fun ButtonsPreview(
    buttons: List<MiniBarButton>,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .height(MediaMiniBarDefaults.Height)
                .clip(RoundedCornerShape(MediaMiniBarDefaults.CornerRadius))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(CoverSize).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer))
        Box(Modifier.weight(1f)) {
            if (buttons.isEmpty()) {
                Text(
                    text = stringResource(R.string.player_appearance_mini_buttons_none),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        buttons.forEach { button ->
            val filled = button == MiniBarButton.PLAY_PAUSE
            Box(
                modifier =
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = button.icon(),
                    contentDescription = stringResource(button.labelRes()),
                    tint = if (filled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(PreviewIconSize),
                )
            }
        }
    }
}
