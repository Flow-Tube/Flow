package io.github.aedev.flow.ui.screens.player.stage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R

private val LabelPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
private val LabelIconSize = 18.dp
private val LabelSpacing = 6.dp

/** Says why the thumbnail stands in for the video while the player plays sound only (#2289). */
@Composable
internal fun SoundOnlyLabel(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier.padding(LabelPadding),
            horizontalArrangement = Arrangement.spacedBy(LabelSpacing),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Headphones, contentDescription = null, modifier = Modifier.size(LabelIconSize))
            Text(stringResource(R.string.player_sound_only), style = MaterialTheme.typography.labelLarge)
        }
    }
}
