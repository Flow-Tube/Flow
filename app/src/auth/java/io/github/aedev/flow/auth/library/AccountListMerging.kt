package io.github.aedev.flow.auth.library

import io.github.aedev.flow.data.account.AccountLibraryPlaylist
import io.github.aedev.flow.data.account.AccountListRead

/** Liked videos without the songs of [music], counted as YouTube's total less the songs it counts. */
internal fun AccountListRead.withoutMusic(music: AccountListRead): AccountListRead {
    if (music.videos.isEmpty()) return this
    val songs = music.videos.mapTo(HashSet()) { it.id }
    val kept = videos.filterNot { it.id in songs }
    return copy(videos = kept, total = total?.let { all -> (all - (music.total ?: music.videos.size)).coerceAtLeast(kept.size) })
}

/** A playlist Flow made on [account] at [atMs], in YouTube Music's library or YouTube's. */
internal class CreatedPlaylist(
    val account: String,
    val music: Boolean,
    val atMs: Long,
    val playlist: AccountLibraryPlaylist,
)

/** [this] led by what Flow made less than [CHANGED_KEEP_MS] before [nowMs] and YouTube does not list yet, newest first. */
internal fun List<AccountLibraryPlaylist>.withCreated(
    created: List<CreatedPlaylist>,
    nowMs: Long,
): List<AccountLibraryPlaylist> {
    if (created.isEmpty()) return this
    val listed = mapTo(HashSet()) { it.playlist.id }
    return created
        .filter { nowMs - it.atMs < CHANGED_KEEP_MS && it.playlist.playlist.id !in listed }
        .sortedByDescending { it.atMs }
        .map { it.playlist } + this
}

/** [this] without the playlists Flow removed less than [CHANGED_KEEP_MS] before [nowMs]. */
internal fun List<AccountLibraryPlaylist>.withoutRemoved(
    removed: Map<String, Long>,
    nowMs: Long,
): List<AccountLibraryPlaylist> {
    if (removed.isEmpty()) return this
    return filterNot { playlist -> removed[playlist.playlist.id]?.let { nowMs - it < CHANGED_KEEP_MS } == true }
}

internal const val CHANGED_KEEP_MS = 10 * 60_000L
