package io.github.aedev.flow.ui.components.shared

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.R
import io.github.aedev.flow.data.account.AccountLibrary
import io.github.aedev.flow.data.account.AccountList
import io.github.aedev.flow.data.account.AccountPlaylists
import io.github.aedev.flow.data.account.AccountSync
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import java.util.Optional
import javax.inject.Inject

/** Reads the signed-in account's lists again when the viewer asks; without an account there is nothing to read. */
@HiltViewModel
class AccountRefreshViewModel
    @Inject
    constructor(
        accountLibrary: Optional<AccountLibrary>,
        accountPlaylists: Optional<AccountPlaylists>,
        accountSync: Optional<AccountSync>,
    ) : ViewModel() {
        private val library = accountLibrary.orElse(null)
        private val sync = accountSync.orElse(null)

        val isSignedIn: StateFlow<Boolean> =
            (accountPlaylists.orElse(null)?.isSignedIn ?: flowOf(false))
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

        private val _isRefreshing = MutableStateFlow(false)
        val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

        /** Reads [lists] again, the account's playlists too with [playlists], and whatever [page] of a screen's own reads. */
        fun refresh(
            lists: Set<AccountList>,
            playlists: Boolean,
            page: (suspend () -> Unit)?,
        ) {
            if (_isRefreshing.value) return
            _isRefreshing.value = true
            viewModelScope.launch {
                try {
                    joinAll(
                        launch { library?.refresh(lists, playlists) },
                        launch { sync?.refresh(lists) },
                        launch { page?.invoke() },
                    )
                } finally {
                    _isRefreshing.value = false
                }
            }
        }

        /** Brings the account's subscriptions in step, for a pull on the Subscriptions feed. */
        fun refreshSubscriptions() {
            viewModelScope.launch { sync?.refreshSubscriptions() }
        }
    }

/**
 * Pulls down to read what a screen shows of the signed-in account again: [lists], its [playlists], and [onRefresh] for a
 * page of its own. Without an account, or anything of it on the screen, the content only scrolls.
 */
@Composable
fun AccountRefreshBox(
    lists: Set<AccountList>,
    modifier: Modifier = Modifier,
    playlists: Boolean = false,
    onRefresh: (suspend () -> Unit)? = null,
    viewModel: AccountRefreshViewModel = hiltViewModel(),
    content: @Composable BoxScope.() -> Unit,
) {
    val isSignedIn by viewModel.isSignedIn.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    FlowPullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = { viewModel.refresh(lists, playlists, onRefresh) },
        modifier = modifier,
        enabled = isSignedIn && (lists.isNotEmpty() || playlists || onRefresh != null),
        content = content,
    )
}

/**
 * [AccountRefreshBox]'s pull as a top bar button, for a remote, which can't pull. Shows only on a D-pad, and only where
 * the pull would read something; the box around the page shows the progress.
 */
@Composable
fun DpadAccountRefreshAction(
    lists: Set<AccountList>,
    playlists: Boolean = false,
    onRefresh: (suspend () -> Unit)? = null,
    viewModel: AccountRefreshViewModel = hiltViewModel(),
) {
    if (!LocalDpadNavigation.current || (lists.isEmpty() && !playlists && onRefresh == null)) return
    val isSignedIn by viewModel.isSignedIn.collectAsStateWithLifecycle()
    if (!isSignedIn) return
    IconButton(onClick = { viewModel.refresh(lists, playlists, onRefresh) }) {
        Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.action_refresh))
    }
}
