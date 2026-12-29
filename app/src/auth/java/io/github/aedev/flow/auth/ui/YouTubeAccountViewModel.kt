package io.github.aedev.flow.auth.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.R
import io.github.aedev.flow.auth.account.AccountPlan
import io.github.aedev.flow.auth.account.AccountSettings
import io.github.aedev.flow.auth.account.AccountSignOut
import io.github.aedev.flow.auth.account.ChannelChoice
import io.github.aedev.flow.auth.account.PremiumPlan
import io.github.aedev.flow.auth.account.SignOutState
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.account.accountKey
import io.github.aedev.flow.auth.library.YouTubeLibrary
import io.github.aedev.flow.auth.session.SessionState
import io.github.aedev.flow.auth.sync.ImportResult
import io.github.aedev.flow.auth.sync.SubscriptionImport
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class YouTubeAccountViewModel
    @Inject
    constructor(
        private val accounts: YouTubeAccounts,
        private val settings: AccountSettings,
        private val premiumPlan: PremiumPlan,
        private val subscriptionImport: SubscriptionImport,
        private val signOut: AccountSignOut,
        library: YouTubeLibrary,
    ) : ViewModel() {
        val state: StateFlow<SessionState> = accounts.state

        val mirrorActions: StateFlow<Boolean> =
            settings.mirrorActions.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

        val reportHistory: StateFlow<Boolean> =
            settings.reportHistory.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

        val historyPaused: StateFlow<Boolean?> =
            library.historyPaused.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

        /** Read when the page opens, for the account shown; null while loading and when YouTube does not say. */
        @OptIn(ExperimentalCoroutinesApi::class)
        val plan: StateFlow<AccountPlan?> =
            accounts.state
                .map { (it as? SessionState.Active)?.session?.accountKey }
                .distinctUntilChanged()
                .transformLatest { account ->
                    emit(null)
                    if (account != null) emit(premiumPlan.read())
                }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

        fun setReportHistory(enabled: Boolean) {
            viewModelScope.launch { settings.setReportHistory(enabled) }
        }

        private val _importing = MutableStateFlow(false)
        val importing: StateFlow<Boolean> = _importing.asStateFlow()

        private val importResults = Channel<ImportResult>(Channel.BUFFERED)
        val importFinished: Flow<ImportResult> = importResults.receiveAsFlow()

        fun setMirrorActions(enabled: Boolean) {
            viewModelScope.launch { settings.setMirrorActions(enabled) }
        }

        fun importSubscriptions() {
            if (_importing.value) return
            _importing.value = true
            viewModelScope.launch {
                importResults.send(subscriptionImport.run())
                _importing.value = false
            }
        }

        private val _channels = MutableStateFlow<List<ChannelChoice>?>(null)

        /** The account's channels once asked for; null until then and after a switch. */
        val channels: StateFlow<List<ChannelChoice>?> = _channels.asStateFlow()

        private val _loadingChannels = MutableStateFlow(false)
        val loadingChannels: StateFlow<Boolean> = _loadingChannels.asStateFlow()

        private val channelErrors = Channel<Int>(Channel.BUFFERED)
        val channelMessages: Flow<Int> = channelErrors.receiveAsFlow()

        fun loadChannels() {
            if (_loadingChannels.value) return
            _loadingChannels.value = true
            viewModelScope.launch {
                val channels = accounts.channels()
                _loadingChannels.value = false
                when {
                    channels == null -> channelErrors.send(R.string.auth_channel_failed)
                    channels.size < 2 -> channelErrors.send(R.string.auth_channel_only_one)
                    else -> _channels.value = channels
                }
            }
        }

        fun dismissChannels() {
            _channels.value = null
        }

        fun switchChannel(dataSyncId: String) {
            val channel = _channels.value?.firstOrNull { it.identity.dataSyncId == dataSyncId } ?: return
            _channels.value = null
            if (channel.isSelected) return
            viewModelScope.launch { accounts.switchChannel(channel) }
        }

        val keepPlaylists: StateFlow<Boolean> =
            settings.keepPlaylists.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

        fun setKeepPlaylists(enabled: Boolean) {
            viewModelScope.launch { settings.setKeepPlaylists(enabled) }
        }

        val signOutState: StateFlow<SignOutState> = signOut.state

        fun signOut() = signOut.start()

        fun signOutAnyway() = signOut.signOutAnyway()

        fun staySignedIn() = signOut.staySignedIn()
    }
