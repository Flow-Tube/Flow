package io.github.aedev.flow.ui.screens.library

import io.github.aedev.flow.data.account.AccountListRead
import io.github.aedev.flow.data.account.mergedCount
import io.github.aedev.flow.data.account.mixedWithAccount
import io.github.aedev.flow.data.account.withAccountHistory
import io.github.aedev.flow.data.account.withAccountItems
import io.github.aedev.flow.data.local.LikedVideoInfo
import io.github.aedev.flow.data.local.VideoHistoryEntry
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.model.toVideo
import io.github.aedev.flow.data.music.model.toMusicTrack
import io.github.aedev.flow.ui.components.library.LibraryMediaItem
import io.github.aedev.flow.ui.components.library.toLibraryMediaItem

/** One Library list with the account's items among Flow's own, and the whole list's length for its count. */
internal data class LibraryList<T>(
    val items: List<T>,
    val count: Int,
)

internal fun mergedVideos(
    own: List<Video>,
    account: AccountListRead,
): LibraryList<Video> {
    val merged = own.mixedWithAccount(account)
    return LibraryList(merged, mergedCount(merged.size, account))
}

internal fun mergedLikedVideos(
    liked: List<LikedVideoInfo>,
    account: AccountListRead,
): LibraryList<Video> {
    val merged = liked.filterNot { it.isMusic }.map { it.toVideo() }.withAccountItems(account.videos, Video::id)
    return LibraryList(merged, mergedCount(merged.size, account))
}

internal fun mergedLikedMusic(
    liked: List<LikedVideoInfo>,
    account: AccountListRead,
): LibraryList<LibraryMediaItem> {
    val own = liked.filter { it.isMusic }.map { it.toLibraryMediaItem() }
    val merged = own.withAccountItems(account.videos.map { LibraryMediaItem.MusicItem(it.toMusicTrack()) }, LibraryMediaItem::key)
    return LibraryList(merged, mergedCount(merged.size, account))
}

/** Flow's recent history with the account's, newest first, as the Library shelf shows it. */
internal fun mergedRecentHistory(
    recent: List<VideoHistoryEntry>,
    account: AccountListRead,
    limit: Int,
    nowMs: Long,
): List<VideoHistoryEntry> {
    if (account.videos.isEmpty()) return recent
    return withAccountHistory(recent, account.videos, nowMs, account.days, positions = account.positions)
        .sortedByDescending { it.timestamp }
        .take(limit)
}
