package io.github.aedev.flow.player

import android.app.ActivityManager
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.data.backup.BackupCoordinator
import io.github.aedev.flow.data.local.dao.DownloadDao
import io.github.aedev.flow.data.profile.BeforeProfileSwitch
import io.github.aedev.flow.data.recommendation.FlowNeuroEngine
import io.github.aedev.flow.data.recommendation.music.MusicBrainEngine
import io.github.aedev.flow.data.scrobble.Scrobbler
import io.github.aedev.flow.data.stats.VideoStatsRecorder
import io.github.aedev.flow.discord.DiscordPresenceController
import io.github.aedev.flow.sync.SyncManager
import io.github.aedev.flow.sync2.service.LinkedSync
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/** The steps a profile switch and the sleep timer's Close app share, on a device. */
class AppShutdownSteps
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val musicResumeTracker: MusicResumeTracker,
        private val videoResumeTracker: VideoResumeTracker,
        private val scrobbler: Scrobbler,
        private val musicBrainEngine: MusicBrainEngine,
        private val neuroEngine: FlowNeuroEngine,
        private val videoStats: VideoStatsRecorder,
        private val discord: DiscordPresenceController,
        private val sync: dagger.Lazy<SyncManager>,
        private val linked: dagger.Lazy<LinkedSync>,
        private val backups: dagger.Lazy<BackupCoordinator>,
        private val downloadDao: DownloadDao,
    ) : CloseAppSteps {
        val syncing: Boolean get() = sync.get().isBusy || linked.get().syncing.value

        val backingUp: Boolean get() = backups.get().isRunning

        override fun finishOpenSessions() = BeforeProfileSwitch.run()

        override suspend fun saveQueue() = EnhancedMusicPlayerManager.persistQueueNow()

        override suspend fun stopPlayback() = PlaybackShutdown.stopForSwitch(context)

        // The music brain goes after the service has stopped: stopping finalizes the listen session it learns from.
        override suspend fun awaitWrites() {
            musicResumeTracker.awaitWrites()
            videoResumeTracker.awaitWrites()
            scrobbler.awaitWrites()
            musicBrainEngine.awaitWrites()
            neuroEngine.awaitWrites()
            videoStats.awaitWrites()
        }

        // Discord would show the last track until its gateway noticed the process was gone.
        override suspend fun endDiscord() {
            withTimeoutOrNull(DISCORD_TIMEOUT_MS) { discord.endForSwitch() }
        }

        override fun removeTasks() {
            context.getSystemService(ActivityManager::class.java)?.appTasks?.forEach { it.finishAndRemoveTask() }
        }

        override suspend fun keepsProcess(): Boolean = syncing || backingUp || downloadDao.hasQueuedDownloads()

        override fun endProcess() = Runtime.getRuntime().exit(0)
    }

private const val DISCORD_TIMEOUT_MS = 2_000L
