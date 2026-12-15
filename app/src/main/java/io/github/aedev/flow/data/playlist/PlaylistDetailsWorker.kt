package io.github.aedev.flow.data.playlist

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import io.github.aedev.flow.data.local.dao.PlaylistDao
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.profile.ProfileWork

/**
 * Names the rows of one playlist that were stored by id alone, [BATCH] at a time in playlist order,
 * and queues the next batch after itself. Every playlist goes through one chain, so an import of
 * many playlists looks them up one after another, and it carries on after the screen is left.
 */
class PlaylistDetailsWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun playlistDao(): PlaylistDao

        fun trackDetails(): PlaylistTrackDetails
    }

    override suspend fun doWork(): Result {
        if (!ProfileWork.belongsHere(this)) return Result.success()
        val playlistId = inputData.getString(KEY_PLAYLIST_ID) ?: return Result.success()
        val after = inputData.getLong(KEY_AFTER_POSITION, Long.MIN_VALUE)
        val dependencies = EntryPointAccessors.fromApplication(applicationContext, Dependencies::class.java)
        val rows = dependencies.playlistDao().untitledRowsAfter(playlistId, after, BATCH)
        if (rows.isEmpty()) return Result.success()
        dependencies.trackDetails().fill(rows.map { it.videoId })
        if (rows.size == BATCH) enqueue(applicationContext, playlistId, rows.last().position)
        return Result.success()
    }

    companion object {
        private const val UNIQUE_NAME = "flow_playlist_details"
        private const val KEY_PLAYLIST_ID = "playlist_id"
        private const val KEY_AFTER_POSITION = "after_position"
        private const val BATCH = 500

        fun enqueue(
            context: Context,
            playlistId: String,
            afterPosition: Long = Long.MIN_VALUE,
        ) {
            val work =
                OneTimeWorkRequestBuilder<PlaylistDetailsWorker>()
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .setInputData(
                        ProfileWork.data(context, workDataOf(KEY_PLAYLIST_ID to playlistId, KEY_AFTER_POSITION to afterPosition)),
                    ).addTag(ProfileWork.tag(context))
                    .build()
            WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, work)
        }
    }
}

/** Queues the lookup for a playlist the first time it shows a row without a title, once per screen. */
internal class PlaylistDetailsRequest(
    private val context: Context,
) {
    private val requested = HashSet<String>()

    fun onRows(
        playlistId: String,
        videos: List<Video>,
    ) {
        if (videos.any { it.title.isEmpty() } && requested.add(playlistId)) PlaylistDetailsWorker.enqueue(context, playlistId)
    }
}
