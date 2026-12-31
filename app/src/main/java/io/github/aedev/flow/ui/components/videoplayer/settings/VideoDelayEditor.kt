package io.github.aedev.flow.ui.components.videoplayer.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.MAX_VIDEO_DELAY_MS
import io.github.aedev.flow.ui.components.shared.FlowAlertDialog
import io.github.aedev.flow.ui.components.shared.dpadVerticalFocusExit
import kotlin.math.roundToInt

private const val STEP_MS = 25
private const val STEPS = 2 * MAX_VIDEO_DELAY_MS / STEP_MS - 1
private val DelayRange = -MAX_VIDEO_DELAY_MS..MAX_VIDEO_DELAY_MS

private val TextFieldState.delayMs: Int? get() = text.toString().toIntOrNull()

private val SignedDelayInput =
    InputTransformation {
        val text = asCharSequence().toString()
        if (text.isEmpty() || text == "-" || text == "+") return@InputTransformation
        val number = text.toLongOrNull()
        when {
            number == null -> revertAllChanges()
            number !in DelayRange -> replace(0, length, number.coerceIn(DelayRange.first.toLong(), DelayRange.last.toLong()).toString())
        }
    }

@Composable
internal fun VideoDelayDialog(
    delayMs: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val input = rememberTextFieldState(delayMs.toString())
    val value = input.delayMs
    FlowAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.video_delay)) },
        text = { VideoDelayEditor(input, modifier = Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = {
            TextButton(
                enabled = value != null,
                onClick = {
                    value?.let(onConfirm)
                    onDismiss()
                },
            ) { Text(stringResource(R.string.btn_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
internal fun VideoDelayEditor(
    input: TextFieldState,
    modifier: Modifier = Modifier,
    onPreview: ((Int) -> Unit)? = null,
    onCommit: ((Int) -> Unit)? = null,
) {
    val focus = LocalFocusManager.current
    val value = input.delayMs
    val slider =
        remember {
            SliderState(steps = STEPS, trackRange = DelayRange.first.toFloat()..DelayRange.last.toFloat()).apply {
                // The keyboard accepts exact values between the slider's 25 ms ticks.
                shouldAutoSnap = false
            }
        }
    slider.value = (value ?: 0).toFloat()

    fun commit(amount: Int) {
        val ms = amount.coerceIn(DelayRange)
        input.setTextAndPlaceCursorAtEnd(ms.toString())
        onCommit?.invoke(ms)
        focus.clearFocus()
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            state = input,
            label = { Text(stringResource(R.string.video_delay_input)) },
            supportingText = { Text(stringResource(R.string.video_delay_range, MAX_VIDEO_DELAY_MS)) },
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberSigned, imeAction = ImeAction.Done),
            inputTransformation = SignedDelayInput,
            onKeyboardAction = { value?.let(::commit) },
            trailingIcon =
                if (onCommit != null) {
                    {
                        IconButton(onClick = { value?.let(::commit) }, enabled = value != null) {
                            Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.done))
                        }
                    }
                } else {
                    null
                },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { value?.let { commit(it - STEP_MS) } }, enabled = value != null && value > DelayRange.first) {
                Icon(Icons.Filled.Remove, contentDescription = stringResource(R.string.video_delay_decrease, STEP_MS))
            }
            val label = stringResource(R.string.video_delay)
            val description = stringResource(R.string.settings_milliseconds_value, (value ?: 0).toString())
            Slider(
                state = slider,
                onValueChange = {
                    val ms = (it / STEP_MS).roundToInt() * STEP_MS
                    input.setTextAndPlaceCursorAtEnd(ms.toString())
                    onPreview?.invoke(ms)
                },
                onValueChangeFinished = { input.delayMs?.let(::commit) },
                track = { SliderDefaults.CenteredTrack(it, drawTick = { _, _ -> }) },
                modifier =
                    Modifier
                        .weight(1f)
                        .dpadVerticalFocusExit()
                        .semantics {
                            contentDescription = label
                            stateDescription = description
                        },
            )
            IconButton(onClick = { value?.let { commit(it + STEP_MS) } }, enabled = value != null && value < DelayRange.last) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.video_delay_increase, STEP_MS))
            }
        }
        Text(
            text = stringResource(R.string.video_delay_help),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = { commit(0) }) { Text(stringResource(R.string.reset)) }
    }
}
