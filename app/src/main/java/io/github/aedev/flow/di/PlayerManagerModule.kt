package io.github.aedev.flow.di

import dagger.Lazy
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.github.aedev.flow.data.account.AccountWatch
import io.github.aedev.flow.data.account.resumePosition
import io.github.aedev.flow.data.local.SubscriptionRepository
import io.github.aedev.flow.data.local.ViewHistory
import io.github.aedev.flow.data.localmedia.LocalMediaIds
import io.github.aedev.flow.data.localmedia.LocalSubtitles
import io.github.aedev.flow.data.recommendation.FlowNeuroEngine
import io.github.aedev.flow.data.video.OfflineSubtitleStore
import io.github.aedev.flow.data.video.VideoDownloadManager
import io.github.aedev.flow.player.EnhancedPlayerManager
import io.github.aedev.flow.player.LocalCaptionSource
import io.github.aedev.flow.player.LocalCaptions
import io.github.aedev.flow.player.LocalCopySource
import io.github.aedev.flow.player.PlaybackResumePolicy
import io.github.aedev.flow.player.ResumePositionSource
import io.github.aedev.flow.player.VideoResumeTracker
import io.github.aedev.flow.player.WatchedSuggestions
import io.github.aedev.flow.player.WatchedSuggestionsSource
import io.github.aedev.flow.player.dlna.StreamProxyServer
import io.github.aedev.flow.player.followedChannelsExclusions
import io.github.aedev.flow.player.shorts.ShortsPlayerPool
import io.github.aedev.flow.utils.PerformanceDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import java.util.Optional
import javax.inject.Qualifier

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class NetworkIoDispatcher

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IoDispatcher

/**
 * Transitional providers around the player-path singletons so consumers can inject them instead of
 * reaching for the static accessors. Every provider delegates to the existing singleton, so object
 * identity and first-creation timing are unchanged (see CLAUDE.md, DI rule 10).
 */
@Module
@InstallIn(SingletonComponent::class)
object PlayerManagerModule {
    @Provides
    fun provideEnhancedPlayerManager(
        videoDownloadManager: VideoDownloadManager,
        neuroEngine: Lazy<FlowNeuroEngine>,
        subscriptionRepository: Lazy<SubscriptionRepository>,
        localSubtitles: Lazy<LocalSubtitles>,
        offlineSubtitleStore: Lazy<OfflineSubtitleStore>,
        watchedSuggestions: Lazy<WatchedSuggestions>,
        viewHistory: Lazy<ViewHistory>,
        videoResume: VideoResumeTracker,
        accountWatch: Optional<Lazy<AccountWatch>>,
    ): EnhancedPlayerManager =
        EnhancedPlayerManager.getInstance().also {
            it.localCopySource =
                LocalCopySource { videoId ->
                    LocalMediaIds.videoUri(videoId)?.toString() ?: videoDownloadManager.localCopyPath(videoId)
                }
            it.localCaptionSource =
                LocalCaptionSource { videoId, path ->
                    val subtitles = localSubtitles.get()
                    val own =
                        if (LocalMediaIds.isLocal(videoId)) subtitles.beside(path) else offlineSubtitleStore.get().load(videoId)
                    LocalCaptions(own + subtitles.picked(videoId), subtitles.offsetMs(videoId))
                }
            it.feedExclusionsSource =
                followedChannelsExclusions(
                    exclusions = { neuroEngine.get().feedExclusions() },
                    subscribed = { subscriptionRepository.get().getAllSubscriptionIds() },
                )
            it.watchedSuggestionsSource = WatchedSuggestionsSource { videos -> watchedSuggestions.get().watchedAmong(videos) }
            it.videoPlaceListener = videoResume
            it.resumePositionSource =
                ResumePositionSource { videoId ->
                    val history = viewHistory.get()
                    PlaybackResumePolicy.resolveStartPosition(
                        savedPosition =
                            accountWatch.orElse(null)?.let { history.resumePosition(videoId, it.get()) }
                                ?: history.getSavedPosition(videoId),
                        durationMs = history.getSavedDuration(videoId),
                        resumeAllowed = true,
                    )
                }
        }

    @Provides
    fun provideShortsPlayerPool(): ShortsPlayerPool = ShortsPlayerPool.getInstance()

    /** Transitional: the cast proxy is still a legacy singleton, shared with DLNA casting. */
    @Provides
    fun provideStreamProxyServer(): StreamProxyServer = StreamProxyServer.getInstance()

    @Provides
    @NetworkIoDispatcher
    fun provideNetworkIoDispatcher(): CoroutineDispatcher = PerformanceDispatcher.networkIO

    @Provides
    @IoDispatcher
    fun provideIoDispatcher(): CoroutineDispatcher = PerformanceDispatcher.diskIO
}
