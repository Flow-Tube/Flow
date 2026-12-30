package io.github.aedev.flow.ui.screens.playlists

import io.github.aedev.flow.data.account.withAccountItems
import io.github.aedev.flow.data.model.PlaylistInfo
import io.github.aedev.flow.data.playlist.PlaylistListOrder
import io.github.aedev.flow.data.playlist.sortedFor
import io.github.aedev.flow.data.playlist.sortedWithAccount
import io.github.aedev.flow.ui.components.library.PlaylistOwnershipFilter

/**
 * Owned playlists lead saved ones in every order except [PlaylistListOrder.CUSTOM], where the
 * viewer's own arrangement decides. The signed-in account's own and saved ones go among them as [sortedWithAccount] places them.
 */
internal fun orderedPlaylists(
    owned: List<PlaylistInfo>,
    saved: List<PlaylistInfo>,
    filter: PlaylistOwnershipFilter,
    order: PlaylistListOrder,
    accountOwned: List<PlaylistInfo> = emptyList(),
    accountSaved: List<PlaylistInfo> = emptyList(),
): List<PlaylistInfo> =
    if (order == PlaylistListOrder.CUSTOM) {
        filter
            .select(owned.withAccountItems(accountOwned, PlaylistInfo::id), saved.withAccountItems(accountSaved, PlaylistInfo::id))
            .sortedFor(order)
    } else {
        filter.select(owned.sortedWithAccount(order, accountOwned), saved.sortedWithAccount(order, accountSaved))
    }
