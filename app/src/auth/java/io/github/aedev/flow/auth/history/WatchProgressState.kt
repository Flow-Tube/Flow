package io.github.aedev.flow.auth.history

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.auth.account.AccountRecordStore
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Where each account left the videos it watched last, in no-backup storage that signing out deletes. */
@Singleton
class WatchProgressState
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        private val store = AccountRecordStore({ File(context.noBackupFilesDir, FOLDER) }, WatchProgressRecord.serializer())

        internal suspend fun read(account: String): WatchProgressRecord? = store.read(account)

        internal suspend fun write(
            account: String,
            change: (WatchProgressRecord?) -> WatchProgressRecord,
        ) = store.write(account, change)

        suspend fun clear() = store.clear()

        private companion object {
            const val FOLDER = "account_watch_progress"
        }
    }
