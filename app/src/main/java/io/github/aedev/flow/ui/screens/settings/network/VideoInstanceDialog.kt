package io.github.aedev.flow.ui.screens.settings.network

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.VideoInstance
import io.github.aedev.flow.data.local.VideoInstanceKind
import io.github.aedev.flow.data.local.VideoInstanceUse
import io.github.aedev.flow.ui.components.shared.FlowAlertDialog
import io.github.aedev.flow.ui.components.shared.FlowConnectedToggleGroup
import io.github.aedev.flow.ui.components.shared.FlowToggleOption

private val FieldSpacing = 16.dp

/** Where saving an instance has got to. A problem never stops the user saving: the server may only be down today. */
internal sealed interface InstanceCheck {
    data object Idle : InstanceCheck

    data object Running : InstanceCheck

    data class Problem(
        val instance: VideoInstance,
        val problem: InstanceProblem,
    ) : InstanceCheck
}

internal enum class InstanceProblem(
    @param:StringRes val message: Int,
) {
    UNREACHABLE(R.string.video_instance_problem_unreachable),
    NOT_AN_INSTANCE(R.string.video_instance_problem_not_instance),
    REFUSED(R.string.video_instance_problem_refused),
    NO_STREAMS(R.string.video_instance_problem_no_streams),
    NOT_RELAYING(R.string.video_instance_problem_not_relaying),
}

/** Asks for the user's own Invidious or Piped server, and tries it with a video before saving it (#2739). */
@Composable
internal fun VideoInstanceDialog(
    current: VideoInstance?,
    check: InstanceCheck,
    onCheck: (VideoInstance) -> Unit,
    onSave: (VideoInstance?) -> Unit,
    onEdit: () -> Unit,
    onDismiss: () -> Unit,
) {
    var address by rememberSaveable { mutableStateOf(current?.url.orEmpty()) }
    var kind by rememberSaveable { mutableStateOf(current?.kind ?: VideoInstanceKind.INVIDIOUS) }
    val url = VideoInstance.normalizeUrl(address)
    val entered = url?.let { VideoInstance(it, kind, current?.use ?: VideoInstanceUse.WHEN_YOUTUBE_FAILS) }
    val problem = (check as? InstanceCheck.Problem)?.takeIf { it.instance == entered }
    val running = check == InstanceCheck.Running
    val invalid = address.isNotBlank() && url == null

    FlowAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.video_instance_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(FieldSpacing),
            ) {
                Text(stringResource(R.string.video_instance_dialog_body))
                FlowConnectedToggleGroup(
                    options =
                        listOf(
                            FlowToggleOption(VideoInstanceKind.INVIDIOUS, stringResource(R.string.video_instance_invidious)),
                            FlowToggleOption(VideoInstanceKind.PIPED, stringResource(R.string.video_instance_piped)),
                        ),
                    selected = kind,
                    onSelected = {
                        kind = it
                        onEdit()
                    },
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = {
                        address = it
                        onEdit()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !running,
                    label = { Text(stringResource(addressLabel(kind))) },
                    isError = invalid || problem != null,
                    supportingText = {
                        val message =
                            when {
                                invalid -> R.string.video_instance_invalid
                                running -> R.string.video_instance_checking
                                else -> problem?.problem?.message
                            }
                        if (message != null) Text(stringResource(message))
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    textStyle = MaterialTheme.typography.bodyLarge,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = entered != null && !running,
                onClick = { entered?.let { if (problem == null) onCheck(it) else onSave(it) } },
            ) {
                Text(stringResource(if (problem == null) R.string.video_instance_check_save else R.string.video_instance_save_anyway))
            }
        },
        dismissButton = {
            if (current != null) {
                TextButton(onClick = { onSave(null) }) { Text(stringResource(R.string.video_instance_remove)) }
            }
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@StringRes
private fun addressLabel(kind: VideoInstanceKind): Int =
    when (kind) {
        VideoInstanceKind.INVIDIOUS -> R.string.video_instance_address
        VideoInstanceKind.PIPED -> R.string.video_instance_address_piped
    }
