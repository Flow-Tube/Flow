package io.github.aedev.flow.auth.livechat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.auth.ui.MessagePill
import io.github.aedev.flow.auth.ui.SendButton

/** One slim pill under the live chat. It appears once YouTube says the account may write, or says why it may not. */
@Composable
internal fun LiveChatInput(
    videoId: String,
    modifier: Modifier = Modifier,
    viewModel: LiveChatInputViewModel = hiltViewModel(),
) {
    LaunchedEffect(videoId) { viewModel.open(videoId) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val access = state.access ?: return
    var text by rememberSaveable(videoId, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    Column(modifier = modifier.imePadding()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        when (access) {
            is ChatAccess.Closed -> {
                Text(
                    text = access.reason,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }

            is ChatAccess.Open -> {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MessagePill(
                        text = text,
                        onTextChange = { if (it.text.length <= access.maxLength) text = it },
                        hint = stringResource(R.string.auth_chat_hint),
                        enabled = !state.sending,
                        modifier = Modifier.weight(1f),
                    )
                    SendButton(
                        onClick = { viewModel.send(text.text) { text = TextFieldValue() } },
                        enabled = text.text.isNotBlank() && !state.sending,
                    )
                }
                if (state.refused) {
                    Text(
                        text = state.refusal ?: stringResource(R.string.auth_chat_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                    )
                }
            }
        }
    }
}
