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

/** [this] without the playlists Flow removed less than [REMOVED_KEEP_MS] before [nowMs]. */
internal fun List<AccountLibraryPlaylist>.withoutRemoved(
    removed: Map<String, Long>,
    nowMs: Long,
): List<AccountLibraryPlaylist> {
    if (removed.isEmpty()) return this
    return filterNot { playlist -> removed[playlist.playlist.id]?.let { nowMs - it < REMOVED_KEEP_MS } == true }
}

internal const val REMOVED_KEEP_MS = 10 * 60_000L
