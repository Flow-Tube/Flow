package io.github.aedev.flow.ui.components.videoplayer.subtitle

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.ui.components.shared.FlowFilterChip

/**
 * The caption font: the app font, the system font, or the font imported in Appearance › Font,
 * offered only while one is imported. A saved imported choice with no font left shows as the app
 * font, which is what the captions then draw with.
 */
@Composable
internal fun SubtitleFontRow(
    selected: SubtitleFont,
    onSelect: (SubtitleFont) -> Unit,
) {
    val importedName = rememberImportedFont()?.name
    val shown = if (selected == SubtitleFont.IMPORTED && importedName == null) SubtitleFont.APP else selected
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.subtitle_font), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowFilterChip(
                label = stringResource(R.string.subtitle_font_app),
                selected = shown == SubtitleFont.APP,
                onClick = { onSelect(SubtitleFont.APP) },
            )
            FlowFilterChip(
                label = stringResource(R.string.subtitle_font_system),
                selected = shown == SubtitleFont.SYSTEM,
                onClick = { onSelect(SubtitleFont.SYSTEM) },
            )
            if (importedName != null) {
                FlowFilterChip(
                    label = importedName,
                    selected = shown == SubtitleFont.IMPORTED,
                    onClick = { onSelect(SubtitleFont.IMPORTED) },
                )
            }
        }
    }
}
