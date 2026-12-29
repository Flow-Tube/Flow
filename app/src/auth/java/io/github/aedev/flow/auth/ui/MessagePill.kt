package io.github.aedev.flow.auth.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R

/** Material's text fields are at least 56 dp tall, so the pill is a plain field on a themed surface, as in FlowSearchField. */
@Composable
internal fun MessagePill(
    text: TextFieldValue,
    onTextChange: (TextFieldValue) -> Unit,
    hint: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onFocusChange: (Boolean) -> Unit = {},
    focusRequester: FocusRequester = remember { FocusRequester() },
    trailing: (@Composable () -> Unit)? = null,
) {
    val style = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface)
    Surface(
        modifier = modifier.heightIn(min = PillHeight),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        BasicTextField(
            value = text,
            onValueChange = onTextChange,
            enabled = enabled,
            textStyle = style,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            maxLines = MAX_LINES,
            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester).onFocusChanged { onFocusChange(it.isFocused) },
            decorationBox = { field ->
                Row(
                    modifier = Modifier.heightIn(min = PillHeight).padding(start = 16.dp, end = if (trailing == null) 16.dp else 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.weight(1f).padding(vertical = 8.dp), contentAlignment = Alignment.CenterStart) {
                        if (text.text.isEmpty()) {
                            Text(
                                text = hint,
                                style = style,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        field()
                    }
                    trailing?.invoke()
                }
            },
        )
    }
}

@Composable
internal fun SendButton(
    onClick: () -> Unit,
    enabled: Boolean,
) {
    FilledIconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(PillHeight)) {
        Icon(
            Icons.AutoMirrored.Rounded.Send,
            contentDescription = stringResource(R.string.auth_comment_send),
            modifier = Modifier.size(SendIconSize),
        )
    }
}

internal val PillHeight = 40.dp
private val SendIconSize = 20.dp
private const val MAX_LINES = 4
