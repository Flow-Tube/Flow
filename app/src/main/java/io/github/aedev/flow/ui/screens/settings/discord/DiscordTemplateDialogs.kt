package io.github.aedev.flow.ui.screens.settings.discord

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.discord.DiscordButtonSetting
import io.github.aedev.flow.discord.DiscordCustomization
import io.github.aedev.flow.ui.components.shared.FlowAlertDialog

private const val TEMPLATE_MAX = 128
private val FieldSpacing = 8.dp
private val DialogSpacing = 16.dp

/** A link a button may be saved with: empty, an https address, or one that starts with the playing item's own link. */
internal fun isValidButtonLink(link: String): Boolean {
    val trimmed = link.trim()
    return trimmed.isEmpty() || trimmed.startsWith("https://") || trimmed.startsWith("{url}")
}

@Composable
internal fun DiscordTemplateDialog(
    title: String,
    initial: String,
    placeholder: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(initial, TextRange(initial.length))) }
    FlowAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            TemplateField(value = value, onValueChange = { value = it }, maxLength = TEMPLATE_MAX, placeholder = placeholder)
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(value.text.trim())
                onDismiss()
            }) { Text(stringResource(R.string.btn_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_cancel)) } },
    )
}

@Composable
internal fun DiscordButtonDialog(
    title: String,
    initial: DiscordButtonSetting,
    onSave: (label: String, url: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var label by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initial.label, TextRange(initial.label.length)))
    }
    var link by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initial.url, TextRange(initial.url.length)))
    }
    val linkValid = isValidButtonLink(link.text)
    FlowAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(DialogSpacing)) {
                TemplateField(
                    value = label,
                    onValueChange = { label = it },
                    maxLength = DiscordCustomization.BUTTON_LABEL_MAX,
                    label = stringResource(R.string.discord_button_label),
                )
                TemplateField(
                    value = link,
                    onValueChange = { link = it },
                    maxLength = DiscordCustomization.BUTTON_URL_MAX,
                    label = stringResource(R.string.discord_button_link),
                    error = if (linkValid) null else stringResource(R.string.discord_button_link_invalid),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = linkValid, onClick = {
                onSave(label.text.trim(), link.text.trim())
                onDismiss()
            }) { Text(stringResource(R.string.btn_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_cancel)) } },
    )
}

/** A text field with a chip per placeholder that inserts it at the cursor. */
@Composable
private fun TemplateField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    maxLength: Int,
    label: String? = null,
    placeholder: String? = null,
    error: String? = null,
) {
    val accept = { next: TextFieldValue -> if (next.text.length <= maxLength) onValueChange(next) }
    Column(verticalArrangement = Arrangement.spacedBy(FieldSpacing)) {
        OutlinedTextField(
            value = value,
            onValueChange = accept,
            label = label?.let { { Text(it) } },
            placeholder = placeholder?.let { { Text(it) } },
            isError = error != null,
            supportingText = error?.let { { Text(it) } },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(FieldSpacing)) {
            DiscordCustomization.PLACEHOLDERS.forEach { token ->
                SuggestionChip(onClick = { accept(value.inserting(token)) }, label = { Text(token) })
            }
        }
    }
}

private fun TextFieldValue.inserting(token: String): TextFieldValue =
    TextFieldValue(text.replaceRange(selection.min, selection.max, token), TextRange(selection.min + token.length))
