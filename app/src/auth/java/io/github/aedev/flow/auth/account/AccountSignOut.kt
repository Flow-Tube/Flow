package io.github.aedev.flow.auth.account

import io.github.aedev.flow.auth.library.PlaylistKeeper
import io.github.aedev.flow.di.ApplicationScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** How far signing out has got. */
sealed interface SignOutState {
    data object Idle : SignOutState

    /** Saving the account's playlists in Flow; [total] is 0 until they are listed. */
    data class Saving(
        val done: Int,
        val total: Int,
    ) : SignOutState

    /** Some playlists could not be saved, so the viewer decides whether to sign out without them. */
    data object Unsaved : SignOutState
}

/**
 * Signs out, first saving the account's playlists in Flow when the viewer keeps them. It runs in the app's scope, so
 * leaving the screen does not stop it, and the account stays signed in until everything is saved.
 */
@Singleton
class AccountSignOut
    @Inject
    constructor(
        private val accounts: YouTubeAccounts,
        private val settings: AccountSettings,
        private val keeper: PlaylistKeeper,
        @ApplicationScope private val scope: CoroutineScope,
    ) {
        private val _state = MutableStateFlow<SignOutState>(SignOutState.Idle)
        val state: StateFlow<SignOutState> = _state.asStateFlow()

        fun start() {
            if (!_state.compareAndSet(SignOutState.Idle, SignOutState.Saving(0, 0))) return
            scope.launch { if (!settings.keepPlaylists.first() || keepPlaylists()) finish() else _state.value = SignOutState.Unsaved }
        }

        /** Signs out without the playlists that could not be saved. */
        fun signOutAnyway() {
            if (_state.compareAndSet(SignOutState.Unsaved, SignOutState.Saving(0, 0))) scope.launch { finish() }
        }

        fun staySignedIn() {
            _state.compareAndSet(SignOutState.Unsaved, SignOutState.Idle)
        }

        private suspend fun keepPlaylists(): Boolean {
            val account = accounts.current?.accountKey ?: return false
            return try {
                keeper.keepAll(account) { done, total -> _state.value = SignOutState.Saving(done, total) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
        }

        private suspend fun finish() {
            try {
                accounts.signOut()
            } finally {
                _state.value = SignOutState.Idle
            }
        }
    }
