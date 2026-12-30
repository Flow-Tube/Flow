package io.github.aedev.flow

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.compose.material3.ComposeMaterial3Flags
import androidx.compose.material3.ExperimentalMaterial3Api
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import dagger.hilt.android.HiltAndroidApp
import io.github.aedev.flow.applock.AppLock
import io.github.aedev.flow.data.account.AccountAudio
import io.github.aedev.flow.data.account.AccountSync
import io.github.aedev.flow.data.contentfilter.MembersOnlyFilter
import io.github.aedev.flow.data.contentfilter.aislist.AiListRepository
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.SubscriptionRepository
import io.github.aedev.flow.data.music.MusicCache
import io.github.aedev.flow.data.profile.ActiveProfile
import io.github.aedev.flow.data.profile.PendingSlice
import io.github.aedev.flow.data.profile.PendingWatchLater
import io.github.aedev.flow.data.profile.PostSwitchWork
import io.github.aedev.flow.data.profile.ProfileFiles
import io.github.aedev.flow.data.profile.ProfileSlices
import io.github.aedev.flow.data.profile.ProfileWebView
import io.github.aedev.flow.data.profile.ProfileWorkReconciler
import io.github.aedev.flow.data.recommendation.FlowNeuroEngine
import io.github.aedev.flow.data.repository.YouTubePlaylistRepository
import io.github.aedev.flow.data.repository.YouTubeRepository
import io.github.aedev.flow.data.video.downloader.collection.PlaylistDownloadFollower
import io.github.aedev.flow.discord.DiscordPresenceRuntime
import io.github.aedev.flow.innertube.ChannelBrowseCache
import io.github.aedev.flow.innertube.InnerTubeBodyGate
import io.github.aedev.flow.innertube.RequestSigner
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.network.AppProxyManager
import io.github.aedev.flow.network.VpnStateMonitor
import io.github.aedev.flow.notification.AutoBackupWorker
import io.github.aedev.flow.notification.BackgroundCheckScheduler
import io.github.aedev.flow.notification.BreakReminderTimer
import io.github.aedev.flow.notification.DailyLimitGuard
import io.github.aedev.flow.notification.NotificationHelper
import io.github.aedev.flow.platform.memory.DeviceTier
import io.github.aedev.flow.platform.memory.HeapSampler
import io.github.aedev.flow.player.CloseApp
import io.github.aedev.flow.player.GlobalPlayerState
import io.github.aedev.flow.player.SleepTimerManager
import io.github.aedev.flow.player.stream.AccountStreams
import io.github.aedev.flow.player.stream.StreamClientChoice
import io.github.aedev.flow.player.stream.instance.InstanceStreams
import io.github.aedev.flow.sync2.service.LinkedCatchUp
import io.github.aedev.flow.sync2.service.LinkedForeground
import io.github.aedev.flow.sync2.service.LinkedProfiles
import io.github.aedev.flow.sync2.service.LinkedSync
import io.github.aedev.flow.sync2.service.syncAtStart
import io.github.aedev.flow.ui.screens.home.HomeFeedLanguageReset
import io.github.aedev.flow.utils.ActivityCreationBreadcrumbs
import io.github.aedev.flow.utils.AppLanguageManager
import io.github.aedev.flow.utils.FlowCrashHandler
import io.github.aedev.flow.utils.NetworkState
import io.github.aedev.flow.utils.PerformanceDispatcher
import io.github.aedev.flow.utils.cipher.PipePipeNsigDecoder
import io.github.aedev.flow.utils.contentYouTubeLocale
import io.github.aedev.flow.utils.potoken.VisitorIdentityStore
import io.github.aedev.flow.utils.potoken.WebPoTokenSession
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import java.util.Locale
import java.util.Optional
import javax.inject.Inject

