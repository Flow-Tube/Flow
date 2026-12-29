package io.github.aedev.flow.auth.inbox

import android.os.SystemClock
import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.account.accountKey
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.data.account.AccountFeeds
import io.github.aedev.flow.data.account.AccountInbox
import io.github.aedev.flow.data.account.AccountInboxRead
import io.github.aedev.flow.di.ApplicationScope
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.models.YouTubeClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

/** The account's notifications as youtube.com's bell shows them. */
@Singleton
class YouTubeInbox
    @Inject
    constructor(
        private val accounts: YouTubeAccounts,
        feeds: AccountFeeds,
        @ApplicationScope private val scope: CoroutineScope,
    ) : AccountInbox {
        private class Unseen(
            val account: String,
            val count: Int,
            val atMs: Long,
        )

        private class Read(
            val account: String,
            val shown: AccountInboxRead,
            val rows: Map<Int, InboxItem>,
            val next: String?,
            val unseenLeft: Int,
        )

        private val lastUnseen = MutableStateFlow<Unseen?>(null)
        private val lastRead = MutableStateFlow<Read?>(null)
        private val loading = Mutex()

        /** Asked for when the badge comes on screen, at most every [UNSEEN_KEEP_MS], as often as youtube.com asks. */
        override val unseen: Flow<Int> =
            feeds.accountKey
                .flatMapLatest { account ->
                    if (account == null) {
                        flowOf(0)
                    } else {
                        lastUnseen
                            .map { it?.takeIf { unseen -> unseen.account == account }?.count ?: 0 }
                            .onStart { scope.launch { refreshUnseen(account) } }
                    }
                }.distinctUntilChanged()

        override val inbox: Flow<AccountInboxRead?> =
            combine(feeds.accountKey, lastRead) { account, read ->
                if (account == null) null else read?.takeIf { it.account == account }?.shown ?: AccountInboxRead()
            }.distinctUntilChanged()

        private suspend fun refreshUnseen(account: String) {
            val held = lastUnseen.value
            if (held?.account == account && SystemClock.elapsedRealtime() - held.atMs < UNSEEN_KEEP_MS) return
            val count = readUnseen() ?: return
            // Opening the inbox meanwhile has already set it to zero.
            lastUnseen.compareAndSet(held, Unseen(account, count, SystemClock.elapsedRealtime()))
        }

        private suspend fun readUnseen(): Int? = post("notification/get_unseen_count", JsonObject(emptyMap()))?.let(::parseUnseenCount)

        override suspend fun open() = loading.withLock { readNewest() }

        /**
         * The count is asked for first: it says how many of the rows are new, and reading the rows sets it to zero. The rows
         * wait for it only briefly, and then go by the count the badge showed.
         */
        private suspend fun readNewest() {
            val account = accounts.current?.accountKey ?: return
            val held = lastRead.value?.takeIf { it.account == account } ?: Read(account, AccountInboxRead(), emptyMap(), null, 0)
            lastRead.value = held.failed(false)
            val unseen = withTimeoutOrNull(COUNT_WAIT_MS) { readUnseen() } ?: lastUnseen.value?.takeIf { it.account == account }?.count ?: 0
            val page = post(MENU, buildJsonObject { put("notificationsMenuRequestType", INBOX) })?.let(::parseInboxPage)
            if (page == null) {
                lastRead.value = held.failed(true)
                return
            }
            lastRead.value = Read(account, AccountInboxRead(), emptyMap(), null, unseen).plus(page)
            lastUnseen.value = Unseen(account, 0, SystemClock.elapsedRealtime())
        }

        override suspend fun loadMore() =
            loading.withLock {
                val read = lastRead.value?.takeIf { it.account == accounts.current?.accountKey }
                val token = read?.next
                if (token == null) {
                    if (read?.shown?.hasMore != false) readNewest()
                    return@withLock
                }
                lastRead.update { if (it?.account == read.account) it.failed(false) else it }
                val page = post(MENU, buildJsonObject { put("ctoken", token) })?.let(::parseInboxPage)
                lastRead.update { if (it?.account == read.account) page?.let { more -> it.plus(more) } ?: it.failed(true) else it }
            }

        private fun Read.failed(failed: Boolean) = Read(account, shown.copy(failed = failed), rows, next, unseenLeft)

        private fun Read.plus(page: InboxPage): Read {
            val added = page.items.filterNot { inboxId(it.youTubeId) in rows }
            val now = System.currentTimeMillis()
            val items = added.toNotifications(YouTube.locale.hl, now, after = shown.items.lastOrNull()?.timestamp ?: now)
            // A page of only known rows would lead to the same one again.
            val next = page.next.takeIf { added.isNotEmpty() }
            return Read(
                account = account,
                shown = AccountInboxRead(shown.items + items, shown.newIds + items.take(unseenLeft).map { it.id }, next != null),
                rows = rows + added.associateBy { inboxId(it.youTubeId) },
                next = next,
                unseenLeft = (unseenLeft - items.size).coerceAtLeast(0),
            )
        }

        override fun opened(id: Int): String? {
            val row = lastRead.value?.rows?.get(id) ?: return null
            row.readRequest?.let { scope.launch { record(it) } }
            return row.path?.takeIf { row.videoId == null }?.let { "https://${YouTubeAccounts.WEB_HOST}$it" }
        }

        override fun hide(ids: Set<Int>) {
            val requests =
                lastRead.value
                    ?.rows
                    ?.filterKeys { it in ids }
                    ?.values
                    ?.mapNotNull { it.hideRequest }
                    .orEmpty()
            lastRead.update { read ->
                read?.let {
                    Read(
                        it.account,
                        it.shown.copy(
                            items =
                                it.shown.items.filterNot { item ->
                                    item.id in ids
                                },
                        ),
                        it.rows,
                        it.next,
                        it.unseenLeft,
                    )
                }
            }
            scope.launch { requests.forEach { record(it) } }
        }

        private suspend fun record(request: String) =
            post("notification/record_interactions", buildJsonObject { put("serializedRecordNotificationInteractionsRequest", request) })

        private suspend fun post(
            endpoint: String,
            fields: JsonObject,
        ): JsonObject? =
            (accounts.call(endpoint, fields, CallPurpose.PERSONAL, YouTube.liveWebClient(YouTubeClient.WEB)) as? SignedResult.Ok)?.body

        private companion object {
            const val MENU = "notification/get_notification_menu"
            const val INBOX = "NOTIFICATIONS_MENU_REQUEST_TYPE_INBOX"
            const val COUNT_WAIT_MS = 3_000L
            const val UNSEEN_KEEP_MS = 30 * 60_000L
        }
    }
