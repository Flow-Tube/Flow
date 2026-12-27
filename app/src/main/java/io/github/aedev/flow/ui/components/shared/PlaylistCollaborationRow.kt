package io.github.aedev.flow.ui.components.shared

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.R
import io.github.aedev.flow.data.account.AccountPlaylists
import io.github.aedev.flow.data.account.PlaylistPrivacy
import io.github.aedev.flow.utils.shareLink
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Optional
import javax.inject.Inject

/**
 * What the dialog that edits one of the account's playlists offers beside its name: who can see it, and whether others
 * can add to it. [saved] is who can see it on YouTube now, [selected] what the viewer picked and has not saved yet.
 */
@Composable
internal fun AccountPlaylistOptions(
    playlistId: String,
    saved: PlaylistPrivacy?,
    selected: PlaylistPrivacy,
    onSelect: (PlaylistPrivacy) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PlaylistPrivacyPicker(selected, onSelect)
        PlaylistCollaborationRow(playlistId, allowed = saved != PlaylistPrivacy.PRIVATE)
    }
}

/** Changes on YouTube as soon as it is tapped: the invite link exists only once others may add. */
@Composable
private fun PlaylistCollaborationRow(
    playlistId: String,
    allowed: Boolean,
    viewModel: PlaylistCollaborationViewModel = hiltViewModel(),
) {
    LaunchedEffect(playlistId) { viewModel.load(playlistId) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val collaborative = state.collaborative ?: return
    val context = LocalContext.current
    val enabled = !state.busy && (allowed || collaborative)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .toggleable(collaborative, enabled, Role.Switch) { viewModel.setCollaborative(playlistId, it) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.auth_playlist_collaborate), style = MaterialTheme.typography.bodyLarge)
                Text(
                    text =
                        stringResource(
                            if (enabled ||
                                state.busy
                            ) {
                                R.string.auth_playlist_collaborate_body
                            } else {
                                R.string.auth_playlist_collaborate_private
                            },
                        ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FlowSwitch(checked = collaborative, onCheckedChange = null, enabled = enabled)
        }
        if (collaborative) {
            FilledTonalButton(
                onClick = { viewModel.invite(playlistId) { link -> shareLink(context, link, title = "", linkOnly = true) } },
                enabled = !state.busy,
            ) {
                Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Text(stringResource(R.string.auth_playlist_invite), modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
            }
        }
        if (state.refused) {
            Text(
                text = stringResource(R.string.auth_playlist_change_refused),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

/** [collaborative] is null until YouTube says, and stays null where it offers no collaboration. */
data class PlaylistCollaborationState(
    val collaborative: Boolean? = null,
    val busy: Boolean = false,
    val refused: Boolean = false,
)

@HiltViewModel
class PlaylistCollaborationViewModel
    @Inject
    constructor(
        accountPlaylists: Optional<AccountPlaylists>,
    ) : ViewModel() {
        private val account = accountPlaylists.orElse(null)
        private val _state = MutableStateFlow(PlaylistCollaborationState())
        val state: StateFlow<PlaylistCollaborationState> = _state.asStateFlow()

        fun load(playlistId: String) {
            val account = account ?: return
            _state.value = PlaylistCollaborationState()
            viewModelScope.launch {
                val collaborative = account.isCollaborative(playlistId)
                _state.update { it.copy(collaborative = collaborative) }
            }
        }

        fun setCollaborative(
            playlistId: String,
            collaborative: Boolean,
        ) = change { account ->
            val done = account.setCollaborative(playlistId, collaborative)
            if (done) _state.update { it.copy(collaborative = collaborative) }
            done
        }

        fun invite(
            playlistId: String,
            onLink: (String) -> Unit,
        ) = change { account -> account.inviteLink(playlistId)?.also(onLink) != null }

        private fun change(send: suspend (AccountPlaylists) -> Boolean) {
            val account = account ?: return
            if (_state.value.busy) return
            _state.update { it.copy(busy = true, refused = false) }
            viewModelScope.launch {
                val done = send(account)
                _state.update { it.copy(busy = false, refused = !done) }
            }
        }
    }
