package io.github.aedev.flow.ui.components.library

import androidx.compose.runtime.Composable
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.data.playlist.PlaylistTrackDetails
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
internal class UnnamedVideosViewModel
    @Inject
    constructor(
        details: PlaylistTrackDetails,
    ) : ViewModel() {
        val ids: StateFlow<Set<String>> = details.unnamed
    }

/** The videos of a playlist that were looked up and got no title, so their rows stop waiting for one. */
@Composable
internal fun unnamedVideoIds(viewModel: UnnamedVideosViewModel = hiltViewModel()): Set<String> =
    viewModel.ids.collectAsStateWithLifecycle().value
