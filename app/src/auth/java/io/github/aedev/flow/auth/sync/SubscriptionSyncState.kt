package io.github.aedev.flow.auth.sync

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.auth.account.AccountRecordStore
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** The last read of each account's subscriptions, in no-backup storage that signing out deletes. */
@Singleton
class SubscriptionSyncState
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        private val store = AccountRecordStore({ File(context.noBackupFilesDir, FOLDER) }, SubscriptionSyncRecord.serializer())

        internal suspend fun read(account: String): SubscriptionSyncRecord? = store.read(account)

        internal suspend fun write(
            account: String,
            change: (SubscriptionSyncRecord?) -> SubscriptionSyncRecord,
        ) = store.write(account, change)

        /** Flow keeps a follow of the account's [accountId] under [flowId]: an artist page names another channel to subscribe to. */
        suspend fun alias(
            account: String,
            accountId: String,
            flowId: String,
        ) {
            if (accountId == flowId) return
            write(account) { record -> (record ?: SubscriptionSyncRecord()).let { it.copy(aliases = it.aliases + (accountId to flowId)) } }
        }

        /** YouTube took a follow of [channelId] made in Flow, or a drop of it; the reads after it know the account had it. */
        internal suspend fun sent(
            account: String,
            channelId: String,
            subscribed: Boolean,
            atMs: Long = System.currentTimeMillis(),
        ) = write(account) { record ->
            (record ?: SubscriptionSyncRecord()).let {
                if (subscribed) {
                    it.copy(sentAt = it.sentAt + (channelId to atMs), dropSentAt = it.dropSentAt - channelId)
                } else {
                    it.copy(sentAt = it.sentAt - channelId, dropSentAt = it.dropSentAt + (channelId to atMs))
                }
            }
        }

        /** Counts [channels] as the first complete read of the account, unless there was one already. */
        internal suspend fun startFrom(
            account: String,
            channels: Set<String>,
        ) = write(account) { record ->
            val current = record ?: SubscriptionSyncRecord()
            if (current.lastScanAtMs != null) current else current.copy(seen = channels, scanAtMs = System.currentTimeMillis())
        }

        suspend fun clear() = store.clear()

        private companion object {
            const val FOLDER = "account_subscription_sync"
        }
    }
