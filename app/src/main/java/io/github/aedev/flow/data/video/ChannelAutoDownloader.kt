package io.github.aedev.flow.data.video

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.dao.DownloadDao
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.utils.NetworkState
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Downloads the new uploads the subscription check found for chosen channels. With "Only on Wi-Fi"
 * on, uploads found on a metered network wait in a pending list that [ChannelAutoDownloadWorker]
 * drains once the device is on an unmetered network.
 */
@Singleton
class ChannelAutoDownloader
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val preferences: PlayerPreferences,
        private val queuer: BackgroundDownloadQueuer,
        private val downloadDao: DownloadDao,
    ) {
        /** Queues or holds back [videos]; anything already pending is drained too when the network allows. */
        suspend fun deliver(videos: List<Video>) {
            val fresh = videos.filter { downloadDao.getDownloadWithItems(it.id) == null }
            if (preferences.channelAutoDownloadWifiOnly.first() && NetworkState.isMetered(context)) {
                val now = System.currentTimeMillis()
                preferences.addChannelAutoDownloadPending(fresh.map { PendingChannelDownload.of(it, now) })
                if (preferences.channelAutoDownloadPending.first().isNotEmpty()) ChannelAutoDownloadWorker.enqueue(context)
                if (fresh.isNotEmpty()) Log.d(TAG, "Holding ${fresh.size} new upload(s) until Wi-Fi")
                return
            }
            queue(fresh)
            drainPending()
        }

        /** Queues every pending upload that is still wanted, and empties the list. */
        suspend fun drainPending() {
            val pending = PendingChannelDownloads.decode(preferences.channelAutoDownloadPending.first())
            if (pending.isEmpty()) return
            val withRow = pending.mapNotNullTo(HashSet()) { entry -> entry.videoId.takeIf { downloadDao.getDownloadWithItems(it) != null } }
            val toQueue =
                PendingChannelDownloads.toQueue(
                    pending = pending,
                    enabled = preferences.channelAutoDownloadEnabled.first(),
                    channels = preferences.autoDownloadChannels.first(),
                    hasRow = { it in withRow },
                )
            queue(toQueue.map { it.toVideo() })
            preferences.removeChannelAutoDownloadPending(pending.mapTo(HashSet()) { it.videoId })
        }

        private suspend fun queue(videos: List<Video>) {
            if (videos.isEmpty()) return
            val quality = preferences.channelAutoDownloadQuality.first()
            videos.forEach { video ->
                val outcome =
                    runCatching {
                        queuer.queue(
                            video,
                            quality.audioOnly,
                            quality.targetHeight,
                        )
                    }.getOrDefault(QueueOutcome.UNAVAILABLE)
                Log.d(TAG, "Automatic download of ${video.id}: $outcome")
            }
        }

        private companion object {
            const val TAG = "ChannelAutoDownloader"
        }
    }
