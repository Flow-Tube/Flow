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

        /** Keeps the viewer's latest rating of [videoId] until YouTube takes it, so it survives a failed send. */
        suspend fun vote(
            account: String,
            videoId: String,
            rating: VideoRating,
            music: Boolean,
            atMs: Long,
        ) = votes(account, mapOf(videoId to PendingVote(rating, music, atMs)))

        internal suspend fun votes(
            account: String,
            votes: Map<String, PendingVote>,
        ) = write(account) { record -> (record ?: LikeSyncRecord()).let { it.copy(pending = it.pending + votes) } }

        /** YouTube took the rating of [videoId] made at [atMs]; a newer one made meanwhile stays. */
        suspend fun sent(
            account: String,
            videoId: String,
            rating: VideoRating,
            atMs: Long,
        ) = write(account) { it.afterSent(videoId, rating, atMs) }

        /** The account dislikes [videoId], or no longer does. */
        suspend fun disliked(
            account: String,
            videoId: String,
            disliked: Boolean,
        ) {
            if (videoId in read(account)?.disliked.orEmpty() == disliked) return
            write(account) { record ->
                val current = record ?: LikeSyncRecord()
                current.copy(disliked = if (disliked) current.disliked + videoId else current.disliked - videoId)
            }
        }

        suspend fun clear() = store.clear()

        private companion object {
            const val FOLDER = "account_like_sync"
        }
    }
