package io.github.aedev.flow.auth.ui

import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.R
import io.github.aedev.flow.auth.feed.YouTubeAccountFeeds
import io.github.aedev.flow.auth.playlists.MovablePlaylist
import io.github.aedev.flow.auth.playlists.MoveReport
import io.github.aedev.flow.auth.playlists.PlaylistMoveOffer
import io.github.aedev.flow.ui.components.profiles.AccountPrompts
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The auth build's dialogs over the app: the offer to move Flow's playlists to a newly signed-in account. */
class YouTubeAccountPrompts
    @Inject
    constructor() : AccountPrompts {
        @Composable
        override fun Content() {
            PlaylistMovePrompt()
        }
    }

/** An offer waiting for an answer: [playlists] would move to [account]. */
data class PendingMove(
    val account: String,
    val playlists: List<MovablePlaylist>,
)

@HiltViewModel
class PlaylistMoveViewModel
    @Inject
    constructor(
        feeds: YouTubeAccountFeeds,
        private val offer: PlaylistMoveOffer,
    ) : ViewModel() {
        private val _pending = MutableStateFlow<PendingMove?>(null)
        val pending: StateFlow<PendingMove?> = _pending.asStateFlow()

        private val reportChannel = Channel<MoveReport>(Channel.BUFFERED)
        val reports = reportChannel.receiveAsFlow()

        init {
            viewModelScope.launch {
                feeds.accountKey.collectLatest { account ->
                    _pending.value = account?.let { key -> offer.offerFor(key).takeIf { it.isNotEmpty() }?.let { PendingMove(key, it) } }
                }
            }
        }

        fun accept() {
            val move = _pending.value ?: return
            _pending.value = null
            viewModelScope.launch { reportChannel.send(offer.accept(move.account, move.playlists)) }
        }

        fun decline() {
            val move = _pending.value ?: return
            _pending.value = null
            viewModelScope.launch { offer.decline(move.account) }
        }
    }

@Composable
private fun PlaylistMovePrompt(viewModel: PlaylistMoveViewModel = hiltViewModel()) {
    val context = LocalContext.current
    LaunchedEffect(viewModel) {
        viewModel.reports.collect { report ->
            val resources = context.resources
            val message =
                listOfNotNull(
                    report.moved.takeIf { it > 0 }?.let { resources.getQuantityString(R.plurals.auth_move_offer_done, it, it) },
                    report.refused.takeIf { it > 0 }?.let { resources.getQuantityString(R.plurals.auth_move_offer_refused, it, it) },
                ).joinToString("\n")
            if (message.isNotEmpty()) Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }
    val pending by viewModel.pending.collectAsStateWithLifecycle()
    val move = pending ?: return
    AlertDialog(
        onDismissRequest = viewModel::decline,
        title = { Text(pluralStringResource(R.plurals.auth_move_offer_title, move.playlists.size, move.playlists.size)) },
        text = { Text(stringResource(R.string.auth_move_offer_text)) },
        confirmButton = { TextButton(onClick = viewModel::accept) { Text(stringResource(R.string.auth_move_offer_confirm)) } },
        dismissButton = { TextButton(onClick = viewModel::decline) { Text(stringResource(R.string.auth_move_offer_decline)) } },
    )
}
