package io.github.aedev.flow.auth.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.session.SessionState
import io.github.aedev.flow.ui.components.library.AccountLibraryEntry
import io.github.aedev.flow.ui.components.library.LibraryNavigationRow
import io.github.aedev.flow.ui.components.shared.FlowMaxContentWidth
import io.github.aedev.flow.ui.screens.library.LibrarySectionHeader
import javax.inject.Inject

/** Library's YouTube section while an account is signed in, and the page it opens. */
class YouTubeLibraryEntry
    @Inject
    constructor(
        private val accounts: YouTubeAccounts,
    ) : AccountLibraryEntry {
        @Composable
        override fun Row(onOpen: () -> Unit) {
            LaunchedEffect(Unit) { accounts.ensureRestoring() }
            val state by accounts.state.collectAsStateWithLifecycle()
            val session = (state as? SessionState.Active)?.session ?: return
            Column(modifier = Modifier.widthIn(max = FlowMaxContentWidth).padding(horizontal = 16.dp)) {
                LibrarySectionHeader(stringResource(R.string.auth_source_youtube))
                LibraryNavigationRow(
                    icon = Icons.Outlined.VideoLibrary,
                    title = stringResource(R.string.auth_library_title),
                    subtitle = session.display.name,
                    onClick = onOpen,
                )
            }
        }

        @Composable
        override fun Page(
            onOpenPlaylist: (String) -> Unit,
            onBack: () -> Unit,
        ) = YouTubeLibraryPage(onOpenPlaylist = onOpenPlaylist, onBack = onBack)
    }