@HiltAndroidApp
class FlowApplication :
    Application(),
    SingletonImageLoader.Factory {
    @Inject
    lateinit var imageLoader: ImageLoader

    @Inject
    lateinit var requestSigner: Optional<RequestSigner>

    @Inject
    lateinit var accountSync: Optional<AccountSync>

    @Inject
    lateinit var accountAudio: Optional<AccountAudio>

    @Inject
    lateinit var okHttpClient: OkHttpClient

    @Inject
    lateinit var playlistRepository: YouTubePlaylistRepository

    @Inject
    lateinit var vpnStateMonitor: VpnStateMonitor

    @Inject
    lateinit var visitorIdentityStore: VisitorIdentityStore

    @Inject
    internal lateinit var homeFeedLanguageReset: HomeFeedLanguageReset

    @Inject
    lateinit var profileWorkReconciler: ProfileWorkReconciler

    @Inject
    lateinit var postSwitchWork: PostSwitchWork

    @Inject
    lateinit var profileSlices: dagger.Lazy<ProfileSlices>

    @Inject
    lateinit var pendingWatchLater: PendingWatchLater

    @Inject
    lateinit var closeApp: dagger.Lazy<CloseApp>

    @Inject
    lateinit var linkedForeground: LinkedForeground

    @Inject
    lateinit var breakReminderTimer: BreakReminderTimer

    @Inject
    lateinit var dailyLimitGuard: DailyLimitGuard

    @Inject
    lateinit var appLock: AppLock

    @Inject
    lateinit var linkedProfiles: dagger.Lazy<LinkedProfiles>

    @Inject
    lateinit var linkedSync: dagger.Lazy<LinkedSync>

    @Inject
    lateinit var aiList: AiListRepository

    @Inject
    lateinit var membersOnlyFilter: MembersOnlyFilter

    @Inject
    lateinit var playlistDownloadFollower: PlaylistDownloadFollower

    @Inject
    lateinit var heapSampler: HeapSampler

    @Inject
    lateinit var deviceTier: DeviceTier

    @Inject
    lateinit var youTubeRepository: dagger.Lazy<YouTubeRepository>

    @Inject
    lateinit var subscriptionRepository: dagger.Lazy<SubscriptionRepository>

    override fun newImageLoader(context: PlatformContext): ImageLoader = imageLoader

    companion object {
        private const val TAG = "FlowApplication"
        lateinit var appContext: Context
            private set
    }

    override fun attachBaseContext(base: Context) {
        ActiveProfile.attach(base)
        super.attachBaseContext(AppLanguageManager.wrapContext(base, AppLanguageManager.resolveLanguageTag(base)))
    }

    @OptIn(ExperimentalCoroutinesApi::class, ExperimentalMaterial3Api::class)
    override fun onCreate() {
        ProfileWebView.applySuffix(this)
        super.onCreate()
        // A sheet re-anchored mid-animation (a menu that became shorter than half the window) throws
        // AnchoredDraggableUninitializedException with this on; off, M3 places it a frame later (#2065).
        ComposeMaterial3Flags.isAnchoredDraggableComponentsStrictOffsetCheckEnabled = false
        appContext = applicationContext
        linkedForeground.install()
        breakReminderTimer.install()
        dailyLimitGuard.install()
        appLock.install()
        playlistDownloadFollower.install()
        accountSync.ifPresent(AccountSync::install)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            // Left by the InnerTube HTTP cache of older builds; nothing writes to it any more.
            cacheDir.resolve("innertube_http_cache").deleteRecursively()
        }

        DiscordPresenceRuntime.initialize(this, okHttpClient)

        val playerPreferences = PlayerPreferences(this)

        // Install crash handler for real-time monitoring
        FlowCrashHandler.install(this)
        registerActivityLifecycleCallbacks(ActivityCreationBreadcrumbs())
        heapSampler.install()
        YouTube.limitResponsesInFlight(InnerTubeBodyGate.permitsFor(deviceTier.isSmallHeap))
        YouTube.requestSigner = requestSigner.orElse(null)
        AccountStreams.source = accountAudio.orElse(null)
        if (deviceTier.isSmallHeap) YouTube.limitChannelBrowseChars(ChannelBrowseCache.SMALL_HEAP_MAX_CHARS)

        try {
            io.github.aedev.flow.utils.cipher.CipherDeobfuscator
                .initialize(this)
            Log.d(TAG, "CipherDeobfuscator initialized")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize CipherDeobfuscator", e)
        }

        PipePipeNsigDecoder.initialize(this)

        // Initialize notification channels
        NotificationHelper.createNotificationChannels(this)
        Log.d(TAG, "Notification channels created")

        /*
        try {
            // Initialize YoutubeDL
            com.yausername.youtubedl_android.YoutubeDL.getInstance().init(this)
            Log.d(TAG, "YoutubeDL initialized")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize YoutubeDL", e)
        }
         */

        PendingSlice.start(ProfileFiles.noBackupRoot(this), CoroutineScope(SupervisorJob() + Dispatchers.IO)) { file ->
            profileSlices.get().applyPending(file)
        }
        LinkedCatchUp.start(CoroutineScope(SupervisorJob() + Dispatchers.IO)) {
            PendingSlice.await()
            pendingWatchLater.apply()
            if (syncAtStart(linkedProfiles.get().catchingUp(), linkedSync.get().lastRunUnfinished())) linkedSync.get().syncNow()
        }
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            FlowNeuroEngine.getInstance(this@FlowApplication).apply {
                aiListMatcher = aiList::currentMatcher
                hidesMembersOnly = membersOnlyFilter::current
            }
            launch { profileWorkReconciler.reconcile() }
            launch { AutoBackupWorker.keepScheduled(this@FlowApplication) }
            launch { postSwitchWork.runIfSwitched() }
            BackgroundCheckScheduler.follow(this@FlowApplication, playerPreferences, subscriptionRepository.get().getAllSubscriptions())
        }
        SleepTimerManager.attachExitCallback {
            val logFailure = CoroutineExceptionHandler { _, e -> Log.e(TAG, "Close app did not finish", e) }
            CoroutineScope(SupervisorJob() + Dispatchers.Main + logFailure).launch { closeApp.get().run() }
        }

        val warmups = StartupWarmups(this) { repairSubscriptionAvatars(playerPreferences) }
        warmups.startWithFirstActivity()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            playerPreferences.proxyConfig
                .distinctUntilChanged()
                .flatMapLatest { config ->
                    if (config.watchesVpn()) {
                        vpnStateMonitor.vpnActive().map { vpnActive -> config to vpnActive }
                    } else {
                        flowOf(config to false)
                    }
                }.collectLatest { (proxyConfig, vpnActive) ->
                    applyProxyConfig(proxyConfig, vpnActive)
                    warmups.onProxyApplied()
                }
        }

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            playerPreferences.meteredWifiAsMobile.distinctUntilChanged().collect(NetworkState::setMeteredWifiIsMobile)
        }
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            playerPreferences.streamClient.distinctUntilChanged().collect(StreamClientChoice::set)
        }
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            playerPreferences.videoInstance.distinctUntilChanged().collect(InstanceStreams::set)
        }

        YouTube.onVisitorDataChanged = visitorIdentityStore::save
        WebPoTokenSession.bindIdentityStore(visitorIdentityStore)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                visitorIdentityStore.restore()?.let { restored ->
                    YouTube.visitorData = restored
                    Log.d(TAG, "visitorData restored")
                }
            } catch (e: Exception) {
                Log.w(TAG, "visitorData restore error: ${e.message}")
            }
            warmups.onIdentityRestored()
        }

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            AppLanguageManager.appliedLanguage.filterNotNull().collect { tag ->
                if (playerPreferences.appLanguage.first() != tag) playerPreferences.setAppLanguage(tag)
            }
        }

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            combine(
                AppLanguageManager.appliedLanguage.filterNotNull(),
                playerPreferences.contentLanguage,
                playerPreferences.trendingRegion,
            ) { appLanguage, contentLanguage, region ->
                contentYouTubeLocale(appLanguage, contentLanguage, region, AppLanguageManager.deviceLocale(this@FlowApplication))
            }.distinctUntilChanged().collectLatest { newLocale ->
                YouTube.locale = newLocale
                Log.d(TAG, "Dynamic YouTube Locale updated: gl=${newLocale.gl}, hl=${newLocale.hl}")
                homeFeedLanguageReset.onContentLanguage(newLocale.hl)
            }
        }
    }

    /** One channel page per subscription whose stored avatar cannot be shown. */
    private suspend fun repairSubscriptionAvatars(playerPreferences: PlayerPreferences) {
        try {
            val youtubeRepository = YouTubeRepository.getInstance(playerPreferences)
            val repaired =
                subscriptionRepository.get().repairVideoThumbnailSubscriptions { channelId ->
                    // Startup's own fetches hold the InnerTube connections for a while; nothing waits on this.
                    withTimeoutOrNull(20_000L) {
                        youtubeRepository.fetchChannelAvatarById(channelId)
                    }.orEmpty()
                }
            if (repaired > 0) {
                Log.i(TAG, "Repaired $repaired subscription thumbnails")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Subscription thumbnail repair failed: ${e.message}")
        }
    }

    private fun applyProxyConfig(
        config: io.github.aedev.flow.network.AppProxyConfig,
        vpnActive: Boolean,
    ) {
        AppProxyManager.update(config, vpnActive)
        YouTube.proxy = AppProxyManager.currentProxy()
        YouTube.proxyAuth = AppProxyManager.currentHttpProxyAuthorizationHeader()
    }

    override fun onTerminate() {
        DiscordPresenceRuntime.shutdown()
        super.onTerminate()
        // Clean up performance dispatcher resources
        PerformanceDispatcher.shutdown()
    }

    override fun onLowMemory() {
        super.onLowMemory()
        FlowCrashHandler.recordPhase("memory", "FlowApplication.onLowMemory")
        releaseVolatileMemory()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        FlowCrashHandler.recordPhase("memory", "FlowApplication.onTrimMemory level=$level")
        if (AppMemoryTrim.releasesRefetchableCaches(level)) {
            releaseRefetchableCaches()
        }
        if (AppMemoryTrim.releasesVolatileMemory(level)) {
            releaseVolatileMemory()
        }
        if (AppMemoryTrim.releasesChannelPages(level)) YouTube.trimMemory()
    }

    private fun releaseRefetchableCaches() {
        if (::youTubeRepository.isInitialized) {
            youTubeRepository.get().trimWatchCache(keepVideoId = GlobalPlayerState.currentVideo.value?.id)
        }
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { MusicCache.clearAll() }
    }

    private fun releaseVolatileMemory() {
        if (::playlistRepository.isInitialized) playlistRepository.trimMemory()
        if (::youTubeRepository.isInitialized) {
            val repository = youTubeRepository.get()
            repository.trimWatchCache(keepVideoId = GlobalPlayerState.currentVideo.value?.id)
            repository.trimMetadataCaches()
        }
    }
}
