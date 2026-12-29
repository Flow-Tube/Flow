package io.github.aedev.flow.auth.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.PlaylistAddCheck
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.auth.account.AccountPlan
import io.github.aedev.flow.auth.account.ChannelChoice
import io.github.aedev.flow.auth.account.SignOutState
import io.github.aedev.flow.auth.session.AccountSession
import io.github.aedev.flow.auth.session.SessionState
import io.github.aedev.flow.auth.sync.ImportResult
import io.github.aedev.flow.ui.components.settings.SettingsPage
import io.github.aedev.flow.ui.components.shared.FlowConfirmDialog
import io.github.aedev.flow.ui.components.shared.FlowNavRow
import io.github.aedev.flow.ui.components.shared.FlowSpinner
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
    val active = state is SessionState.Active
    val signOutState by viewModel.signOutState.collectAsStateWithLifecycle()
    val saving = signOutState as? SignOutState.Saving
    if (signOutState == SignOutState.Unsaved) {
        FlowConfirmDialog(
            title = stringResource(R.string.auth_keep_failed_title),
            text = stringResource(R.string.auth_keep_failed_body),
            confirmLabel = stringResource(R.string.auth_sign_out),
            onConfirm = viewModel::signOutAnyway,
            onDismiss = viewModel::staySignedIn,
        )
    }
    SettingsPage(
        title = stringResource(R.string.auth_account_title),
        onBack = onBack,
        snackbarHostState = snackbarHostState,
        modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
    ) {
        item("auth.account.card") {
            val channels by viewModel.channels.collectAsStateWithLifecycle()
            val loading by viewModel.loadingChannels.collectAsStateWithLifecycle()
            val plan by viewModel.plan.collectAsStateWithLifecycle()
            AccountCard(
                session = session,
                plan = plan,
                expired = !active,
                switchable = saving == null,
                channels = channels,
                loadingChannels = loading,
                onOpenChannels = viewModel::loadChannels,
                onSelectChannel = viewModel::switchChannel,
                onDismissChannels = viewModel::dismissChannels,
            )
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
                val paused by viewModel.historyPaused.collectAsStateWithLifecycle()
                FlowSwitchRow(
                    title = stringResource(R.string.auth_history_title),
                    supportingText =
                        stringResource(
                            if (paused ==
                                true
                            ) {
                                R.string.auth_history_paused_summary
                            } else {
                                R.string.auth_history_summary
                            },
                        ),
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
                    trailingContent = if (importing) ({ FlowSpinner(modifier = Modifier.size(ProgressSize)) }) else null,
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
            row("auth.account.keep") { shape ->
                val keep by viewModel.keepPlaylists.collectAsStateWithLifecycle()
                FlowSwitchRow(
                    title = stringResource(R.string.auth_keep_title),
                    supportingText = stringResource(R.string.auth_keep_summary),
                    checked = keep,
                    onCheckedChange = viewModel::setKeepPlaylists,
                    leadingIcon = Icons.AutoMirrored.Outlined.PlaylistAddCheck,
                    enabled = saving == null,
                    shape = shape,
                )
            }
            row("auth.account.sign_out") { shape ->
                FlowNavRow(
                    title = stringResource(R.string.auth_sign_out),
                    supportingText =
                        saving?.takeIf { it.total > 0 }?.let { stringResource(R.string.auth_keep_progress, it.done, it.total) },
                    enabled = saving == null,
                    trailingContent = if (saving != null) ({ FlowSpinner(modifier = Modifier.size(ProgressSize)) }) else null,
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

/** The signed-in channel; tapping it opens the account's other channels to switch to. */
@Composable
private fun AccountCard(
    session: AccountSession,
    plan: AccountPlan?,
    expired: Boolean,
    switchable: Boolean,
    channels: List<ChannelChoice>?,
    loadingChannels: Boolean,
    onOpenChannels: () -> Unit,
    onSelectChannel: (String) -> Unit,
    onDismissChannels: () -> Unit,
) {
    Box {
        Card(
            onClick = onOpenChannels,
            enabled = !expired && switchable && !loadingChannels,
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            colors =
                CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    disabledContentColor = MaterialTheme.colorScheme.onSurface,
                ),
        ) {
            AccountCardContent(session, plan, expired, loadingChannels, menuOpen = channels != null)
        }
        DropdownMenu(
            expanded = channels != null,
            onDismissRequest = onDismissChannels,
            shape = MaterialTheme.shapes.large,
        ) {
            channels.orEmpty().forEach { channel ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(channel.name, style = MaterialTheme.typography.bodyLarge)
                            channel.handle?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    },
                    leadingIcon = { AccountAvatar(channel.avatarUrl, MenuAvatarSize) },
                    trailingIcon = if (channel.isSelected) ({ Icon(Icons.Rounded.Check, contentDescription = null) }) else null,
                    onClick = { onSelectChannel(channel.identity.dataSyncId) },
                )
            }
        }
    }
}

@Composable
private fun AccountCardContent(
    session: AccountSession,
    plan: AccountPlan?,
    expired: Boolean,
    loadingChannels: Boolean,
    menuOpen: Boolean,
) {
    Row(
        modifier = Modifier.padding(CardPadding),
        horizontalArrangement = Arrangement.spacedBy(CardGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AccountAvatar(session.display.avatarUrl, CardAvatarSize)
        Column(modifier = Modifier.weight(1f)) {
            Text(session.display.name, style = MaterialTheme.typography.titleLarge)
            session.display.handle?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (plan != null && !expired) {
                Text(
                    stringResource(if (plan == AccountPlan.PREMIUM) R.string.auth_plan_premium else R.string.auth_plan_free),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (expired) {
                Text(
                    stringResource(R.string.auth_account_signed_out_by_youtube),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        when {
            loadingChannels -> FlowSpinner(modifier = Modifier.size(SwitcherSize))
            !expired -> ChannelSwitcherChevron(menuOpen)
        }
    }
}

/** Turns over while the channel menu is open, on the motion scheme's effects spec. */
@Composable
private fun ChannelSwitcherChevron(menuOpen: Boolean) {
    val turn by animateFloatAsState(
        targetValue = if (menuOpen) HALF_TURN else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "channelChevron",
    )
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(SwitcherSize),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                Icons.Rounded.ExpandMore,
                contentDescription = stringResource(R.string.auth_channel_title),
                modifier = Modifier.size(ChevronSize).graphicsLayer { rotationZ = turn },
            )
        }
    }
}

private val CardPadding = 16.dp
private val CardGap = 16.dp
private val ProgressSize = 24.dp
private val SwitcherSize = 40.dp
private val ChevronSize = 28.dp
private val MenuAvatarSize = 32.dp
private val CardAvatarSize = 56.dp
private const val HALF_TURN = 180f
