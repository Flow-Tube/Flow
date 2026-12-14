package io.github.aedev.flow.auth.sync

import io.github.aedev.flow.auth.account.AccountSettings
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.account.accountKey
import io.github.aedev.flow.auth.library.YouTubeLibrary
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.data.local.ChannelSubscription
import io.github.aedev.flow.data.local.SubscriptionRepository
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
 * sent again. A follow YouTube Music lists among the library's artists is a music follow, under Flow's Music
 * subscriptions. Only a complete read is acted on, and only while the account page's sync switch is on.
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
        private val library: YouTubeLibrary,
    ) {
        private val running = Mutex()

        suspend fun run() {
            if (!running.tryLock()) return
            try {
                sync()
            } finally {
                running.unlock()
            }
        }

        private suspend fun sync() {
            if (!settings.mirrorActions.first()) return
            accounts.ensureRestoring()
            accounts.awaitRestored()
            val account = accounts.current?.accountKey ?: return
            val read = reader.read() as? ChannelsRead.Complete ?: return
            val local = subscriptions.getAllSubscriptions().first().associate { it.channelId to it.subscribedAt }
            val record = state.read(account)
            val plan = planSubscriptionSync(read.channels, local, subscriptions.unsubscribedTombstones(), record)
            val artists = library.libraryArtistIds()?.let { ids -> ids + ids.mapNotNull { record?.aliases?.get(it) } }.orEmpty()
            if (plan.add.isNotEmpty()) {
                val now = System.currentTimeMillis()
                subscriptions.subscribeAll(
                    plan.add.map {
                        ChannelSubscription(
                            channelId = it.id,
                            channelName = it.name,
                            channelThumbnail = it.thumbnailUrl,
                            subscribedAt = now,
                            isMusic = it.id in artists,
                        )
                    },
                )
            }
            subscriptions.subscribeAll(artistsUnderVideos(subscriptions.getAllSubscriptions().first(), artists))
            plan.remove.forEach { subscriptions.unsubscribe(it) }
            plan.unsubscribeOnAccount.forEach { id ->
                accounts.call("subscription/unsubscribe", buildJsonObject { putJsonArray("channelIds") { add(id) } }, CallPurpose.DEFAULT)
            }
            val seen = read.channels.mapTo(HashSet()) { it.id } - plan.unsubscribeOnAccount
            state.write(account) { latest ->
                SubscriptionSyncRecord(
                    seen = seen,
                    pending = plan.pending,
                    scanAtMs = System.currentTimeMillis(),
                    aliases = latest?.aliases.orEmpty(),
                )
            }
        }
    }

/** Follows of channels YouTube Music lists as the library's [artists] that Flow still keeps under videos, as music ones. */
internal fun artistsUnderVideos(
    follows: List<ChannelSubscription>,
    artists: Set<String>,
): List<ChannelSubscription> = follows.filter { !it.isMusic && it.channelId in artists }.map { it.copy(isMusic = true) }
