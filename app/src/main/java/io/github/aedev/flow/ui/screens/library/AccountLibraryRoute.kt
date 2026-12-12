package io.github.aedev.flow.ui.screens.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.ui.components.library.AccountLibraryEntry
import java.util.Optional
import javax.inject.Inject

internal const val ACCOUNT_LIBRARY_ROUTE = "accountLibrary"

@HiltViewModel
internal class AccountLibraryHostViewModel
    @Inject
    constructor(
        entry: Optional<AccountLibraryEntry>,
    ) : ViewModel() {
        val entry: AccountLibraryEntry? = entry.orElse(null)
    }

/** The account library page, or straight back out on a build that has none. */
@Composable
internal fun AccountLibraryRoute(
    onOpenPlaylist: (String) -> Unit,
    onBack: () -> Unit,
    host: AccountLibraryHostViewModel = hiltViewModel(),
) {
    val entry = host.entry
    if (entry == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    entry.Page(onOpenPlaylist = onOpenPlaylist, onBack = onBack)
}
