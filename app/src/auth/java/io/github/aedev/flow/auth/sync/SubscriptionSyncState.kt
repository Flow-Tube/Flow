package io.github.aedev.flow.auth.sync

import android.content.Context
import android.util.AtomicFile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/** The last read of each account's subscriptions, in no-backup storage that signing out deletes. */
@Singleton
class SubscriptionSyncState
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        private val lock = Mutex()
        private val folder: File get() = File(context.noBackupFilesDir, FOLDER)
        private val json = Json { ignoreUnknownKeys = true }

        internal suspend fun read(account: String): SubscriptionSyncRecord? =
            lock.withLock { withContext(Dispatchers.IO) { load(account) } }

        internal suspend fun write(
            account: String,
            change: (SubscriptionSyncRecord?) -> SubscriptionSyncRecord,
        ) = lock.withLock {
            withContext(Dispatchers.IO) {
                val file = file(account)
                val next = change(load(account))
                folder.mkdirs()
                val out =
                    try {
                        file.startWrite()
                    } catch (_: IOException) {
                        return@withContext
                    }
                try {
                    out.write(json.encodeToString(SubscriptionSyncRecord.serializer(), next).encodeToByteArray())
                    file.finishWrite(out)
                } catch (_: IOException) {
                    file.failWrite(out)
                }
            }
        }

        /** Flow keeps a follow of the account's [accountId] under [flowId]: an artist page names another channel to subscribe to. */
        suspend fun alias(
            account: String,
            accountId: String,
            flowId: String,
        ) {
            if (accountId == flowId) return
            write(account) { record -> (record ?: SubscriptionSyncRecord()).let { it.copy(aliases = it.aliases + (accountId to flowId)) } }
        }

        suspend fun clear() = lock.withLock { withContext(Dispatchers.IO) { folder.deleteRecursively() } }

        private fun load(account: String): SubscriptionSyncRecord? {
            val file = file(account)
            if (!file.baseFile.exists()) return null
            return try {
                json.decodeFromString(SubscriptionSyncRecord.serializer(), file.readFully().decodeToString())
            } catch (_: Exception) {
                null
            }
        }

        private fun file(account: String): AtomicFile {
            val digest = MessageDigest.getInstance("SHA-256").digest(account.encodeToByteArray())
            return AtomicFile(File(folder, digest.joinToString("") { "%02x".format(it) } + ".json"))
        }

        private companion object {
            const val FOLDER = "account_subscription_sync"
        }
    }
