package io.github.aedev.flow.auth.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.outlined.SwitchAccount
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.auth.session.AccountSession
import io.github.aedev.flow.auth.session.SessionState
import io.github.aedev.flow.auth.sync.ImportResult
import io.github.aedev.flow.ui.components.settings.SettingsPage
import io.github.aedev.flow.ui.components.shared.FlowChoice
import io.github.aedev.flow.ui.components.shared.FlowChoiceDialog
import io.github.aedev.flow.ui.components.shared.FlowNavRow
import io.github.aedev.flow.ui.components.shared.FlowSwitchRow

@Composable
internal fun YouTubeAccountScreen(
    viewModel: YouTubeAccountViewModel,
    state: SessionState,
    onBack: () -> Unit,
    onSignInAgain: () -> Unit,
) {
    val session =
        when (state) {
            is SessionState.Active -> state.session
            is SessionState.Expired -> state.session
            SessionState.SignedOut -> return
        }
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(viewModel) {
        viewModel.importFinished.collect { result ->
            val message =
                when (result) {
                    is ImportResult.Added -> resources.getQuantityString(R.plurals.auth_import_added, result.count, result.count)
                    ImportResult.SignedOut -> resources.getString(R.string.auth_account_signed_out_by_youtube)
                    ImportResult.Failed -> resources.getString(R.string.auth_import_failed)
                }
            snackbarHostState.showSnackbar(message)
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.channelMessages.collect { snackbarHostState.showSnackbar(resources.getString(it)) }
    }
    val channels by viewModel.channels.collectAsStateWithLifecycle()
    channels?.let { list ->
        FlowChoiceDialog(
            title = stringResource(R.string.auth_channel_title),
            options = list.map { FlowChoice(it.identity.dataSyncId, it.name, it.handle) },
            selected = list.firstOrNull { it.isSelected }?.identity?.dataSyncId,
            onSelect = viewModel::switchChannel,
            onDismiss = viewModel::dismissChannels,
        )
    }
    val active = state is SessionState.Active
    SettingsPage(title = stringResource(R.string.auth_account_title), onBack = onBack, snackbarHostState = snackbarHostState) {
        item("auth.account.card") { AccountCard(session, expired = !active) }
        group(key = "auth.account.channel") {
            row("auth.account.channel") { shape ->
                val loading by viewModel.loadingChannels.collectAsStateWithLifecycle()
                FlowNavRow(
                    title = stringResource(R.string.auth_channel_title),
                    supportingText = stringResource(R.string.auth_channel_summary),
                    leadingIcon = Icons.Outlined.SwitchAccount,
                    showChevron = false,
                    enabled = active && !loading,
                    trailingContent = if (loading) ({ CircularProgressIndicator(modifier = Modifier.size(ProgressSize)) }) else null,
                    shape = shape,
                    onClick = viewModel::loadChannels,
                )
            }
        }
        group(key = "auth.account.sync", header = R.string.auth_sync_header) {
            row("auth.account.mirror") { shape ->
                val mirror by viewModel.mirrorActions.collectAsStateWithLifecycle()
                FlowSwitchRow(
                    title = stringResource(R.string.auth_mirror_title),
                    supportingText = stringResource(R.string.auth_mirror_summary),
                    checked = mirror,
                    onCheckedChange = viewModel::setMirrorActions,
                    leadingIcon = Icons.Outlined.Sync,
                    shape = shape,
                )
            }
            row("auth.account.history") { shape ->
                val report by viewModel.reportHistory.collectAsStateWithLifecycle()
                FlowSwitchRow(
                    title = stringResource(R.string.auth_history_title),
                    supportingText = stringResource(R.string.auth_history_summary),
                    checked = report,
                    onCheckedChange = viewModel::setReportHistory,
                    leadingIcon = Icons.Outlined.History,
                    shape = shape,
                )
            }
            row("auth.account.import") { shape ->
                val importing by viewModel.importing.collectAsStateWithLifecycle()
                FlowNavRow(
                    title = stringResource(R.string.auth_import_title),
                    supportingText = stringResource(R.string.auth_import_summary),
                    leadingIcon = Icons.Outlined.Subscriptions,
                    showChevron = false,
                    enabled = active && !importing,
                    trailingContent = if (importing) ({ CircularProgressIndicator(modifier = Modifier.size(ProgressSize)) }) else null,
                    shape = shape,
                    onClick = viewModel::importSubscriptions,
                )
            }
        }
        group(key = "auth.account.actions") {
            if (!active) {
                row("auth.account.sign_in_again") { shape ->
                    FlowNavRow(
                        title = stringResource(R.string.auth_account_sign_in_again),
                        leadingIcon = Icons.AutoMirrored.Outlined.Login,
                        showChevron = false,
                        shape = shape,
                        onClick = onSignInAgain,
                    )
                }
            }
            row("auth.account.sign_out") { shape ->
                FlowNavRow(
                    title = stringResource(R.string.auth_sign_out),
                    leadingIcon = Icons.AutoMirrored.Outlined.Logout,
                    showChevron = false,
                    destructive = true,
                    shape = shape,
                    onClick = viewModel::signOut,
                )
            }
        }
    }
}

@Composable
private fun AccountCard(
    session: AccountSession,
    expired: Boolean,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Row(
            modifier = Modifier.padding(CardPadding),
            horizontalArrangement = Arrangement.spacedBy(CardGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AccountAvatar(session.display.avatarUrl, AvatarSize.Card)
            Column {
                Text(session.display.name, style = MaterialTheme.typography.titleLarge)
                session.display.handle?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (expired) {
                    Text(
                        stringResource(R.string.auth_account_signed_out_by_youtube),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

private val CardPadding = 16.dp
private val CardGap = 16.dp
private val ProgressSize = 24.dp
