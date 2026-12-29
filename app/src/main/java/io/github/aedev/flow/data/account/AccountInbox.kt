package io.github.aedev.flow.data.account

import io.github.aedev.flow.data.local.entity.NotificationEntity
import kotlinx.coroutines.flow.Flow

/**
 * The signed-in account's YouTube notifications. Every other build binds none, and then the inbox holds only Flow's own.
 * Its notifications carry [ACCOUNT_NOTIFICATION] and a negative id, and are never stored.
 */
interface AccountInbox {
    /** How many the account has not seen; reading this never marks them seen. */
    val unseen: Flow<Int>

    /** What was read so far, null while no account is signed in. */
    val inbox: Flow<AccountInboxRead?>

    /** Reads the newest ones, which marks all of them seen on YouTube, as opening its bell does. */
    suspend fun open()

    suspend fun loadMore()

    /** Marks [id] read on YouTube, and gives the page to open when the notification is not about a video. */
    fun opened(id: Int): String?

    /** Hides [ids] on YouTube, which it cannot take back. */
    fun hide(ids: Set<Int>)
}

data class AccountInboxRead(
    val items: List<NotificationEntity> = emptyList(),
    val newIds: Set<Int> = emptySet(),
    val hasMore: Boolean = true,
    /** The last read got no answer; [AccountInbox.loadMore] tries it again. */
    val failed: Boolean = false,
)

const val ACCOUNT_NOTIFICATION = "YOUTUBE"

val NotificationEntity.isFromAccount: Boolean get() = type == ACCOUNT_NOTIFICATION
