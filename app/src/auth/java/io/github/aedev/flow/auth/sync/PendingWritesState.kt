package io.github.aedev.flow.auth.sync

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.auth.account.AccountRecordStore
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Each account's writes still waiting for the network, in no-backup storage that signing out deletes. */
@Singleton
class PendingWritesState
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        private val store = AccountRecordStore({ File(context.noBackupFilesDir, FOLDER) }, PendingWritesRecord.serializer())

        internal suspend fun read(account: String): PendingWritesRecord? = store.read(account)

        internal suspend fun write(
            account: String,
            change: (PendingWritesRecord?) -> PendingWritesRecord,
        ) = store.write(account, change)

        internal suspend fun add(
            account: String,
            write: PendingWrite,
        ) = store.write(account) { it.queued(write) }

        suspend fun clear() = store.clear()

        private companion object {
            const val FOLDER = "account_pending_writes"
        }
    }
