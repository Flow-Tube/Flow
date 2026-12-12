package io.github.aedev.flow.auth.library

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.R
import io.github.aedev.flow.data.account.AccountFeedUnavailable
import io.github.aedev.flow.data.model.Playlist
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface LibraryState {
    data object Loading : LibraryState

    data class Failed(
        @StringRes val messageRes: Int,
    ) : LibraryState

    data class Loaded(
        val playlists: List<Playlist>,
        val continuation: String?,
        val loadingMore: Boolean = false,
    ) : LibraryState
}

@HiltViewModel
class YouTubeLibraryViewModel
    @Inject
    constructor(
        private val library: YouTubeLibrary,
    ) : ViewModel() {
        private val _state = MutableStateFlow<LibraryState>(LibraryState.Loading)
        val state: StateFlow<LibraryState> = _state.asStateFlow()
        private var job: Job? = null

        init {
            reload()
        }

        fun reload() {
            job?.cancel()
            _state.value = LibraryState.Loading
            job =
                viewModelScope.launch {
                    _state.value =
                        library.page(null).fold(
                            { LibraryState.Loaded(it.playlists, it.continuation) },
                            { LibraryState.Failed(messageOf(it)) },
                        )
                }
        }

        fun loadMore() {
            val loaded = _state.value as? LibraryState.Loaded ?: return
            val token = loaded.continuation ?: return
            if (loaded.loadingMore) return
            _state.value = loaded.copy(loadingMore = true)
            job =
                viewModelScope.launch {
                    val next = library.page(token).getOrNull()
                    _state.update { current ->
                        val now = current as? LibraryState.Loaded ?: return@update current
                        if (next == null) {
                            now.copy(loadingMore = false, continuation = null)
                        } else {
                            val known = now.playlists.mapTo(HashSet(), Playlist::id)
                            now.copy(
                                playlists = now.playlists + next.playlists.filterNot { it.id in known },
                                continuation = next.continuation,
                                loadingMore = false,
                            )
                        }
                    }
                }
        }

        private fun messageOf(error: Throwable): Int = (error as? AccountFeedUnavailable)?.messageRes ?: R.string.auth_library_failed
    }
