package io.github.aedev.flow.auth.sync

import android.os.SystemClock
import io.github.aedev.flow.auth.account.AccountSettings
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.account.accountKey
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.data.local.ChannelSubscription
import io.github.aedev.flow.data.local.SubscriptionRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.putJsonArray
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Brings Flow's follows in step with the account's, both ways, as [planSubscriptionSync] lays out: follows made in
 * YouTube's apps are added, ones dropped there are dropped, and a drop made in Flow that never reached the account is
 * sent again. A follow of an official artist channel is a music follow, under Flow's Music subscriptions. Only a complete read is acted on, and only while the account page's sync switch is on.
 */
@Singleton
class SubscriptionSync
    @Inject
    constructor(
        private val accounts: YouTubeAccounts,
        private val settings: AccountSettings,
        private val reader: SubscriptionImport,
        private val subscriptions: SubscriptionRepository,
        private val state: SubscriptionSyncState,
        private val bells: BellSync,
    ) {
        private val running = Mutex()

        suspend fun run() {
            if (!running.tryLock()) return
            try {
                lastRunMs = SystemClock.elapsedRealtime()
                if (!sync()) return
                delay(CONFIRM_WAIT_MS)
                sync()
            } finally {
                running.unlock()
            }
        }

        @Volatile private var lastRunMs = 0L

        @Volatile private var fitsOnePage = false

        /** Reads a list of one page again on a return to Flow after [SHORT_LIST_EVERY_MS]; a longer one waits for the full sync. */
        suspend fun runShortListWhenDue() {
            if (fitsOnePage && SystemClock.elapsedRealtime() - lastRunMs >= SHORT_LIST_EVERY_MS) run()
        }

        /** One read, and whether a second one right after it may settle a follow that is gone from the account. */
        private suspend fun sync(): Boolean {
            if (!settings.mirrorActions.first()) return false
            accounts.ensureRestoring()
            accounts.awaitRestored()
            val account = accounts.current?.accountKey ?: return false
            val read = reader.read() as? ChannelsRead.Complete ?: return false
            fitsOnePage = read.pages == 1
            val local = subscriptions.getAllSubscriptions().first().associate { it.channelId to it.subscribedAt }
            val record = state.read(account)
            val plan =
                planSubscriptionSync(read.channels, local, subscriptions.unsubscribedTombstones(), record, System.currentTimeMillis())
            val artists = read.channels.filter { it.isMusic }.mapTo(HashSet()) { it.id }
            if (plan.add.isNotEmpty()) {
                val now = System.currentTimeMillis()
                subscriptions.subscribeAll(
                    plan.add.map {
                        ChannelSubscription(
                            channelId = it.id,
                            channelName = it.name,
                            channelThumbnail = it.thumbnailUrl,
                            subscribedAt = now,
                            isMusic = it.isMusic,
                        )
                    },
                )
            }
            subscriptions.subscribeAll(artistsUnderVideos(subscriptions.getAllSubscriptions().first(), artists))
            plan.remove.forEach { subscriptions.unsubscribe(it) }
            plan.unsubscribeOnAccount.forEach { id ->
                accounts.call("subscription/unsubscribe", buildJsonObject { putJsonArray("channelIds") { add(id) } }, CallPurpose.DEFAULT)
            }
            val listed = read.channels.mapTo(HashSet()) { it.id }
            val follows = subscriptions.getAllSubscriptions().first().mapTo(HashSet()) { it.channelId }
            state.write(account) { it.afterRead(listed, plan.unsubscribeOnAccount, plan, follows, System.currentTimeMillis()) }
            bells.onRead(account, read.bells)
            return plan.confirmNow
        }

        private companion object {
            const val CONFIRM_WAIT_MS = 5_000L
            const val SHORT_LIST_EVERY_MS = 2 * 60_000L
        }
    }

/** Follows of the official artist channels [artists] that Flow still keeps under videos, as music ones. */
internal fun artistsUnderVideos(
    follows: List<ChannelSubscription>,
    artists: Set<String>,
): List<ChannelSubscription> = follows.filter { !it.isMusic && it.channelId in artists }.map { it.copy(isMusic = true) }
