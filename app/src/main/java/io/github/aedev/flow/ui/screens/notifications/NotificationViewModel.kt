package io.github.aedev.flow.ui.screens.notifications

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.Lazy
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.data.account.AccountInbox
import io.github.aedev.flow.data.account.AccountInboxRead
import io.github.aedev.flow.data.account.isFromAccount
import io.github.aedev.flow.data.engagement.VideoFeedbackUseCase
import io.github.aedev.flow.data.local.NotificationRepository
import io.github.aedev.flow.data.local.entity.NotificationEntity
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.repository.YouTubeRepository
import io.github.aedev.flow.data.subscriptions.SubscriptionFeedRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Optional
import javax.inject.Inject

@HiltViewModel
class NotificationViewModel
    @Inject
    constructor(
        private val repository: NotificationRepository,
        // Lazy: the activity-scoped instance behind the badge never saves anything.
        private val feed: Lazy<SubscriptionFeedRepository>,
        private val videoFeedback: Lazy<VideoFeedbackUseCase>,
        private val videos: Lazy<YouTubeRepository>,
        accountInbox: Optional<AccountInbox> = Optional.empty(),
    ) : ViewModel() {
        private val account = accountInbox.orElse(null)

        /** The account's notifications waiting on undo: out of sight, but not yet hidden on YouTube. */
        private val hiding = MutableStateFlow<Set<Int>>(emptySet())

        /** The account's own notifications, null while none is signed in. */
        val accountInbox: StateFlow<AccountInboxRead?> =
            combine(account?.inbox ?: flowOf(null), hiding) { read, hidden ->
                read?.copy(items = read.items.filterNot { it.id in hidden })
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

        val notifications: StateFlow<List<NotificationEntity>> =
            repository.allNotifications
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

        val unreadCount: StateFlow<Int> =
            // Not the sum: YouTube tells about most of Flow's new uploads as well.
            combine(repository.unreadCount, account?.unseen ?: flowOf(0), ::maxOf)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

        private val _newIds = MutableStateFlow<Set<Int>>(emptySet())

        /** What was unread when the inbox opened; it stays marked new for the rest of the visit. */
        val newIds: StateFlow<Set<Int>> = _newIds.asStateFlow()

        private var inboxOpened = false
        private var lastRemoved: List<NotificationEntity> = emptyList()
        private var lastSaved: Video? = null

        /**
         * Takes the unread snapshot, then clears the badge, and refreshes the subscription feed if it is
         * due, which brings new uploads into the inbox. Only the inbox route calls this: the
         * activity-scoped instance behind the badge must never mark anything read.
         */
        fun openInbox() {
            if (inboxOpened) return
            inboxOpened = true
            viewModelScope.launch {
                _newIds.value =
                    repository.allNotifications
                        .first()
                        .filterNot { it.isRead }
                        .mapTo(HashSet()) { it.id }
                repository.markAllAsRead()
            }
            account?.let { viewModelScope.launch { it.open() } }
            viewModelScope.launch {
                try {
                    val feed = feed.get()
                    feed.refresh(feed.planAllRefresh(force = false)).collect()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Inbox feed refresh failed", e)
                }
            }
        }

        /**
         * Removes [notifications] together, so one undo brings them all back. False when they are
         * already the removal waiting on undo: a repeated dismiss of the same row changes nothing.
         */
        fun deleteNotifications(notifications: List<NotificationEntity>): Boolean {
            if (notifications.isEmpty() || lastRemoved.map { it.id }.containsAll(notifications.map { it.id })) return false
            settleRemoval()
            lastRemoved = notifications
            val (theirs, own) = notifications.partition { it.isFromAccount }
            hiding.update { hidden -> hidden + theirs.map { it.id } }
            if (own.isNotEmpty()) viewModelScope.launch { repository.deleteNotifications(own) }
            return true
        }

        fun undoDelete() {
            val removed = lastRemoved.ifEmpty { return }
            lastRemoved = emptyList()
            hiding.value = emptySet()
            val own = removed.filterNot { it.isFromAccount }
            if (own.isNotEmpty()) viewModelScope.launch { repository.restoreNotifications(own.map { it.copy(isRead = true) }) }
        }

        /** Hides on YouTube what was removed, once undo is no longer offered. */
        fun settleRemoval() {
            val ids = hiding.value.ifEmpty { return }
            account?.hide(ids)
            lastRemoved = emptyList()
            hiding.value = emptySet()
        }

        override fun onCleared() = settleRemoval()

        /** Marks one of the account's read on YouTube; gives the page to open when it is not about a video. */
        fun openedFromAccount(notification: NotificationEntity): String? = account?.opened(notification.id)

        suspend fun loadMoreFromAccount() {
            account?.loadMore()
        }

        /** Saves [notification]'s video to Watch later; [onResult] gets false when it was already there. */
        fun saveToWatchLater(
            notification: NotificationEntity,
            onResult: (Boolean) -> Unit,
        ) {
            viewModelScope.launch {
                val video = videoFor(notification)
                val saved = videoFeedback.get().saveToWatchLater(video)
                lastSaved = video.takeIf { saved }
                onResult(saved)
            }
        }

        fun undoSave() {
            val video = lastSaved ?: return
            lastSaved = null
            viewModelScope.launch { videoFeedback.get().setWatchLater(video, saved = false) }
        }

        /** The feed's copy carries the channel and length a notification never stored. */
        suspend fun videoFor(notification: NotificationEntity): Video =
            feed.get().cachedVideo(notification.videoId)
                // YouTube's row holds a sentence, not the video's title and channel.
                ?: notification.takeIf { it.isFromAccount }?.let { videos.get().enrichFromWatchMetadata(it.toVideo()) }
                ?: notification.toVideo()

        /** Clears Flow's own notifications; YouTube has no way to clear the account's at once. */
        fun clearAll() {
            settleRemoval()
            lastRemoved = emptyList()
            viewModelScope.launch { repository.clearAll() }
        }
    }

private const val TAG = "NotificationViewModel"

private fun NotificationEntity.toVideo() =
    Video(
        id = videoId,
        title = title,
        channelName = channelName,
        channelId = "",
        thumbnailUrl = thumbnailUrl.orEmpty(),
        duration = 0,
        viewCount = 0,
        uploadDate = "",
        timestamp = timestamp,
    )
