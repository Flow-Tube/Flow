package io.github.aedev.flow.ui.components.library

import androidx.compose.runtime.Composable

/** The signed-in account's own library, which another build adds to Library. Builds without one show Library unchanged. */
interface AccountLibraryEntry {
    /** The Library row that opens the page; it renders nothing while nobody is signed in. */
    @Composable
    fun Row(onOpen: () -> Unit)

    /** The page itself; [onOpenPlaylist] opens a YouTube playlist by id in Flow's playlist page. */
    @Composable
    fun Page(
        onOpenPlaylist: (String) -> Unit,
        onBack: () -> Unit,
    )
}
