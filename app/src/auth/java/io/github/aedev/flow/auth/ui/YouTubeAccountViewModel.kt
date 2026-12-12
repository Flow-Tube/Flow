package io.github.aedev.flow.auth.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.auth.account.AccountSettings
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.session.SessionState
import io.github.aedev.flow.auth.sync.ImportResult
import io.github.aedev.flow.auth.sync.SubscriptionImport
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class YouTubeAccountViewModel
    @Inject
    constructor(
        private val accounts: YouTubeAccounts,
        private val settings: AccountSettings,
        private val subscriptionImport: SubscriptionImport,
    ) : ViewModel() {
        val state: StateFlow<SessionState> = accounts.state

        val mirrorActions: StateFlow<Boolean> =
            settings.mirrorActions.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

        val reportHistory: StateFlow<Boolean> =
            settings.reportHistory.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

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

        fun signOut() {
            viewModelScope.launch { accounts.signOut() }
        }
    }
