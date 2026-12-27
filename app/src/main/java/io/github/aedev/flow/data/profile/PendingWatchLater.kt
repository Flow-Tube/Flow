package io.github.aedev.flow.data.profile

import android.content.Context
import android.util.Log
import androidx.core.util.AtomicFile
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.data.account.AccountWatchLater
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.model.Video
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Videos saved to the Watch Later of a profile that isn't in use. Its database is only open while it runs, so they
 * wait in its private folder and join the playlist when it next opens.
 */
@Singleton
class PendingWatchLater internal constructor(
    private val runningFile: () -> File,
    private val fileOf: suspend (profileId: String) -> File,
    private val save: suspend (Video, savedAt: Long) -> Unit,
    private val clock: () -> Long,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        playlists: dagger.Lazy<PlaylistRepository>,
        accountWatchLater: dagger.Lazy<AccountWatchLater>,
    ) : this(
        runningFile = { File(ProfileFiles.noBackupRoot(context), FILE_NAME) },
        fileOf = { id ->
            val defaultId =
                ActiveProfile
                    .registry(context)
                    .state
                    .first()
                    .defaultId
            File(ProfileFiles.noBackupRoot(context.noBackupFilesDir, RunningProfile(id, isDefault = id == defaultId)), FILE_NAME)
        },
        save = { video, savedAt ->
            playlists.get().addToWatchLater(video, savedAt)
            accountWatchLater.get().set(listOf(video.id), saved = true)
        },
        clock = System::currentTimeMillis,
    )

    private val lock = Mutex()

    /** Adds [video] to what waits for [profileId], or takes it out again; returns whether it waits now. */
    suspend fun toggle(
        profileId: String,
        video: Video,
    ): Boolean =
        locked {
            val file = fileOf(profileId)
            val waiting = read(file)
            val others = waiting.filterNot { it.id == video.id }
            val add = others.size == waiting.size
            write(file, if (add) others + video.toWaiting(clock()) else others)
            add
        }

    /** Which of [profileIds] have [videoId] waiting. */
    suspend fun holding(
        videoId: String,
        profileIds: List<String>,
    ): Set<String> = locked { profileIds.filterTo(mutableSetOf()) { id -> read(fileOf(id)).any { it.id == videoId } } }

    /** Moves what waits for the running profile into its Watch Later. A list that can't be saved waits for the next start. */
    suspend fun apply() {
        try {
            locked {
                val file = runningFile()
                if (!file.exists()) return@locked
                read(file).forEach { save(it.toVideo(), it.savedAt) }
                file.delete()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Could not add the waiting videos to Watch Later", e)
        }
    }

    private suspend fun <T> locked(block: suspend () -> T): T = withContext(Dispatchers.IO) { lock.withLock { block() } }

    private fun read(file: File): List<WaitingVideo> {
        if (!file.exists()) return emptyList()
        return runCatching { WaitingJson.decodeFromString<List<WaitingVideo>>(file.readText()) }
            .onFailure { Log.w(TAG, "Dropping an unreadable Watch Later list", it) }
            .getOrDefault(emptyList())
    }

    private fun write(
        file: File,
        videos: List<WaitingVideo>,
    ) {
        if (videos.isEmpty()) {
            file.delete()
            return
        }
        file.parentFile?.mkdirs()
        val atomic = AtomicFile(file)
        val out = atomic.startWrite()
        try {
            out.write(WaitingJson.encodeToString(videos).toByteArray())
            atomic.finishWrite(out)
        } catch (e: IOException) {
            atomic.failWrite(out)
            throw e
        }
    }

    companion object {
        private const val TAG = "PendingWatchLater"
        internal const val FILE_NAME = "pending_watch_later.json"
        private val WaitingJson = Json { ignoreUnknownKeys = true }
    }
}

@Serializable
private data class WaitingVideo(
    val id: String,
    val title: String,
    val channelName: String,
    val channelId: String,
    val thumbnailUrl: String,
    val duration: Int,
    val viewCount: Long,
    val uploadDate: String,
    val timestamp: Long,
    val timestampIsExact: Boolean,
    val channelThumbnailUrl: String,
    val isMusic: Boolean,
    val isLive: Boolean,
    val isShort: Boolean,
    val isUpcoming: Boolean,
    val savedAt: Long,
) {
    fun toVideo() =
        Video(
            id = id,
            title = title,
            channelName = channelName,
            channelId = channelId,
            thumbnailUrl = thumbnailUrl,
            duration = duration,
            viewCount = viewCount,
            uploadDate = uploadDate,
            timestamp = timestamp,
            timestampIsExact = timestampIsExact,
            channelThumbnailUrl = channelThumbnailUrl,
            isMusic = isMusic,
            isLive = isLive,
            isShort = isShort,
            isUpcoming = isUpcoming,
        )
}

private fun Video.toWaiting(savedAt: Long) =
    WaitingVideo(
        id = id,
        title = title,
        channelName = channelName,
        channelId = channelId,
        thumbnailUrl = thumbnailUrl,
        duration = duration,
        viewCount = viewCount,
        uploadDate = uploadDate,
        timestamp = timestamp,
        timestampIsExact = timestampIsExact,
        channelThumbnailUrl = channelThumbnailUrl,
        isMusic = isMusic,
        isLive = isLive,
        isShort = isShort,
        isUpcoming = isUpcoming,
        savedAt = savedAt,
    )
