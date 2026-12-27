package io.github.aedev.flow.data.local.entity

/** A playlist with its entries, as taken out of the library: everything needed to put it back. */
data class StoredPlaylist(
    val playlist: PlaylistEntity,
    val entries: List<PlaylistVideoCrossRef>,
)
