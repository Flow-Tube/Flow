package io.github.aedev.flow.ui.components.shared

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle

private const val PLACEHOLDER_WIDTH_FRACTION = 0.6f
private const val PLACEHOLDER_INSET_FRACTION = 0.2f

/**
 * Stands in for a title the app has not looked up yet: one still line as tall as a line of [style].
 * Still rather than shimmering, because a title that never arrives would keep it moving.
 */
@Composable
fun MediaTitlePlaceholder(
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    val lineHeight = with(LocalDensity.current) { (if (style.lineHeight.isSp) style.lineHeight else style.fontSize).toDp() }
    Box(
        modifier =
            modifier
                .fillMaxWidth(PLACEHOLDER_WIDTH_FRACTION)
                .height(lineHeight)
                .padding(vertical = lineHeight * PLACEHOLDER_INSET_FRACTION)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.shapes.extraSmall),
    )
}
