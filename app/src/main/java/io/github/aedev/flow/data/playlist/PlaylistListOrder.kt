package io.github.aedev.flow.data.playlist

import io.github.aedev.flow.data.account.withAccountItems
import io.github.aedev.flow.data.model.PlaylistInfo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.text.Collator

/** How a list of playlists is ordered; [CUSTOM] follows the order the viewer dragged them into. */
enum class PlaylistListOrder(
    val storageValue: String,
) {
    NEWEST("newest"),
    OLDEST("oldest"),
    NAME("name"),
    CUSTOM("custom"),
    ;

    companion object {
        fun fromStorageValue(value: String?): PlaylistListOrder = entries.firstOrNull { it.storageValue == value } ?: NEWEST
    }
}

fun List<PlaylistInfo>.sortedFor(order: PlaylistListOrder): List<PlaylistInfo> =
    when (order) {
        PlaylistListOrder.NEWEST -> {
            sortedByDescending { it.createdAt }
        }

        PlaylistListOrder.OLDEST -> {
            sortedBy { it.createdAt }
        }

        PlaylistListOrder.NAME -> {
            val collator = Collator.getInstance().apply { strength = Collator.PRIMARY }
            sortedWith(compareBy(collator) { it.name })
        }

        PlaylistListOrder.CUSTOM -> {
            sortedWith(compareBy<PlaylistInfo> { it.position }.thenByDescending { it.createdAt })
        }
    }

/**
 * These playlists and the signed-in [account]'s others in [order]. YouTube gives no date for the account's, which lead by
 * date, and an arrangement of the viewer's own keeps them last, as it never placed them.
 */
fun List<PlaylistInfo>.sortedWithAccount(
    order: PlaylistListOrder,
    account: List<PlaylistInfo>,
): List<PlaylistInfo> {
    if (account.isEmpty()) return sortedFor(order)
    return when (order) {
        PlaylistListOrder.NAME -> {
            withAccountItems(account, PlaylistInfo::id).sortedFor(order)
        }

        PlaylistListOrder.CUSTOM -> {
            sortedFor(order).withAccountItems(account, PlaylistInfo::id)
        }

        PlaylistListOrder.NEWEST, PlaylistListOrder.OLDEST -> {
            val (shared, own) = sortedFor(order).partition { playlist -> account.any { it.id == playlist.id } }
            val stored = shared.associateBy { it.id }
            account.map { stored[it.id] ?: it } + own
        }
    }
}

/** These playlists in the order the Library shows them, following it when it changes. */
fun Flow<List<PlaylistInfo>>.inListOrder(order: Flow<PlaylistListOrder>): Flow<List<PlaylistInfo>> =
    combine(this, order) { playlists, current -> playlists.sortedFor(current) }
