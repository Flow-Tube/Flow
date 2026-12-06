package io.github.aedev.flow.ui.components.musicplayer.controls

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.PlayerRowButton

/** The Classic button style's row: the user's [buttons] as plain icons spread across the width, then More. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PlayerPlainActions(
    buttons: List<PlayerRowButton>,
    state: PlayerRowState,
    onClick: (PlayerRowButton) -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        buttons.forEach { button ->
            val checked = state.isChecked(button)
            IconButton(
                onClick = { onClick(button) },
                shapes = IconButtonDefaults.shapes(),
                colors = IconButtonDefaults.iconButtonColors(contentColor = if (checked) scheme.primary else scheme.onSurface),
                modifier = Modifier.semantics { selected = checked },
            ) {
                Icon(button.icon(state.repeatMode, state.sleepTimerActive), contentDescription = stringResource(button.labelRes()))
            }
        }
        IconButton(
            onClick = onMoreClick,
            shapes = IconButtonDefaults.shapes(),
            colors = IconButtonDefaults.iconButtonColors(contentColor = scheme.onSurface),
        ) {
            Icon(Icons.Outlined.MoreVert, contentDescription = stringResource(R.string.more_options))
        }
    }
}
