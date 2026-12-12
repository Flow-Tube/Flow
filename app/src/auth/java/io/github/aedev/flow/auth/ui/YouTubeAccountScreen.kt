package io.github.aedev.flow.auth.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.auth.session.AccountSession
import io.github.aedev.flow.auth.session.SessionState
import io.github.aedev.flow.ui.components.settings.SettingsPage
import io.github.aedev.flow.ui.components.shared.FlowNavRow

@Composable
internal fun YouTubeAccountScreen(
    state: SessionState,
    onBack: () -> Unit,
    onSignInAgain: () -> Unit,
    onSignOut: () -> Unit,
) {
    val session =
        when (state) {
            is SessionState.Active -> state.session
            is SessionState.Expired -> state.session
            SessionState.SignedOut -> return
        }
    SettingsPage(title = stringResource(R.string.auth_account_title), onBack = onBack) {
        item("auth.account.card") { AccountCard(session, expired = state is SessionState.Expired) }
        group(key = "auth.account.actions") {
            if (state is SessionState.Expired) {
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
                    onClick = onSignOut,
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
