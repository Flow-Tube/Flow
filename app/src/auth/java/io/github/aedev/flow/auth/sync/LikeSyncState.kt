package io.github.aedev.flow.auth.sync

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.auth.account.AccountRecordStore
import io.github.aedev.flow.data.account.VideoRating
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** The last read of each account's likes and the ratings still on their way to it, in no-backup storage. */
@Singleton
class LikeSyncState
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        private val store = AccountRecordStore({ File(context.noBackupFilesDir, FOLDER) }, LikeSyncRecord.serializer())

        internal suspend fun read(account: String): LikeSyncRecord? = store.read(account)

        internal suspend fun write(
            account: String,
            change: (LikeSyncRecord?) -> LikeSyncRecord,
        ) = store.write(account, change)

        /** Keeps the viewer's latest rating of [videoId] until a read of the account shows it, so it survives a failed send. */
        suspend fun vote(
            account: String,
            videoId: String,
            rating: VideoRating,
            music: Boolean,
        ) = write(account) { record ->
            val current = record ?: LikeSyncRecord()
            current.copy(pending = current.pending + (videoId to PendingVote(rating, music, System.currentTimeMillis())))
        }

        suspend fun clear() = store.clear()

        private companion object {
            const val FOLDER = "account_like_sync"
        }
    }
