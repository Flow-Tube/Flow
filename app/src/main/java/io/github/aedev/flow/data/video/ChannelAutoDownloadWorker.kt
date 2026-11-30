package io.github.aedev.flow.data.video

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import io.github.aedev.flow.data.profile.ProfileWork

/** Queues the new uploads [ChannelAutoDownloader] held back for Wi-Fi, once an unmetered network is up. */
class ChannelAutoDownloadWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun channelAutoDownloader(): ChannelAutoDownloader
    }

    override suspend fun doWork(): Result {
        if (!ProfileWork.belongsHere(this)) return Result.success()
        EntryPointAccessors
            .fromApplication(applicationContext, Dependencies::class.java)
            .channelAutoDownloader()
            .drainPending()
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "channel_auto_download_pending"

        fun enqueue(context: Context) {
            val request =
                OneTimeWorkRequestBuilder<ChannelAutoDownloadWorker>()
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build())
                    .setInputData(ProfileWork.data(context))
                    .addTag(ProfileWork.tag(context))
                    .build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }
    }
}
