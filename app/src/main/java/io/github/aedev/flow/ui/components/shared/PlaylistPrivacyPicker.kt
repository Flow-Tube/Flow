package io.github.aedev.flow.ui.components.shared

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.account.PlaylistPrivacy

/** Who can see a playlist on YouTube, for a dialog that makes or edits one of the account's. */
@Composable
internal fun PlaylistPrivacyPicker(
    selected: PlaylistPrivacy,
    onSelect: (PlaylistPrivacy) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.auth_playlist_visibility),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowConnectedToggleGroup(
            options = PlaylistPrivacy.entries.map { FlowToggleOption(it, stringResource(it.label())) },
            selected = selected,
            onSelected = onSelect,
        )
    }
}

private fun PlaylistPrivacy.label(): Int =
    when (this) {
        PlaylistPrivacy.PUBLIC -> R.string.auth_playlist_public
        PlaylistPrivacy.UNLISTED -> R.string.auth_playlist_unlisted
        PlaylistPrivacy.PRIVATE -> R.string.auth_playlist_private
    }
