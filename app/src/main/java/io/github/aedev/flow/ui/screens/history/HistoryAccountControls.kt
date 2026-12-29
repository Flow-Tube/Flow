package io.github.aedev.flow.ui.screens.history

import androidx.annotation.StringRes
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.aedev.flow.R
import io.github.aedev.flow.ui.components.layout.topbar.FlowTopBarMenuItem
import io.github.aedev.flow.ui.components.shared.FlowAlertDialog

/** What the History screen can do to the signed-in account's own YouTube history. */
enum class AccountHistoryAction(
    @param:StringRes val label: Int,
    @param:StringRes val done: Int,
) {
    PAUSE(R.string.auth_history_pause, R.string.auth_history_now_paused),
    RESUME(R.string.auth_history_resume, R.string.auth_history_now_resumed),
    CLEAR(R.string.auth_history_clear, R.string.auth_history_now_cleared),
}

/** The menu entries for the account's history; none while [paused] is unknown, as it is without an account. */
@Composable
internal fun accountHistoryMenuItems(
    paused: Boolean?,
    onPick: (AccountHistoryAction) -> Unit,
): List<FlowTopBarMenuItem> {
    paused ?: return emptyList()
    return listOf(if (paused) AccountHistoryAction.RESUME else AccountHistoryAction.PAUSE, AccountHistoryAction.CLEAR)
        .map { action -> FlowTopBarMenuItem(label = stringResource(action.label), onClick = { onPick(action) }) }
}

/** Asks before pausing or clearing the account's history. */
@Composable
internal fun AccountHistoryDialog(
    action: AccountHistoryAction,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val clear = action == AccountHistoryAction.CLEAR
    FlowAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (clear) R.string.auth_history_clear_title else R.string.auth_history_pause_title)) },
        text = { Text(stringResource(if (clear) R.string.auth_history_clear_body else R.string.auth_history_pause_body)) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(if (clear) R.string.clear else R.string.pause)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
