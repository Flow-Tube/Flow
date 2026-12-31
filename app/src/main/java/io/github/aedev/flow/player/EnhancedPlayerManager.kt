package io.github.aedev.flow.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.SurfaceHolder
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.session.MediaSession
import dagger.hilt.android.EntryPointAccessors
import io.github.aedev.flow.data.local.DEFAULT_VIDEO_STABLE_VOLUME
import io.github.aedev.flow.data.local.MusicAudioQuality
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.SponsorBlockAction
import io.github.aedev.flow.data.localmedia.LocalMediaIds
import io.github.aedev.flow.data.model.SponsorBlockCategories
import io.github.aedev.flow.data.model.SponsorBlockSegment
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.repository.WatchRelatedPages
import io.github.aedev.flow.data.repository.YouTubeRepository
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.models.response.PlayerResponse
import io.github.aedev.flow.player.analytics.PlaybackAnalyticsLogger
import io.github.aedev.flow.player.analytics.RenderedFirstFrameListener
import io.github.aedev.flow.player.analytics.SphericalVideoListener
import io.github.aedev.flow.player.analytics.VideoStartupTrace
import io.github.aedev.flow.player.audio.AudioEffectsEntryPoint
import io.github.aedev.flow.player.audio.AudioFeaturesManager
import io.github.aedev.flow.player.audio.AudioSessionAnnouncer
import io.github.aedev.flow.player.audio.VideoMutePause
import io.github.aedev.flow.player.audio.VideoResumeRewind
import io.github.aedev.flow.player.audio.eq.EqualizerAudioProcessor
import io.github.aedev.flow.player.cache.DiskReadAhead
import io.github.aedev.flow.player.cache.PlayerCacheManager
import io.github.aedev.flow.player.config.PlayerConfig
import io.github.aedev.flow.player.config.VideoSizeCap
import io.github.aedev.flow.player.config.resetVideoSizeTo
import io.github.aedev.flow.player.error.PlayerDiagnostics
import io.github.aedev.flow.player.error.PlayerErrorHandler
import io.github.aedev.flow.player.error.ReloadBackoff
import io.github.aedev.flow.player.error.StreamDenialClassifier
import io.github.aedev.flow.player.error.awaitReloadTurn
import io.github.aedev.flow.player.factory.BandwidthSeedRecorder
import io.github.aedev.flow.player.factory.LoadControlFactory
import io.github.aedev.flow.player.factory.PlayerFactory
import io.github.aedev.flow.player.live.LiveEdgePolicy
import io.github.aedev.flow.player.live.LivePegPolicy
import io.github.aedev.flow.player.live.LiveSegmentSessions
import io.github.aedev.flow.player.live.LiveSessionLog
import io.github.aedev.flow.player.live.LiveTrafficMeter
import io.github.aedev.flow.player.media.MediaLoader
import io.github.aedev.flow.player.preload.GaplessPreloadController
import io.github.aedev.flow.player.preload.PreloadTarget
import io.github.aedev.flow.player.quality.AdaptiveLadder
import io.github.aedev.flow.player.quality.FrameRateLimit
import io.github.aedev.flow.player.quality.LiveQualityPick
import io.github.aedev.flow.player.quality.LiveQualitySelection
import io.github.aedev.flow.player.quality.PlayerViewport
import io.github.aedev.flow.player.quality.QualityManager
import io.github.aedev.flow.player.quality.SabrSessionQuality
import io.github.aedev.flow.player.quality.SabrStallWatcher
import io.github.aedev.flow.player.quality.VideoDecoderSupport
import io.github.aedev.flow.player.queue.QueuePage
import io.github.aedev.flow.player.queue.QueuePageLoader
import io.github.aedev.flow.player.queue.QueuePageSource
import io.github.aedev.flow.player.queue.QueueSourceSpec
import io.github.aedev.flow.player.recovery.ClearedMediaRecoveryState
import io.github.aedev.flow.player.recovery.StreamDenialReloader
import io.github.aedev.flow.player.renderer.SpeedHold
import io.github.aedev.flow.player.resolver.AdaptiveDashManifest
import io.github.aedev.flow.player.sabr.integration.SabrStreamInfo
import io.github.aedev.flow.player.service.BackgroundServiceManager
import io.github.aedev.flow.player.sponsorblock.SponsorBlockHandler
import io.github.aedev.flow.player.sponsorblock.SponsorBlockSkip
import io.github.aedev.flow.player.state.EnhancedPlayerState
import io.github.aedev.flow.player.state.PlaybackCompletion
import io.github.aedev.flow.player.state.QualityOption
import io.github.aedev.flow.player.state.SubtitleLoadFailure
import io.github.aedev.flow.player.state.queuePresence
import io.github.aedev.flow.player.stats.PlayerStatsReadings
import io.github.aedev.flow.player.stream.CaptionTrackResolver
import io.github.aedev.flow.player.stream.InnerTubeStreamBridge
import io.github.aedev.flow.player.stream.InnerTubeVideoMapper
import io.github.aedev.flow.player.stream.InnerTubeVideoStreamExtractor
import io.github.aedev.flow.player.stream.LiveSegmentPosition
import io.github.aedev.flow.player.stream.ResolvedCaption
import io.github.aedev.flow.player.stream.ResolvedStreamData
import io.github.aedev.flow.player.stream.ServicePlaybackStreamSelector
import io.github.aedev.flow.player.stream.StableVolumeVariants
import io.github.aedev.flow.player.stream.StallSnapshot
import io.github.aedev.flow.player.stream.StreamProcessor
import io.github.aedev.flow.player.stream.VideoAudioQuality
import io.github.aedev.flow.player.stream.VideoCodecUtils
import io.github.aedev.flow.player.stream.VideoStallLog
import io.github.aedev.flow.player.stream.instance.InstanceStreams
import io.github.aedev.flow.player.stream.model.AudioStream
import io.github.aedev.flow.player.stream.model.StreamType
import io.github.aedev.flow.player.stream.model.VideoStream
import io.github.aedev.flow.player.subtitle.SubtitleAutoPolicy
import io.github.aedev.flow.player.subtitle.SubtitleDelay
import io.github.aedev.flow.player.subtitle.SubtitleTracks
import io.github.aedev.flow.player.surface.SurfaceManager
import io.github.aedev.flow.player.surface.VideoSurfacePolicy
import io.github.aedev.flow.player.tracker.PlaybackTracker
import io.github.aedev.flow.utils.FlowCrashHandler
import io.github.aedev.flow.utils.NetworkConnectivityObserver
import io.github.aedev.flow.utils.NetworkState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

@UnstableApi
class EnhancedPlayerManager private constructor() {
    companion object {
        private const val TAG = PlayerConfig.TAG
        private const val SABR_QUALITY_KEY_PREFIX = "sabr:"
        private const val LIVE_QUALITY_KEY_PREFIX = "live:"
        private const val AUTO_NEXT_TAG = "FlowVideoAutoNext"

        // Deliberately the error handler's tag: these lines are what a user's diagnostics dump is read for.
        private const val DENIAL_TAG = "PlayerErrorHandler"
        private const val DENIAL_RELOAD_TIMEOUT_MS = 25_000L

        @Volatile
        private var instance: EnhancedPlayerManager? = null

        fun getInstance(): EnhancedPlayerManager =
            instance ?: synchronized(this) {
                instance ?: EnhancedPlayerManager().also { instance = it }
            }
    }

    // Core player components
    private var player: ExoPlayer? = null
    private var trackSelector: DefaultTrackSelector? = null
    private var bandwidthMeter: DefaultBandwidthMeter? = null
    private var bandwidthSeedRecorder: BandwidthSeedRecorder? = null
    private var viewportJob: Job? = null
    private var softwareAv1Job: Job? = null
    private var analyticsLogger: PlaybackAnalyticsLogger? = null
    private var videoEqualizer: EqualizerAudioProcessor? = null
    private var eqObserver: Job? = null
    private var audioEffects: AudioEffectsEntryPoint? = null
    private var audioSessionAnnouncer: AudioSessionAnnouncer? = null

    // State management
    private val _playerState = MutableStateFlow(EnhancedPlayerState())
    val playerState: StateFlow<EnhancedPlayerState> = _playerState.asStateFlow()
    val hasQueue: Flow<Boolean> = playerState.queuePresence()

    // Stream data
    private var currentVideoId: String? = null
    private var availableVideoStreams: List<VideoStream> = emptyList()
    private var availableAudioStreams: List<AudioStream> = emptyList()

    // processAudioStreams keeps one stream per track, usually Opus; DLNA casting and decoder recovery need the other formats.
    private var castAudioStreams: List<AudioStream> = emptyList()
    private val subtitleTracks = SubtitleTracks()
    private val subtitleDelay = SubtitleDelay()
    private val speedHold = SpeedHold()
    private var subtitleDelayVideoId: String? = null
    private val _subtitleLoadFailedEvent = MutableSharedFlow<SubtitleLoadFailure>(extraBufferCapacity = 1)
    private var currentVideoStream: VideoStream? = null
    private var currentAudioStream: AudioStream? = null
        set(value) {
            field = value
            _playerState.value =
                _playerState.value.copy(isStableVolumeAvailable = StableVolumeVariants.isAvailable(innerTubeAudioFormats, value))
            // YouTube lists captions per audio track, so a dub can bring its own list and default.
            if (subtitleTracks.setAudioTrack(value?.audioTrackId)) {
                publishSubtitles()
                applySubtitleTrackSelection()
            }
        }
    private var innerTubeVideoFormats: List<PlayerResponse.StreamingData.Format> = emptyList()
    private var innerTubeAudioFormats: List<PlayerResponse.StreamingData.Format> = emptyList()

    // Duration and manifest info
    private var currentDurationSeconds: Long = -1
    private var currentDashManifestUrl: String? = null
    private var currentHlsUrl: String? = null
    private var currentIsLiveStream = false
    private var scrubPreviewing = false
    private var liveQualityHeights: List<Int> = emptyList()
    private var liveIsPortrait = false
    private var liveQualityPick: LiveQualityPick? = null
    private var videoSizeCap = VideoSizeCap.UHD

    private var pendingLiveQualityHeight: Int = 0

    /**
     * The codec the user asked for, kept for the live path.
     *
     * A VOD picks its codec when the stream is chosen, so [QualityManager] carries the preference
     * there. A livestream has no such step — the manifest is handed to the player whole — so the
     * only lever is the track selector's codec order, and it has to be re-applied on every live
     * quality change because each one rebuilds the selector parameters (#727).
     */
    private var preferredVideoCodecKey: String = "auto"
    private var lastLiveEdgeRecoveryMs = 0L
    private var preLivePlaybackSpeed: Float? = null
    private var pendingLiveDisplaySeekPositionMs: Long? = null
    private var pendingLiveDisplaySeekAtMs: Long = 0L
    private var pendingInitialLiveEdgeSeek = false
    private val liveSessionLog = LiveSessionLog(LiveTrafficMeter::snapshot)
    private val videoStallLog = VideoStallLog(::stallSnapshot)
    private var livePegRule: LivePegPolicy.Rule? = null
    private var liveHasPlayed = false
    private var liveRebuffering = false

    private var currentSabrInfo: SabrStreamInfo? = null
    private var sabrPreferred = false

    private val audioOnlyMode = AudioOnlyMode()
    private val _soundOnlyHeld = MutableStateFlow(false)

    /** The viewer's sound-only choice; a screen created over a held player reads it to show the same. */
    val soundOnlyHeld: StateFlow<Boolean> = _soundOnlyHeld.asStateFlow()
    private var currentLocalFilePath: String? = null
    private val clearedMediaRecoveryState = ClearedMediaRecoveryState()
    private var pendingSurfaceFirstFrameStartedAtMs = 0L
    private var surfaceFirstFrameWatchdog: Job? = null

    // Queue management
    private val queue = PlaybackQueueController()
    private val abandonedSkips = AbandonedVideoSkips()
    private var manualLoopEnabled: Boolean = false
    private var globalLoopEnabled: Boolean = false

    @Volatile private var autoplayEnabled: Boolean = true
    private var stableVolume = DEFAULT_VIDEO_STABLE_VOLUME
    private var videoAudioQuality = MusicAudioQuality.HIGH

    @Volatile private var queueAutoplayEnabled: Boolean = true
    private var autoplayCandidates: List<Video> = emptyList()
    private var autoplaySourceVideoId: String? = null

    @Volatile private var relatedCandidatesSnapshot = RelatedCandidatesSnapshot()
    private var autoplayJob: Job? = null

    @Volatile private var autoplayCountdownSeconds: Int = 0

    // Application context
    private var appContext: Context? = null

    /** Set by the DI graph; null until then, when queue advance streams as before. */
    @Volatile
    var localCopySource: LocalCopySource? = null
    var localCaptionSource: LocalCaptionSource? = null

    /** Set by the DI graph; null until then, when autoplay hides nothing as before. */
    @Volatile
    var feedExclusionsSource: FeedExclusionsSource? = null

    @Volatile
    var watchedSuggestionsSource: WatchedSuggestionsSource? = null

    /** Set by the DI graph; null until then, when a background handoff starts from the beginning as before. */
    @Volatile
    var resumePositionSource: ResumePositionSource? = null

    /** Set by the DI graph; null until then, when only the player screen saves where a video stops. */
    var videoPlaceListener: VideoPlaceListener? = null

    // Coroutine scope
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val sabrStall = SabrStallWatcher(scope)
    private val buildScope = PlayerBuildScope(scope)

    private val queuePages = QueuePageLoader(scope, ::onQueuePage)

    /** A skip or auto-advance that reached the end of what had loaded, waiting for the next page. */
    private var advanceAfterPage: (() -> Unit)? = null

    private val autoplayCountdownController =
        AutoplayCountdownController(
            scope = scope,
            onElapsed = { performAutoAdvance() },
            log = { autoNextLog(it) },
        )
    val autoplayCountdown: StateFlow<AutoplayCountdownState> = autoplayCountdownController.state

    private val preload =
        GaplessPreloadController(
            scope = scope,
            player = { player },
            context = { appContext },
            currentVideoId = { currentVideoId },
            nextTarget = { nextPreloadTarget() },
            isLooping = { _playerState.value.isLooping },
            isLiveStream = { currentIsLiveStream },
            playsSabrSession = ::isSabrSessionOnly,
            resolveStreams = { video, ctx -> resolveStreamsForVideo(video, ctx) },
            hasLocalCopy = { video -> localCopySource?.localCopyPath(video.id) != null },
            isForegroundVideo = { !audioOnlyMode.isActive },
            isDataSaverOn = NetworkState::isDataSaverOn,
            nextVideoPreload = { ctx -> playerFactory.nextVideoPreloadConfiguration(ctx) },
            buildMediaSource = { resolved, ctx ->
                val videoStreams = StreamProcessor.processVideoStreams(resolved.videoStreams)
                mediaLoader?.buildPreloadMediaSource(
                    context = ctx,
                    videoStream = resolved.videoStream,
                    audioStream = resolved.audioStream,
                    availableVideoStreams = videoStreams,
                    dashManifestUrl = resolved.dashManifestUrl,
                    durationSeconds = resolved.durationSeconds,
                    captions = StreamProcessor.processCaptions(resolved.subtitles),
                    mediaId = resolved.enrichedVideo.id,
                    mediaMetadata =
                        resolved.enrichedVideo
                            .toVideoSessionMetadata()
                            .toMedia3Metadata(),
                    adaptiveLadder =
                        AdaptiveLadder.forPreload(
                            resolved.videoStream,
                            autoLadderStreams(videoStreams),
                            resolved.preferredCodec,
                        ),
                )
            },
            log = { autoNextLog(it) },
        )

    private val denialReloads =
        StreamDenialReloader(
            scope = scope,
            currentVideoId = { currentVideoId },
            positionMs = { player?.currentPosition ?: 0L },
            playDownload = ::playDownloadAfterDenial,
            extract = { videoId ->
                InnerTubeVideoStreamExtractor.forgetReusable(videoId)
                InstanceStreams.onStreamsRefused(videoId)
                withTimeoutOrNull(DENIAL_RELOAD_TIMEOUT_MS) { InnerTubeVideoStreamExtractor.extract(videoId) }
            },
            prepare = { videoId, extraction, startPositionMs ->
                val resume = player?.playWhenReady ?: true
                prepareExtractedStreams(videoId, extraction, startPositionMs, keepAudioOnly = audioOnlyMode.isActive)
                    .also { prepared -> if (prepared && resume) play() }
            },
            evictCache = { clearCacheForCurrentVideo() },
            abandon = ::abandonDeniedVideo,
            log = { message ->
                Log.w(DENIAL_TAG, message)
                PlayerDiagnostics.logWarning(DENIAL_TAG, message)
            },
        )
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingReloadJob: Job? = null
    private val reloadBackoff = ReloadBackoff()
    private var advanceWakeLock: PowerManager.WakeLock? = null

    private fun isOnMainThread(): Boolean = Looper.myLooper() == Looper.getMainLooper()

    private fun isDisplayInteractive(): Boolean =
        appContext?.let { context ->
            runCatching {
                val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
                pm.isInteractive
            }.getOrDefault(true)
        } ?: true

    private fun acquireAdvanceWakeLock() {
        val ctx = appContext ?: return
        try {
            if (advanceWakeLock == null) {
                val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
                advanceWakeLock =
                    pm
                        .newWakeLock(
                            PowerManager.PARTIAL_WAKE_LOCK,
                            "Flow:AutoAdvanceWakeLock",
                        ).apply { setReferenceCounted(false) }
            }
            if (advanceWakeLock?.isHeld != true) {
                advanceWakeLock?.acquire(60_000L)
                Log.d(TAG, "Advance wake lock acquired")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to acquire advance wake lock", e)
        }
    }

    private fun releaseAdvanceWakeLock() {
        try {
            if (advanceWakeLock?.isHeld == true) {
                advanceWakeLock?.release()
                Log.d(TAG, "Advance wake lock released")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to release advance wake lock", e)
        }
    }

    private fun playerStateName(state: Int?): String =
        when (state) {
            Player.STATE_IDLE -> "IDLE"
            Player.STATE_BUFFERING -> "BUFFERING"
            Player.STATE_READY -> "READY"
            Player.STATE_ENDED -> "ENDED"
            null -> "NO_PLAYER"
            else -> "UNKNOWN($state)"
        }

    private fun autoNextSnapshot(): String {
        if (!isOnMainThread()) {
            val nextTarget = runCatching { nextPreloadTarget()?.video?.id }.getOrNull()
            return "thread=${Thread.currentThread().name} main=false playerSnapshot=skipped " +
                "stateVideo=${_playerState.value.currentVideoId} managerVideo=$currentVideoId " +
                "queue=${queue.currentIndex}/${queue.size} hasNext=${hasNext()} " +
                "autoplay=$autoplayEnabled candidates=${autoplayCandidates.size} target=$nextTarget " +
                preload.diagnostics
        }
        val p = player
        val nextTarget = runCatching { nextPreloadTarget()?.video?.id }.getOrNull()
        return "video=$currentVideoId exo=${playerStateName(p?.playbackState)} " +
            "pwr=${p?.playWhenReady} playing=${p?.isPlaying} " +
            "pos=${p?.currentPosition}/${p?.duration} idx=${p?.currentMediaItemIndex} count=${p?.mediaItemCount} " +
            "queue=${queue.currentIndex}/${queue.size} hasNext=${hasNext()} " +
            "autoplay=$autoplayEnabled candidates=${autoplayCandidates.size} target=$nextTarget " +
            "${preload.diagnostics} " +
            "audioOnly=${audioOnlyMode.isActive} tracksDisabled=${audioOnlyMode.tracksDisabled} " +
            "surface=$isSurfaceReady live=$currentIsLiveStream"
    }

    private fun autoNextLog(message: String) {
        val full = "$message | ${autoNextSnapshot()}"
        Log.w(AUTO_NEXT_TAG, full)
        PlayerDiagnostics.logWarning(AUTO_NEXT_TAG, full)
    }

    @Volatile private var videoMediaSession: MediaSession? = null
    private var videoSessionButtonsJob: Job? = null

    /** The media card's seek step while its rewind and forward buttons show; null keeps ExoPlayer's own. */
    @Volatile private var sessionSeekStepMs: Long? = null

    fun getVideoMediaSession(): MediaSession? = videoMediaSession

    private fun initializeVideoMediaSession(context: Context) {
        if (videoMediaSession != null) return
        val realPlayer = player ?: return
        try {
            val appCtx = context.applicationContext
            val launchIntent =
                appCtx.packageManager
                    .getLaunchIntentForPackage(appCtx.packageName)
                    ?.apply {
                        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        putExtra("open_video_player", true)
                    }
            val sessionActivity =
                launchIntent?.let {
                    PendingIntent.getActivity(
                        appCtx,
                        1002,
                        it,
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                }

            val sessionPlayer =
                object : ForwardingPlayer(realPlayer) {
                    override fun getMediaMetadata(): MediaMetadata {
                        val v = GlobalPlayerState.currentVideo.value ?: return super.getMediaMetadata()
                        return v.toVideoSessionMetadata().toMedia3Metadata()
                    }

                    override fun getAvailableCommands(): Player.Commands =
                        super
                            .getAvailableCommands()
                            .buildUpon()
                            .add(Player.COMMAND_SEEK_TO_NEXT)
                            .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                            .build()

                    override fun isCommandAvailable(command: Int): Boolean = availableCommands.contains(command)

                    // The notification's seek bar lands here, not in the manager's own seekTo.
                    override fun seekTo(positionMs: Long) {
                        if (currentIsLiveStream || !skipSegmentAt(positionMs)) super.seekTo(positionMs)
                    }

                    override fun getSeekBackIncrement(): Long = sessionSeekStepMs ?: super.getSeekBackIncrement()

                    override fun getSeekForwardIncrement(): Long = sessionSeekStepMs ?: super.getSeekForwardIncrement()

                    override fun seekBack() {
                        seekTo(VideoSessionControls.seekTarget(currentPosition, -seekBackIncrement, sessionDuration()))
                    }

                    override fun seekForward() {
                        seekTo(VideoSessionControls.seekTarget(currentPosition, seekForwardIncrement, sessionDuration()))
                    }

                    private fun sessionDuration(): Long = duration.takeIf { it != C.TIME_UNSET } ?: -1L

                    override fun seekToNext() {
                        autoNextLog("MediaSession seekToNext")
                        this@EnhancedPlayerManager.skipToNextFromSession()
                    }

                    override fun seekToNextMediaItem() {
                        autoNextLog("MediaSession seekToNextMediaItem")
                        this@EnhancedPlayerManager.skipToNextFromSession()
                    }

                    override fun seekToPrevious() {
                        this@EnhancedPlayerManager.playPrevious()
                    }

                    override fun seekToPreviousMediaItem() {
                        this@EnhancedPlayerManager.playPrevious()
                    }

                    override fun hasNextMediaItem(): Boolean = this@EnhancedPlayerManager.hasNextForSession()

                    override fun hasPreviousMediaItem(): Boolean = this@EnhancedPlayerManager.hasPrevious()
                }

            val controls =
                VideoSessionButtons(
                    context = appCtx,
                    currentState = { _playerState.value.toVideoSessionState() },
                    onLoop = { target ->
                        toggleLoop(target.videoLoop)
                        if (queue.loopEnabled != target.queueLoop) toggleQueueLoop(target.queueLoop)
                    },
                    onShuffle = ::toggleQueueShuffle,
                    onClose = { PlaybackShutdown.closeVideo() },
                    onMediaKey = ::handOffMediaKeyToMusic,
                )
            val builder =
                MediaSession
                    .Builder(appCtx, sessionPlayer)
                    .setId("flow_video_session")
                    .setBitmapLoader(sessionArtworkBitmapLoader(appCtx))
                    .setCallback(controls.callback)
            if (sessionActivity != null) builder.setSessionActivity(sessionActivity)
            videoMediaSession = builder.build()
            val prefs = PlayerPreferences(appCtx)
            videoSessionButtonsJob =
                scope.launch {
                    combine(
                        _playerState.map { it.toVideoSessionState() }.distinctUntilChanged(),
                        prefs.notificationSeekButtons,
                        prefs.doubleTapSeekSeconds,
                        prefs.videoNotificationButtons,
                    ) { state, seekButtons, doubleTapSeconds, extras ->
                        state.copy(
                            seekStepSeconds = VideoSessionControls.seekStepSeconds(seekButtons, doubleTapSeconds),
                            extras = extras,
                        )
                    }.distinctUntilChanged()
                        .collect { state ->
                            sessionSeekStepMs = state.seekStepSeconds?.let { it * 1_000L }
                            videoMediaSession?.setMediaButtonPreferences(controls.buttons(state))
                        }
                }
            Log.d(TAG, "Video MediaSession created")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create video MediaSession", e)
        }
    }

    /** A media key Android gave the video session while music is the one in use goes to music instead. */
    private fun handOffMediaKeyToMusic(key: KeyEvent): Boolean {
        val action = mediaKeyAction(key.keyCode) ?: return false
        val loaded = (player?.mediaItemCount ?: 0) > 0
        val video = SessionLoad(hasMedia = loaded, wantsToPlay = loaded && player?.playWhenReady == true)
        val music =
            SessionLoad(
                hasMedia = EnhancedMusicPlayerManager.currentTrack.value != null,
                wantsToPlay = EnhancedMusicPlayerManager.playerState.value.playWhenReady,
            )
        if (!keyBelongsToOther(receiver = video, other = music)) return false
        if (key.action == KeyEvent.ACTION_DOWN && key.repeatCount == 0) {
            autoNextLog("media key ${KeyEvent.keyCodeToString(key.keyCode)} handed to music")
            when (action) {
                MediaKeyAction.PLAY -> EnhancedMusicPlayerManager.play()
                MediaKeyAction.PAUSE -> EnhancedMusicPlayerManager.pause()
                MediaKeyAction.PLAY_PAUSE -> EnhancedMusicPlayerManager.togglePlayPause()
                MediaKeyAction.NEXT -> EnhancedMusicPlayerManager.playNext()
                MediaKeyAction.PREVIOUS -> EnhancedMusicPlayerManager.playPrevious()
            }
        }
        return true
    }

    private fun releaseVideoMediaSession() {
        videoSessionButtonsJob?.cancel()
        videoSessionButtonsJob = null
        try {
            videoMediaSession?.release()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to release video MediaSession", e)
        }
        videoMediaSession = null
    }

    private fun EnhancedPlayerState.toVideoSessionState() =
        VideoSessionControls.State(
            videoLooping = isLooping,
            queueLooping = isQueueLooping,
            queueShuffled = isQueueShuffled,
            queueSize = queueSize,
        )

    /**
     * Set to true while PlaybackRefocusEffect is recovering from a screen-off/on cycle.
     * Prevents onPlaybackStateChanged(STATE_ENDED) from skipping to the next video or
     * seeking to 0 during the transient states that ExoPlayer goes through during recovery.
     */
    @Volatile private var isRecoveringFromBackground = false

    /** Call at the start of a screen-off recovery sequence (before prepare()). */
    fun beginBackgroundRecovery() {
        isRecoveringFromBackground = true
    }

    /** Call after the recovery sequence completes or is abandoned. */
    fun endBackgroundRecovery() {
        isRecoveringFromBackground = false
    }

    // Modular components
    private val playerFactory = PlayerFactory()
    private val backgroundServiceManager = BackgroundServiceManager()
    private var cacheManager: PlayerCacheManager? = null
    private var diskReadAhead: DiskReadAhead? = null
    private var qualityManager: QualityManager? = null
    private var surfaceManager: SurfaceManager? = null

    // What the player view on screen actually inflated; the TV interface picks a SurfaceView on any version.
    @Volatile
    private var videoOutputIsSurfaceView = VideoSurfacePolicy.usesSurfaceView(Build.VERSION.SDK_INT)
    private var sponsorBlockHandler: SponsorBlockHandler? = null
    private var playbackTracker: PlaybackTracker? = null
    private var errorHandler: PlayerErrorHandler? = null

    private val _playbackAbandonedEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val playbackAbandonedEvent: SharedFlow<Unit> = _playbackAbandonedEvent.asSharedFlow()

    private val _serversUnreachableEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** The player gave up because no server holding the video answered. */
    val serversUnreachableEvent: SharedFlow<Unit> = _serversUnreachableEvent.asSharedFlow()

    private val _decoderFailureEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val decoderFailureEvent: SharedFlow<Unit> = _decoderFailureEvent.asSharedFlow()

    /** Emitted after every seek, however it was asked for, so other devices hear the new position at once. */
    private val _seekEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val seekEvent: SharedFlow<Unit> = _seekEvent.asSharedFlow()

    /** Emitted when the next video starts by itself, from a queue or from related autoplay, never on a tap. */
    private val _autoAdvanceEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val autoAdvanceEvent: SharedFlow<Unit> = _autoAdvanceEvent.asSharedFlow()

    private val selfStarted = SelfStartedVideo()

    /** Whether the player started [videoId] with nobody asking for it; see [SelfStartedVideo]. */
    fun startedByItself(videoId: String): Boolean = selfStarted.startedByItself(videoId)

    /** Emitted when a video plays to its end, before looping or autoplay replaces it. */
    private val _playbackCompletedEvent = MutableSharedFlow<PlaybackCompletion>(extraBufferCapacity = 4)
    val playbackCompletedEvent: SharedFlow<PlaybackCompletion> = _playbackCompletedEvent.asSharedFlow()

    private var audioFeaturesManager: AudioFeaturesManager? = null
    private var mediaLoader: MediaLoader? = null

    // Public Queue State
    val queueVideos: StateFlow<List<Video>> = queue.videos
    val currentQueueIndexState: StateFlow<Int> = queue.currentIndexState

    private val _firstFrameVideoId = MutableStateFlow<String?>(null)

    /** The video whose picture is on the surface, set by its first rendered frame. */
    val firstFrameVideoId: StateFlow<String?> = _firstFrameVideoId.asStateFlow()

    // Public surface ready state
    val isSurfaceReady: Boolean
        get() = surfaceManager?.isSurfaceReady ?: false

    // ===== Initialization =====

    fun initialize(context: Context) {
        appContext = context.applicationContext

        if (player == null) {
            val built = buildScope.open()
            initializeComponents(context)
            initializePlayer(context)
            setupPlayerListener()
            startPlaybackTracker()
            observePreferences(context, built)
            initializeVideoMediaSession(context)
            Log.d(TAG, "Player initialized")
        }
    }

    /**
     * Cold-start entry point: does the disk-bound preparation off the main thread, then finishes
     * construction on it.
     *
     * [initialize] must run on the main thread because ExoPlayer binds to the calling Looper, but
     * the expensive part is not the object graph — it is the DataStore reads and the SimpleCache
     * index scan underneath it. Preloading those leaves the main thread paying only for
     * construction. [appContext] is assigned up front so a playback request arriving mid-flight
     * can still fall back to a synchronous [initialize].
     */
    suspend fun initializeAsync(context: Context) {
        if (player != null) return
        val applicationContext = context.applicationContext
        appContext = applicationContext
        // Off the startup path: the decoder lists only matter once Auto picks a rung.
        scope.launch(Dispatchers.IO) { VideoDecoderSupport.prewarm(applicationContext) }
        withContext(Dispatchers.IO) {
            playerFactory.preloadPreferences(applicationContext)
            VideoDecoderSupport.softwareAv1 = PlayerPreferences(applicationContext).softwareAv1.first()
            PlayerCacheManager.preload(applicationContext)
        }
        withContext(Dispatchers.Main) { initialize(applicationContext) }
    }

    private fun initializeComponents(context: Context) {
        // Initialize cache manager
        cacheManager = PlayerCacheManager(context) { currentVideoId }.also { it.initialize() }

        // Initialize surface manager
        surfaceManager = SurfaceManager()

        // Initialize sponsor block handler
        sponsorBlockHandler = SponsorBlockHandler(scope)

        // Initialize audio features manager
        audioFeaturesManager = AudioFeaturesManager(scope, _playerState)

        // Initialize bandwidth meter and track selector via factory
        bandwidthMeter =
            playerFactory.createBandwidthMeter(context).also { bandwidthSeedRecorder = BandwidthSeedRecorder(context, scope, it) }
        videoSizeCap = VideoSizeCap.forDevice(context)
        trackSelector = playerFactory.createTrackSelector(context, videoSizeCap)
        VideoDecoderSupport.attach(context)
        softwareAv1Job =
            PlayerPreferences(context)
                .softwareAv1
                .onEach { VideoDecoderSupport.softwareAv1 = it }
                .launchIn(scope)
        viewportJob =
            combine(
                GlobalPlayerState.miniPlayerExpansionState,
                GlobalPlayerState.isInPipMode,
                PlayerPreferences(context).lowerQualityWhenSmall,
                PlayerViewport::isSmall,
            ).distinctUntilChanged()
                .onEach(PlayerViewport::apply)
                .launchIn(scope)

        // Initialize media loader
        mediaLoader =
            MediaLoader(context.applicationContext, _playerState, cacheManager, surfaceManager).also { loader ->
                loader.onSabrFallbackNeeded = {
                    scope.launch {
                        Log.w(TAG, "SABR fallback triggered — requesting full re-extraction")
                        // Before the stop, so the reload resumes where the session got to.
                        onStreamsDenied()
                        currentSabrInfo = null
                        loader.releaseSabr()
                        player?.stop()
                        player?.clearMediaItems()
                    }
                }
                loader.onSubtitleLoadFailed = { index, label, status ->
                    val failed = subtitleTracks.captions.getOrNull(index)
                    scope.launch {
                        _subtitleLoadFailedEvent.emit(
                            SubtitleLoadFailure(
                                index = index,
                                label = label,
                                language = failed?.languageTag,
                                isTranslated = failed?.isTranslated == true,
                                httpStatus = status,
                            ),
                        )
                    }
                }
            }

        // Initialize quality manager
        qualityManager =
            QualityManager(
                bandwidthMeter = bandwidthMeter,
                trackSelector = trackSelector,
                videoSizeCap = videoSizeCap,
                stateFlow = _playerState,
                onQualitySwitch = { stream, position ->
                    currentVideoStream = stream
                    loadMediaInternal(stream, currentAudioStream, position)
                },
            )

        // Initialize error handler
        errorHandler =
            PlayerErrorHandler(
                appContext = context.applicationContext,
                stateFlow = _playerState,
                onReloadStream = { position, reason -> reloadCurrentStream(position, reason) },
                onQualityDowngrade = { attemptQualityDowngrade() },
                onPlaybackShutdown = { onPlaybackShutdown() },
                isPlayingDeviceFile = { currentLocalFilePath != null },
                isOnline = { NetworkState.isOnline(context.applicationContext) },
                onStreamExpired = { onStreamsDenied() },
                onPlaybackAbandoned = { if (!skipAbandonedVideo()) scope.launch { _playbackAbandonedEvent.emit(Unit) } },
                onServersUnreachable = { if (!skipAbandonedVideo()) scope.launch { _serversUnreachableEvent.emit(Unit) } },
                onDecoderGaveUp = { scope.launch { _decoderFailureEvent.emit(Unit) } },
                rememberPlaybackForRecovery = { player?.let { captureClearedMediaRecovery(it, restoresOnForeground = false) } },
                onGatedCodecFallback = { position -> qualityManager?.fallbackToAlternateCodec(position) ?: false },
                getFailedStreamUrls = {
                    qualityManager?.let { qm ->
                        (availableVideoStreams.map { it.content } + castAudioStreams.map { it.content })
                            .filter { qm.hasStreamFailed(it) }
                            .toSet()
                    } ?: emptySet()
                },
                markStreamFailed = { url -> qualityManager?.markStreamFailed(url) },
                getStreamErrorCount = { qualityManager?.streamErrorCount ?: 0 },
                isAdaptiveQualityEnabled = { qualityManager?.isAdaptiveQualityEnabled ?: true },
                getManualQualityHeight = { qualityManager?.manualQualityHeight },
                getCurrentVideoStream = { currentVideoStream },
                getCurrentAudioStream = { currentAudioStream },
                getAllAudioStreams = { castAudioStreams },
                setCurrentAudioStream = { audio ->
                    currentAudioStream = audio
                    audioFeaturesManager?.onAudioStreamChanged(currentVideoId, audio)
                    _playerState.value =
                        _playerState.value.copy(
                            currentAudioTrack = StreamProcessor.indexOfAudioTrack(availableAudioStreams, audio),
                        )
                },
                setRecoveryState = { errorHandler?.setRecovery() },
                reloadPlaybackManager = { reloadPlaybackManager() },
            )

        // Initialize playback tracker
        playbackTracker =
            PlaybackTracker(
                scope = scope,
                stateFlow = _playerState,
                // skipToSegmentEnd, not a raw seek: a CLOSEST_SYNC seek lands on the keyframe before a
                // short segment, which re-arms the skip and loops the outro forever (#814).
                onSponsorBlockTick = { pos ->
                    sponsorBlockHandler?.checkForSkip(pos)?.let { skipToSegmentEnd(it) }
                },
                onBufferingDetected = {
                    qualityManager?.let { qm ->
                        qm.incrementBufferingCount()
                        if (qm.hasReachedBufferingThreshold()) {
                            qm.checkAdaptiveQualityDowngrade(forceCheck = true, player?.currentPosition ?: 0L)
                            qm.resetBufferingCount()
                        }
                    }
                },
                onSmoothPlayback = { qualityManager?.resetBufferingCount() },
                onBandwidthCheckNeeded = {
                    qualityManager?.let { qm ->
                        if (qm.shouldCheckBandwidth()) {
                            qm.updateBandwidthCheckTime()
                            val position = player?.currentPosition ?: 0L
                            qm.checkAdaptiveQualityDowngrade(forceCheck = false, position)
                            qm.checkAdaptiveQualityUpgrade(position)
                        }
                    }
                },
                onAutoSave = { reportPlace { id, position, duration -> onPlayedOn(id, position, duration) } },
                onLivePlaybackTick = { exoPlayer ->
                    mediaLoader?.getActiveSabrOrchestrator()?.updatePlayhead(exoPlayer.currentPosition)
                    updateLiveEdgeState(exoPlayer)
                    val liveWindowMs = exoPlayer.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0L) ?: 0L
                    liveSessionLog.tick(liveWindowMs, LiveEdgePolicy.behindLiveMs(liveWindowMs, exoPlayer.currentPosition))
                    if (currentIsLiveStream &&
                        _playerState.value.playbackSpeed > 1.0f &&
                        isPlayerAtLiveEdge(exoPlayer)
                    ) {
                        setPlaybackSpeed(1.0f)
                    }
                },
            )
    }

    private fun initializePlayer(context: Context) {
        val effects =
            audioEffects ?: EntryPointAccessors
                .fromApplication(context.applicationContext, AudioEffectsEntryPoint::class.java)
                .also { audioEffects = it }
        val loadControl = playerFactory.createLoadControl(context)
        // Fresh processor per player instance — a sink must never share one with a live player.
        val equalizer =
            EqualizerAudioProcessor().also {
                it.setSpec(effects.equalizerRepository().processingSpec.value)
            }
        videoEqualizer = equalizer
        if (eqObserver == null) {
            eqObserver =
                scope.launch {
                    effects.equalizerRepository().processingSpec.collect { spec -> videoEqualizer?.setSpec(spec) }
                }
        }
        val renderersFactory = playerFactory.createRenderersFactory(context, arrayOf(equalizer), subtitleDelay, speedHold)

        player =
            playerFactory.createPlayer(
                context = context,
                trackSelector = trackSelector!!,
                loadControl = loadControl,
                renderersFactory = renderersFactory,
                bandwidthMeter = bandwidthMeter!!,
                dataSourceFactory = cacheManager?.getDataSourceFactory(),
            )
        analyticsLogger = PlaybackAnalyticsLogger(TAG) { currentVideoId }.also { player?.addAnalyticsListener(it) }
        diskReadAhead =
            player?.let { built ->
                cacheManager?.let { cache ->
                    DiskReadAhead(context.applicationContext, built, cache, PlayerPreferences(context), scope)
                        .also(built::addAnalyticsListener)
                }
            }
        player?.addAnalyticsListener(
            RenderedFirstFrameListener(currentVideoId = { currentVideoId }) { videoId ->
                _firstFrameVideoId.value = videoId
                VideoStartupTrace.onFirstFrame(videoId)
            },
        )
        player?.addAnalyticsListener(
            SphericalVideoListener { spherical ->
                if (_playerState.value.isSphericalVideo != spherical) {
                    _playerState.value = _playerState.value.copy(isSphericalVideo = spherical)
                }
            },
        )
        player?.let { built ->
            audioSessionAnnouncer =
                AudioSessionAnnouncer(effects.audioSessionRegistry(), AudioEffect.CONTENT_TYPE_MOVIE) {
                    audioFeaturesManager?.onAudioSessionChanged()
                }.also { it.attach(built) }
        }

        audioFeaturesManager?.setPlayer(player!!)

        // Apply initial loop preference + restore remembered playback speed
        scope.launch {
            val prefs = PlayerPreferences(context)
            val loopEnabled = prefs.videoLoopEnabled.first()
            player?.repeatMode = if (loopEnabled) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
            if (prefs.rememberPlaybackSpeed.first()) {
                val savedSpeed = prefs.playbackSpeed.first()
                if (savedSpeed != 1.0f) setPlaybackSpeed(savedSpeed)
            }
        }

        surfaceManager?.reattachSurfaceIfValid(player)
    }

    fun setVolumeBoost(volume: Float) {
        audioFeaturesManager?.setVolumeBoost(player, volume)
    }

    /** YouTube's loudness for [videoId] played from [audio]. */
    fun setLoudness(
        videoId: String,
        audioConfig: PlayerResponse.PlayerConfig.AudioConfig?,
        audio: AudioStream?,
    ) {
        audioFeaturesManager?.setLoudness(videoId, audioConfig, audio)
    }

    /** The gain saved with [videoId]'s download, for its offline copy. */
    fun setStoredLoudness(
        videoId: String,
        gainDb: Float?,
    ) {
        audioFeaturesManager?.setStoredLoudness(videoId, gainDb)
    }

    private fun observePreferences(
        context: Context,
        built: CoroutineScope,
    ) {
        audioFeaturesManager?.observeSkipSilencePreference(context, built)
        audioFeaturesManager?.observeVolumeNormalizationPreference(context, built)

        val prefs = PlayerPreferences(context)
        built.launch { prefs.videoStableVolume.collect(::applyStableVolume) }
        built.launch { prefs.videoAudioQuality.collect(::applyVideoAudioQuality) }
        player?.let {
            val rewind = VideoResumeRewind.attach(it, prefs.resumeRewindSeconds, prefs.resumeRewindMinPauseSeconds, built)
            VideoMutePause.attach(it, prefs.pauseVideoWhenMuted, built, onPausedForMute = rewind::forget)
        }
        built.launch {
            prefs.sponsorBlockEnabled.collect { isEnabled ->
                sponsorBlockHandler?.setEnabled(isEnabled)
            }
        }
        built.launch { prefs.sbStartOff.collect { sponsorBlockHandler?.setStartsOff(it) } }
        sponsorBlockHandler?.let { handler ->
            built.launch {
                handler.muteEvent.collect { muted -> if (muted) player?.mute() else player?.unmute() }
            }
        }

        built.launch {
            prefs.videoLoopEnabled.collect { isEnabled ->
                globalLoopEnabled = isEnabled
                player?.repeatMode = if (isEnabled) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                updateEffectiveLoopState()
            }
        }

        built.launch {
            combine(
                prefs.autoEnableSubtitles,
                prefs.preferredSubtitleLanguage,
                prefs.autoSubtitlesTurnedOff,
            ) { enabled, language, turnedOff ->
                SubtitleAutoPolicy(enabled, language, turnedOff)
            }.collect { policy ->
                if (subtitleTracks.setPolicy(policy)) {
                    publishSubtitles()
                    applySubtitleTrackSelection()
                }
            }
        }

        built.launch {
            prefs.autoplayEnabled.collect { isEnabled ->
                autoplayEnabled = isEnabled
            }
        }

        built.launch {
            prefs.queueAutoplayEnabled.collect { isEnabled ->
                queueAutoplayEnabled = isEnabled
            }
        }

        built.launch {
            prefs.autoplayCountdownSeconds.collect { seconds ->
                val previousSeconds = autoplayCountdownSeconds
                autoplayCountdownSeconds = seconds
                if (seconds > 0) {
                    preload.clear()
                } else if (previousSeconds > 0 && player?.playbackState == Player.STATE_READY) {
                    preload.request("autoplay-countdown-disabled")
                }
            }
        }

        // Collect per-category SponsorBlock actions and update handler
        SponsorBlockCategories.all.forEach { category ->
            built.launch {
                prefs.sbActionForCategory(category).collect { action ->
                    val current = sponsorBlockHandler?.categoryActions?.toMutableMap() ?: mutableMapOf()
                    current[category] = action
                    sponsorBlockHandler?.categoryActions = current
                }
            }
        }
    }

    // ===== Player Listener =====

    private fun setupPlayerListener() {
        player?.addListener(
            object : Player.Listener {
                override fun onVideoSizeChanged(videoSize: VideoSize) {
                    if (videoSize.height > 0) {
                        _playerState.value =
                            _playerState.value.copy(
                                effectiveQuality = VideoCodecUtils.qualityClass(videoSize.width, videoSize.height),
                            )
                    }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    val exoLive = player?.isCurrentMediaItemLive == true
                    _playerState.value =
                        _playerState.value.copy(
                            isBuffering = playbackState == Player.STATE_BUFFERING,
                            playWhenReady = player?.playWhenReady ?: false,
                            hasEnded = playbackState == Player.STATE_ENDED && !isRecoveringFromBackground && !exoLive,
                        )
                    if (playbackState == Player.STATE_READY ||
                        playbackState == Player.STATE_ENDED ||
                        playbackState == Player.STATE_BUFFERING
                    ) {
                        autoNextLog(
                            "onPlaybackStateChanged ${playerStateName(playbackState)} " +
                                "recovering=$isRecoveringFromBackground live=$exoLive",
                        )
                    }

                    if (playbackState == Player.STATE_ENDED && !isRecoveringFromBackground && currentIsLiveStream &&
                        LiveSegmentSessions.hasEnded(currentVideoId)
                    ) {
                        autoNextLog("STATE_ENDED on a live stream whose broadcast ended")
                        _playerState.value = _playerState.value.copy(hasEnded = true)
                        return
                    }

                    if (playbackState == Player.STATE_ENDED && !isRecoveringFromBackground && exoLive) {
                        val now = System.currentTimeMillis()
                        if (now - lastLiveEdgeRecoveryMs < 2500L) {
                            autoNextLog("STATE_ENDED on live again too soon -> stop recovering")
                            _playerState.value = _playerState.value.copy(hasEnded = true)
                        } else {
                            lastLiveEdgeRecoveryMs = now
                            autoNextLog("STATE_ENDED on live -> seekToLiveEdge")
                            seekToLiveEdge(resetSpeed = false)
                            player?.play()
                        }
                        return
                    }

                    if (playbackState == Player.STATE_ENDED && !isRecoveringFromBackground) {
                        acquireAdvanceWakeLock()
                        autoNextLog("STATE_ENDED branch entered")
                        emitPlaybackCompletion()
                        if (_playerState.value.isLooping) {
                            autoNextLog("STATE_ENDED loop replay")
                            player?.seekTo(0)
                            player?.play()
                        } else {
                            maybeStartAutoplayCountdownOrAdvance()
                        }
                    }

                    if (playbackState == Player.STATE_BUFFERING) {
                        logBandwidthInfo()
                        liveSessionLog.onBuffering()
                        if (player?.playWhenReady == true) videoStallLog.onBuffering()
                        if (currentIsLiveStream && liveHasPlayed) liveRebuffering = true
                        if (isSabrSessionOnly()) sabrStall.onBuffering(::isSabrSessionStalled, ::downshiftSabrSession)
                    }

                    if (playbackState == Player.STATE_READY) {
                        sabrStall.onReady()
                        liveSessionLog.onReady()
                        videoStallLog.onReady()
                        liveHasPlayed = true
                        if (liveRebuffering) {
                            liveRebuffering = false
                            player?.let(::pegToLiveAfterStall)
                        }
                        releaseAdvanceWakeLock()
                        autoNextLog("STATE_READY scheduling preload")
                        preload.schedule()
                    }

                    if (playbackState == Player.STATE_READY && pendingInitialLiveEdgeSeek) {
                        player?.let { exoPlayer ->
                            if (currentIsLiveStream || exoPlayer.isCurrentMediaItemLive) {
                                pendingInitialLiveEdgeSeek = false
                                if (exoPlayer.currentMediaItem != null) {
                                    exoPlayer.seekToDefaultPosition(exoPlayer.currentMediaItemIndex)
                                } else {
                                    exoPlayer.seekToDefaultPosition()
                                }
                                val liveEdgePosition =
                                    exoPlayer.duration
                                        .takeIf { it > 0L && it != C.TIME_UNSET }
                                        ?: exoPlayer.currentPosition.coerceAtLeast(0L)
                                markLiveDisplaySeek(liveEdgePosition)
                                updateLiveEdgeState(exoPlayer)
                            }
                        }
                    }
                }

                override fun onMediaItemTransition(
                    mediaItem: androidx.media3.common.MediaItem?,
                    reason: Int,
                ) {
                    autoNextLog("onMediaItemTransition reason=$reason mediaId=${mediaItem?.mediaId}")
                    audioFeaturesManager?.onMediaItemChanged()
                    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                        reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK
                    ) {
                        val idx = player?.currentMediaItemIndex ?: 0
                        val preloaded = preload.preloaded
                        if (idx >= 1 && preloaded != null) {
                            releaseAdvanceWakeLock()
                            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) selfStarted.mark(preloaded.data.enrichedVideo.id)
                            promotePreloadedItem()
                            videoStallLog.start(currentVideoId, playing = player?.playbackState == Player.STATE_READY)
                        }
                    }
                }

                override fun onTimelineChanged(
                    timeline: Timeline,
                    reason: Int,
                ) {
                    autoNextLog("onTimelineChanged reason=$reason windows=${timeline.windowCount}")
                }

                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo,
                    newPosition: Player.PositionInfo,
                    reason: Int,
                ) {
                    if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                        _seekEvent.tryEmit(Unit)
                        preload.onSeek()
                        sabrStall.onSeek()
                        videoStallLog.onSeek()
                    }
                    if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
                        emitCompletionOnAdvance(oldPosition)
                    } else if (oldPosition.mediaItemIndex != newPosition.mediaItemIndex) {
                        reportPlaceLeft(oldPosition)
                    }
                }

                override fun onRenderedFirstFrame() {
                    Log.d(TAG, "First frame rendered - video renderer working")
                    surfaceManager?.setSurfaceReady(true)
                    errorHandler?.onFirstFrameRendered()
                    surfaceFirstFrameWatchdog?.cancel()
                    surfaceFirstFrameWatchdog = null
                    pendingSurfaceFirstFrameStartedAtMs.takeIf { it > 0L }?.let { startedAtMs ->
                        pendingSurfaceFirstFrameStartedAtMs = 0L
                        Log.w(
                            "FlowVideoLifecycle",
                            "firstFrameAfterSurfaceAttach latencyMs=${SystemClock.elapsedRealtime() - startedAtMs} " +
                                "video=$currentVideoId pos=${player?.currentPosition} pwr=${player?.playWhenReady}",
                        )
                    }
                    val rendererAvailable = isVideoRendererAvailable()
                    Log.d(TAG, "Video renderer confirmed available after first frame: $rendererAvailable")
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    _playerState.value = _playerState.value.copy(isPlaying = isPlaying)
                    if (isPlaying) {
                        currentVideoId?.let { videoPlaceListener?.onPlaying(it) }
                        abandonedSkips.onPlaybackStarted()
                    } else {
                        mediaLoader?.getActiveSabrOrchestrator()?.measuredThroughputBps?.let { bandwidthSeedRecorder?.offer(it) }
                        bandwidthSeedRecorder?.save()
                    }
                    autoNextLog("onIsPlayingChanged isPlaying=$isPlaying")
                }

                override fun onPlayWhenReadyChanged(
                    playWhenReady: Boolean,
                    reason: Int,
                ) {
                    _playerState.value = _playerState.value.copy(playWhenReady = playWhenReady)
                    if (!playWhenReady) reportPlace()
                    autoNextLog("onPlayWhenReadyChanged playWhenReady=$playWhenReady reason=$reason")
                }

                override fun onPlayerError(error: PlaybackException) {
                    errorHandler?.handleError(error, player)
                }

                override fun onTracksChanged(tracks: Tracks) {
                    if (subtitleTracks.onTracksChanged(tracks)) publishSubtitles()
                    applySubtitleTrackSelection()
                    if (currentIsLiveStream) updateLiveQualityOptions(tracks)
                    if (LocalMediaIds.isLocal(currentVideoId)) publishLocalAudioTracks(tracks)
                }
            },
        )
    }

    private fun startPlaybackTracker() {
        player?.let { playbackTracker?.start(it) }
    }

    // ===== Offline / Local File Playback =====

    /**
     * Play a local (downloaded) file directly, bypassing all stream requirements.
     * Muxed MP4 files are self-contained with both audio and video tracks.
     *
     * @param savedSegments Optional SponsorBlock segments loaded from local DB.
     *   When non-empty, they are applied directly without a network call, enabling
     *   offline sponsor-skip. Pass null to fall back to fetching from the API.
     */
    fun playLocalFile(
        videoId: String,
        filePath: String,
        savedSegments: List<SponsorBlockSegment>? = null,
        preservePosition: Long? = null,
        subtitles: List<ResolvedCaption> = emptyList(),
    ) {
        Log.d(TAG, "playLocalFile: videoId=$videoId, path=$filePath, offlineSegments=${savedSegments?.size}, resumePos=$preservePosition")
        resetPlaybackStateForNewVideo(videoId)
        updateLivePlaybackMode(isLive = false)
        configureTrackSelectorForLocalFile()
        currentVideoId = videoId
        currentLocalFilePath = filePath
        subtitleTracks.load(videoId, StreamProcessor.processCaptions(subtitles), acceptsEmbedded = true)
        publishSubtitles()
        startPlaybackTracker()

        // Stored segments win even when empty (looked up, none found); a device file has none to look up.
        sponsorBlockHandler?.reset()
        when {
            savedSegments != null -> sponsorBlockHandler?.loadSegmentsFromList(videoId, savedSegments)
            LocalMediaIds.isLocal(videoId) -> Unit
            else -> sponsorBlockHandler?.loadSegments(videoId)
        }

        loadMediaInternal(
            videoStream = null,
            audioStream = null,
            localFilePath = filePath,
            preservePosition = preservePosition,
        )
    }

    /** Adds a subtitle file to the device file that is playing and shows it, where it was. */
    fun addLocalCaption(caption: ResolvedCaption): Boolean {
        val videoId = currentVideoId ?: return false
        val path = currentLocalFilePath ?: return false
        val position = player?.currentPosition ?: 0L
        val playWhenReady = player?.playWhenReady ?: true
        subtitleTracks.load(videoId, StreamProcessor.processCaptions(subtitleTracks.captions + caption), acceptsEmbedded = true)
        subtitleTracks.select(caption.url)
        publishSubtitles()
        return loadMediaInternal(
            videoStream = null,
            audioStream = null,
            localFilePath = path,
            preservePosition = position,
            playWhenReady = playWhenReady,
        )
    }

    // ===== Stream Management =====

    suspend fun setStreams(
        videoId: String,
        videoStream: VideoStream?,
        audioStream: AudioStream?,
        videoStreams: List<VideoStream>,
        audioStreams: List<AudioStream>,
        subtitles: List<ResolvedCaption>,
        durationSeconds: Long = -1,
        dashManifestUrl: String? = null,
        localFilePath: String? = null,
        hlsUrl: String? = null,
        streamType: StreamType? = null,
        startPosition: Long = 0L,
        sabrInfo: SabrStreamInfo? = null,
        itVideoFormats: List<io.github.aedev.flow.innertube.models.response.PlayerResponse.StreamingData.Format> = emptyList(),
        itAudioFormats: List<io.github.aedev.flow.innertube.models.response.PlayerResponse.StreamingData.Format> = emptyList(),
        preferredVideoCodec: String = "auto",
        keepAudioOnly: Boolean = false,
        preferSabr: Boolean = false,
        preferredLiveQualityHeight: Int = 0,
        liveDvrEnabled: Boolean = true,
        livePegRule: LivePegPolicy.Rule? = null,
    ) {
        if (!isOnMainThread()) {
            autoNextLog("setStreams switching to main id=$videoId from=${Thread.currentThread().name}")
            withContext(Dispatchers.Main) {
                setStreams(
                    videoId = videoId,
                    videoStream = videoStream,
                    audioStream = audioStream,
                    videoStreams = videoStreams,
                    audioStreams = audioStreams,
                    subtitles = subtitles,
                    durationSeconds = durationSeconds,
                    dashManifestUrl = dashManifestUrl,
                    localFilePath = localFilePath,
                    hlsUrl = hlsUrl,
                    streamType = streamType,
                    startPosition = startPosition,
                    sabrInfo = sabrInfo,
                    itVideoFormats = itVideoFormats,
                    itAudioFormats = itAudioFormats,
                    preferredVideoCodec = preferredVideoCodec,
                    keepAudioOnly = keepAudioOnly,
                    preferSabr = preferSabr,
                    preferredLiveQualityHeight = preferredLiveQualityHeight,
                    liveDvrEnabled = liveDvrEnabled,
                    livePegRule = livePegRule,
                )
            }
            return
        }
        // Cold start builds the player asynchronously, so a video opened before that lands must
        // finish initialization here rather than have its streams silently dropped.
        if (player == null) appContext?.let { initialize(it) }
        Log.d(
            TAG,
            "setStreams(id=$videoId, " +
                "videoHeight=${videoStream?.let(VideoCodecUtils::qualityHeightFromStream)}, " +
                "sabr=${sabrInfo != null}, preferSabr=$preferSabr, " +
                "itVideo=${itVideoFormats.size}, itAudio=${itAudioFormats.size}, " +
                "keepAudioOnly=$keepAudioOnly)",
        )
        resetPlaybackStateForNewVideo(videoId)
        preferredVideoCodecKey = preferredVideoCodec
        currentLocalFilePath = localFilePath
        if (localFilePath != null) configureTrackSelectorForLocalFile()
        val audioQuality = resolvedAudioQuality()
        val stableSabrInfo = StableVolumeVariants.sabr(sabrInfo, itAudioFormats, stableVolume)
        currentSabrInfo =
            if (audioQuality == MusicAudioQuality.HIGH) {
                stableSabrInfo
            } else {
                VideoAudioQuality.sabr(stableSabrInfo, itAudioFormats, audioQuality, stableVolume)
            }
        sabrStall.onStreamsLoaded()
        sabrPreferred = preferSabr
        innerTubeVideoFormats = itVideoFormats
        innerTubeAudioFormats = itAudioFormats
        audioOnlyMode.applyStreams(keepAudioOnly)
        setVideoTracksDisabled(audioOnlyMode.isActive)

        // Reset and load SponsorBlock
        sponsorBlockHandler?.reset()
        sponsorBlockHandler?.loadSegments(videoId)

        this.currentDurationSeconds = durationSeconds
        this.currentDashManifestUrl = dashManifestUrl
        val useLiveManifest =
            streamType == StreamType.LIVE_STREAM ||
                streamType == StreamType.POST_LIVE_STREAM
        this.currentHlsUrl = hlsUrl.takeIf { useLiveManifest }
        val liveDurationMs =
            if (!currentHlsUrl.isNullOrEmpty() && durationSeconds > 0) {
                durationSeconds * 1000L
            } else {
                0L
            }
        val isLiveStream =
            useLiveManifest &&
                (!currentHlsUrl.isNullOrEmpty() || !currentDashManifestUrl.isNullOrEmpty())
        liveQualityPick = LiveQualitySelection.retainedPick(videoId, liveQualityPick)
        pendingLiveQualityHeight =
            if (isLiveStream) LiveQualitySelection.targetHeight(videoId, liveQualityPick, preferredLiveQualityHeight) else 0
        if (isLiveStream) applyLiveCodecPreference()
        updateLivePlaybackMode(isLive = isLiveStream, forceLiveSpeedReset = true)
        _playerState.value = _playerState.value.copy(isLiveDvrEnabled = !isLiveStream || liveDvrEnabled)
        this.livePegRule = livePegRule.takeIf { isLiveStream }
        liveHasPlayed = false
        liveRebuffering = false
        pendingInitialLiveEdgeSeek = streamType == StreamType.LIVE_STREAM
        if (isLiveStream) {
            val source =
                when {
                    LiveSegmentSessions.isSessionUri(currentDashManifestUrl) -> "segments"
                    !currentHlsUrl.isNullOrEmpty() -> "hls"
                    else -> "dash"
                }
            liveSessionLog.start(videoId, source)
        } else {
            liveSessionLog.stop()
        }
        currentVideoId = videoId

        // Process streams using StreamProcessor
        availableVideoStreams = StreamProcessor.processVideoStreams(videoStreams)
        val playableAudioStreams = StableVolumeVariants.streams(audioStreams, itAudioFormats, stableVolume)
        availableAudioStreams = StreamProcessor.processAudioStreams(playableAudioStreams, audioQuality)
        castAudioStreams = playableAudioStreams
        subtitleTracks.load(videoId, StreamProcessor.processCaptions(subtitles), acceptsEmbedded = localFilePath != null)
        if (audioStream == null && availableAudioStreams.isEmpty()) {
            Log.w(TAG, "setStreams: no separate audio stream for $videoId; attempting video-only/muxed playback")
        }

        // Ensure playback tracker is running
        startPlaybackTracker()

        // Update quality manager with available streams
        qualityManager?.setAvailableStreams(availableVideoStreams)
        qualityManager?.preferredCodecKey = preferredVideoCodec
        qualityManager?.isDashSource = !currentDashManifestUrl.isNullOrEmpty()

        // Quality selection: respect user preference
        if (videoStream != null) {
            currentVideoStream = videoStream
            qualityManager?.setCurrentStream(currentVideoStream)
            qualityManager?.setManualMode(VideoCodecUtils.qualityHeightFromStream(videoStream))
        } else {
            val smartStream = qualityManager?.selectSmartInitialQuality()
            currentVideoStream = smartStream ?: availableVideoStreams.firstOrNull()
            qualityManager?.setCurrentStream(currentVideoStream)
        }
        currentAudioStream =
            StableVolumeVariants
                .stream(audioStream, itAudioFormats, stableVolume)
                .atAudioQuality(playableAudioStreams, audioQuality)
        if (currentAudioStream !== audioStream) audioFeaturesManager?.onAudioStreamChanged(videoId, currentAudioStream)

        val isAutoMode = (videoStream == null)

        // Update state with available options
        _playerState.value =
            _playerState.value.copy(
                currentVideoId = videoId,
                sourceVideoAspectRatio = resolveSourceVideoAspectRatio(),
                effectiveQuality =
                    currentVideoStream
                        ?.let(VideoCodecUtils::qualityHeightFromStream)
                        ?.let(QualityManager::normalizeQualityHeight)
                        ?: 0,
                availableQualities = buildAvailableQualityOptions(),
                availableAudioTracks = StreamProcessor.toAudioTrackOptions(availableAudioStreams),
                availableSubtitles = subtitleTracks.options,
                selectedSubtitleUrl = subtitleTracks.selected?.url,
                currentQuality =
                    if (isAutoMode) {
                        0
                    } else {
                        currentVideoStream
                            ?.let(VideoCodecUtils::qualityHeightFromStream)
                            ?.let(QualityManager::normalizeQualityHeight)
                            ?: 0
                    },
                currentQualityKey = if (isAutoMode) null else currentVideoStream?.content?.takeIf { it.isNotBlank() },
                currentAudioTrack = StreamProcessor.indexOfAudioTrack(availableAudioStreams, currentAudioStream),
                isLive = currentIsLiveStream,
                isAtLiveEdge = false,
                liveDurationMs = liveDurationMs,
            )

        val resumePos = startPosition.takeIf { it > 0L }
        when {
            localFilePath != null -> loadMediaInternal(null, audioStream, localFilePath = localFilePath, preservePosition = resumePos)
            currentVideoStream != null -> loadMediaInternal(currentVideoStream, currentAudioStream, preservePosition = resumePos)
            else -> loadMediaInternal(null, currentAudioStream ?: audioStream, preservePosition = resumePos)
        }
    }

    /**
     * The video the viewer opened paused. It waits for [play] however often its media is reloaded
     * (stream expiry, a quality or audio-track change) and stops applying once another video loads.
     */
    private var startPausedVideoId: String? = null

    /** Opens [videoId] paused, or clears that when null. */
    fun armStartPaused(videoId: String?) {
        startPausedVideoId = videoId
    }

    fun isStartPausedArmed(videoId: String?): Boolean = videoId != null && videoId == startPausedVideoId

    private fun resetPlaybackStateForNewVideo(videoId: String) {
        if (currentVideoId != videoId) reportPlace()
        if (startPausedVideoId != videoId) startPausedVideoId = null
        clearAutoplayCountdownInternal()
        currentVideoId = videoId
        liveQualityHeights = emptyList()
        liveIsPortrait = false
        pendingLiveQualityHeight = 0
        lastLiveEdgeRecoveryMs = 0L
        qualityManager?.resetForNewVideo()
        playbackTracker?.reset()
        errorHandler?.resetForNewVideo(videoId)
        mediaLoader?.releaseSabr()
        currentSabrInfo = null
        sabrPreferred = false
        currentLocalFilePath = null
        clearedMediaRecoveryState.clear()
        innerTubeVideoFormats = emptyList()
        innerTubeAudioFormats = emptyList()
        currentVideoStream = null
        currentAudioStream = null
        currentDashManifestUrl = null
        currentHlsUrl = null
        subtitleTracks.load(videoId, emptyList(), acceptsEmbedded = false)
        resetSubtitleDelayFor(videoId)
        applySubtitleTrackSelection()
        pendingLiveDisplaySeekPositionMs = null
        pendingLiveDisplaySeekAtMs = 0L
        pendingInitialLiveEdgeSeek = false

        player?.stop()

        _playerState.value =
            _playerState.value.copy(
                currentVideoId = videoId,
                isBuffering = true,
                error = null,
                hasEnded = false,
                isPrepared = false,
                recoveryAttempted = false,
                currentQuality = 0,
                currentQualityKey = null,
                sourceVideoAspectRatio = null,
                playWhenReady = player?.playWhenReady ?: true,
                isAtLiveEdge = false,
                liveDurationMs = 0L,
                isLiveDvrEnabled = true,
                availableSubtitles = emptyList(),
                selectedSubtitleUrl = null,
                sphericalOverride = null,
            )
    }

    /**
     * Shows this video in the 360 view or flat, whatever its stream says. Files that lost their 360
     * tag, such as older downloads, can be looked around in this way (#1967). Lasts until the next video.
     */
    fun setSphericalView(enabled: Boolean) {
        _playerState.value = _playerState.value.copy(sphericalOverride = enabled)
    }

    private fun updateLivePlaybackMode(
        isLive: Boolean,
        forceLiveSpeedReset: Boolean = false,
    ) {
        player?.setSeekParameters(if (isLive) SeekParameters.EXACT else SeekParameters.CLOSEST_SYNC)

        if (isLive == currentIsLiveStream) {
            if (isLive && forceLiveSpeedReset) {
                setPlaybackSpeed(1.0f)
            }
            _playerState.value =
                _playerState.value.copy(
                    isLive = isLive,
                    liveDurationMs = if (isLive) _playerState.value.liveDurationMs else 0L,
                )
            return
        }

        if (isLive) {
            val currentSpeed = _playerState.value.playbackSpeed
            if (currentSpeed != 1.0f) {
                preLivePlaybackSpeed = currentSpeed
            }
            setPlaybackSpeed(1.0f)
        } else {
            preLivePlaybackSpeed?.let { speed ->
                if (speed != 1.0f) {
                    setPlaybackSpeed(speed)
                }
            }
            preLivePlaybackSpeed = null
        }

        currentIsLiveStream = isLive
        _playerState.value =
            _playerState.value.copy(
                isLive = isLive,
                isAtLiveEdge = false,
                liveDurationMs = if (isLive) _playerState.value.liveDurationMs else 0L,
            )
    }

    private fun loadMediaInternal(
        videoStream: VideoStream?,
        audioStream: AudioStream?,
        preservePosition: Long? = null,
        localFilePath: String? = null,
        audioOnly: Boolean = false,
        playWhenReady: Boolean = !isStartPausedArmed(currentVideoId),
    ): Boolean {
        videoStallLog.start(currentVideoId.takeUnless { currentIsLiveStream })
        FlowCrashHandler.recordPhase(
            "video-item",
            VideoLoadBreadcrumb.start(
                videoId = currentVideoId,
                audioOnly = audioOnly,
                height = (videoStream ?: currentVideoStream)?.height ?: 0,
                buffer = LoadControlFactory.videoBufferSummary,
            ),
        )
        val loaded =
            prepareMediaSource(
                videoStream = videoStream,
                audioStream = audioStream,
                preservePosition = preservePosition,
                localFilePath = localFilePath,
                audioOnly = audioOnly,
                playWhenReady = playWhenReady,
            )
        FlowCrashHandler.recordPhase(
            "video-item",
            VideoLoadBreadcrumb.source(
                videoId = currentVideoId,
                loaded = loaded,
                sabr = mediaLoader?.getActiveSabrOrchestrator() != null,
                local = localFilePath != null,
                hls = !currentHlsUrl.isNullOrEmpty(),
                dash = !currentDashManifestUrl.isNullOrEmpty(),
                ladder = mediaLoader?.lastSourceWasAdaptiveLadder == true,
            ),
        )
        if (!loaded) {
            // The previous item is still queued (see resetPlaybackStateForNewVideo). Drop it so a
            // failed load doesn't leave the notification advertising the video we just left.
            player?.clearMediaItems()
        }
        return loaded
    }

    private fun prepareMediaSource(
        videoStream: VideoStream?,
        audioStream: AudioStream?,
        preservePosition: Long?,
        localFilePath: String?,
        audioOnly: Boolean,
        playWhenReady: Boolean,
    ): Boolean {
        autoNextLog("loadMediaInternal audioOnly=$audioOnly preserve=$preservePosition local=${localFilePath != null}")
        preload.clear()
        if (audioOnly || audioOnlyMode.isActive) {
            setVideoTracksDisabled(true)
        } else if (videoStream != null || localFilePath != null) {
            setVideoTracksDisabled(false)
        }

        val sessionMetadata = GlobalPlayerState.currentVideo.value?.toVideoSessionMetadata()

        if (localFilePath != null) {
            Log.d(TAG, "loadMediaInternal: Playing local file: $localFilePath")
            qualityManager?.setActiveLadder(emptyList())
            return mediaLoader?.loadMedia(
                player = player,
                context = appContext,
                videoStream = videoStream,
                audioStream = audioStream ?: availableAudioStreams.firstOrNull(),
                availableVideoStreams = availableVideoStreams,
                currentVideoStream = currentVideoStream,
                dashManifestUrl = null,
                hlsUrl = null,
                isLiveStream = false,
                durationSeconds = currentDurationSeconds,
                currentDurationSeconds = currentDurationSeconds,
                preservePosition = preservePosition,
                localFilePath = localFilePath,
                audioOnly = false,
                playWhenReady = playWhenReady,
                captions = subtitleTracks.captions,
                mediaId = sessionMetadata?.mediaId.orEmpty(),
                mediaMetadata = sessionMetadata?.toMedia3Metadata() ?: MediaMetadata.EMPTY,
            ) ?: false
        }

        val audio = audioStream ?: availableAudioStreams.firstOrNull()
        val hasSabrSession = currentSabrInfo != null
        if (audioOnly && audio == null && !hasSabrSession) {
            Log.w(TAG, "loadMediaInternal: audio-only load requested without an audio stream")
            return false
        }
        val hasPlayableVideo =
            videoStream != null ||
                currentVideoStream != null ||
                availableVideoStreams.isNotEmpty() ||
                hasSabrSession ||
                !currentDashManifestUrl.isNullOrEmpty() ||
                !currentHlsUrl.isNullOrEmpty()
        if (audio == null && !hasPlayableVideo) {
            Log.w(TAG, "loadMediaInternal: no playable audio/video streams")
            return false
        }
        val ladder =
            if (audioOnly || currentIsLiveStream) {
                emptyList()
            } else {
                qualityManager?.adaptiveLadder(videoStream ?: currentVideoStream).orEmpty()
            }
        val result =
            mediaLoader?.loadMedia(
                player = player,
                context = appContext,
                videoStream = videoStream,
                audioStream = audio,
                availableVideoStreams = availableVideoStreams,
                currentVideoStream = currentVideoStream,
                dashManifestUrl = currentDashManifestUrl,
                hlsUrl = currentHlsUrl,
                isLiveStream = currentIsLiveStream,
                durationSeconds = currentDurationSeconds,
                currentDurationSeconds = currentDurationSeconds,
                preservePosition = preservePosition,
                localFilePath = localFilePath,
                audioOnly = audioOnly,
                playWhenReady = playWhenReady,
                captions = subtitleTracks.captions,
                sabrInfo = currentSabrInfo,
                sabrVideoId = currentVideoId,
                sabrPreferred = sabrPreferred,
                innerTubeVideoFormats = innerTubeVideoFormats,
                innerTubeAudioFormats = innerTubeAudioFormats,
                mediaId = sessionMetadata?.mediaId.orEmpty(),
                mediaMetadata = sessionMetadata?.toMedia3Metadata() ?: MediaMetadata.EMPTY,
                adaptiveLadder = ladder,
            ) ?: false
        qualityManager?.setActiveLadder(if (result && mediaLoader?.lastSourceWasAdaptiveLadder == true) ladder else emptyList())
        if (result) {
            qualityManager?.isDashSource = !currentDashManifestUrl.isNullOrEmpty()
        }
        return result
    }

    private fun setVideoTracksDisabled(disabled: Boolean) {
        if (!audioOnlyMode.setTracksDisabled(disabled)) return
        autoNextLog("setVideoTracksDisabled disabled=$disabled")
        trackSelector?.let { selector ->
            selector.setParameters(
                selector
                    .buildUponParameters()
                    .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, disabled)
                    .build(),
            )
        }
        mediaLoader?.getActiveSabrOrchestrator()?.setAudioOnly(disabled)
    }

    private fun configureTrackSelectorForLocalFile() {
        trackSelector?.let { selector ->
            selector.setParameters(
                selector
                    .buildUponParameters()
                    .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                    .setPreferredVideoMimeTypes(*emptyArray())
                    .clearVideoSizeConstraints()
                    .clearViewportSizeConstraints()
                    .build(),
            )
        }
    }

    // ===== Queue Management =====

    /**
     * Plays [videos] from [startIndex]. With [startPlayback] false the queue is set around the video
     * already playing, which sits at [startIndex], and playback goes on where it is: a handoff from
     * another linked device attaches its queue this way.
     */
    fun setQueue(
        videos: List<Video>,
        startIndex: Int,
        title: String? = null,
        shuffle: Boolean? = null,
        startPlayback: Boolean = true,
        more: QueuePageSource? = null,
    ) {
        if (!isOnMainThread()) {
            autoNextLog("setQueue posted to main size=${videos.size} start=$startIndex from=${Thread.currentThread().name}")
            mainHandler.post { setQueue(videos, startIndex, title, shuffle, startPlayback, more) }
            return
        }
        val startVideo = queue.setQueue(videos, startIndex, title, shuffle)
        advanceAfterPage = null
        queuePages.attach(more, queue.generation)
        queue.morePending = more != null && videos.isNotEmpty()
        autoNextLog("setQueue size=${videos.size} start=${queue.currentIndex} title=$title more=${more != null}")

        updateQueueState()

        if (startVideo != null && startPlayback) {
            startPlaybackFromQueue(startVideo, loadStreamsInPlayer = false)
            preload.request("queue-set")
        }
    }

    fun playNext(loadStreamsInPlayer: Boolean = true): Boolean {
        val nextIndex =
            queue.nextIndex() ?: run {
                if (queue.morePending && queuePages.load()) {
                    autoNextLog("playNext waiting for the next queue page")
                    advanceAfterPage = { playNext(loadStreamsInPlayer) }
                    return true
                }
                autoNextLog("playNext queue unavailable")
                return false
            }
        if (nextIndex == queue.currentIndex) {
            replay()
            return true
        }
        val nextVideo = queue.videoAt(nextIndex) ?: return false
        if (advanceToPreloadedItem(nextVideo.id)) {
            autoNextLog("playNext using preloaded window next=${nextVideo.id}")
            return true
        }
        autoNextLog("playNext queue loadStreams=$loadStreamsInPlayer")
        queue.moveTo(nextIndex)
        startPlaybackFromQueue(nextVideo, loadStreamsInPlayer)
        updateQueueState()
        return true
    }

    fun playPrevious(loadStreamsInPlayer: Boolean = true): Boolean {
        advanceAfterPage = null
        val previousVideo = queue.movePrevious() ?: return false
        startPlaybackFromQueue(previousVideo, loadStreamsInPlayer)
        updateQueueState()
        return true
    }

    fun hasNext(): Boolean = queue.hasNext

    /**
     * The playing video's streams were refused and could not be swapped in place. The player owns
     * the reload, so it runs whether or not a screen is attached (#921).
     */
    private fun onStreamsDenied() = denialReloads.onStreamsDenied()

    /** Plays [videoId]'s download, when it has one, instead of fetching the refused streams again. */
    private suspend fun playDownloadAfterDenial(
        videoId: String,
        startPositionMs: Long,
    ): Boolean {
        val path = localCopySource?.localCopyPath(videoId) ?: return false
        val local = localCaptionSource?.captionsFor(videoId, path)
        val resume = player?.playWhenReady ?: true
        playLocalFile(
            videoId = videoId,
            filePath = path,
            preservePosition = startPositionMs,
            subtitles = local?.captions.orEmpty(),
        )
        local?.offsetMs?.takeIf { it != 0L }?.let(::setSubtitleOffset)
        if (audioOnlyMode.isActive) {
            audioOnlyMode.applyStreams(true)
            setVideoTracksDisabled(true)
        }
        if (resume) play()
        return true
    }

    private fun abandonDeniedVideo(videoId: String) {
        appContext?.let { context -> scope.launch(Dispatchers.IO) { PlayerPreferences(context).markPlaybackFailed(videoId) } }
        if (skipAbandonedVideo()) return
        player?.stop()
        player?.clearMediaItems()
        scope.launch { _playbackAbandonedEvent.emit(Unit) }
    }

    /** A user asked for playback (play, retry): the denied-stream budget starts over. */
    fun resetStreamRecovery() {
        denialReloads.onPlaybackRequested()
        errorHandler?.onPlaybackRequested()
    }

    fun onStreamLoadStarted(videoId: String) = denialReloads.onLoadStarted(videoId)

    /** True while [videoId]'s refused streams are being reloaded; nothing else should prepare it meanwhile. */
    fun isRecoveringStreams(videoId: String?): Boolean = denialReloads.isReloading(videoId)

    /**
     * Moves a queue past a video whose streams could not be recovered, instead of stopping the
     * whole playlist on it. False when there is nothing to move to or too many failed in a row.
     */
    fun skipAbandonedVideo(): Boolean {
        if (!abandonedSkips.trySkip(hasNext())) return false
        PlayerDiagnostics.logWarning(TAG, "Streams for $currentVideoId could not be recovered; moving to the next video in the queue")
        // Posted so the failing load has unwound before the next one starts.
        mainHandler.post { playNext(loadStreamsInPlayer = true) }
        return true
    }

    fun hasPrevious(): Boolean = queue.hasPrevious || (player?.currentPosition ?: 0) > 3000

    /** True when the queue advanced to [videoId]; such items start from the beginning instead of resuming. */
    fun isReachedByQueueAdvance(videoId: String): Boolean = queue.isReachedByAdvance(videoId)

    /**
     * Insert [video] immediately after the current position (Play Next).
     * If no queue is active but a video is currently playing, silently build a
     * [currentVideo, video] queue starting at index 0 — no playback interruption.
     * If nothing is playing at all, start the video immediately.
     */
    fun addVideoToQueueNext(video: Video) {
        if (!isOnMainThread()) {
            autoNextLog("addVideoToQueueNext posted to main video=${video.id} from=${Thread.currentThread().name}")
            mainHandler.post { addVideoToQueueNext(video) }
            return
        }
        PlaybackTarget.current?.let { return it.playNext(video.id) }
        autoNextLog("addVideoToQueueNext ${video.id}")
        when (queue.addNext(video, GlobalPlayerState.currentVideo.value)) {
            QueueAddOutcome.NoActiveQueue -> setQueue(listOf(video), 0)
            QueueAddOutcome.QueueCreated -> onQueueMutated("queue-created-play-next")
            QueueAddOutcome.Inserted -> onQueueMutated("queue-play-next")
        }
    }

    /**
     * Append [video] to the end of the current queue.
     * If no queue is active but a video is currently playing, silently build a
     * [currentVideo, video] queue starting at index 0 — no playback interruption.
     * If nothing is playing at all, start the video immediately.
     */
    fun addVideoToQueue(video: Video) {
        if (!isOnMainThread()) {
            autoNextLog("addVideoToQueue posted to main video=${video.id} from=${Thread.currentThread().name}")
            mainHandler.post { addVideoToQueue(video) }
            return
        }
        PlaybackTarget.current?.let { return it.addToQueue(video.id) }
        autoNextLog("addVideoToQueue ${video.id}")
        when (queue.append(video, GlobalPlayerState.currentVideo.value)) {
            QueueAddOutcome.NoActiveQueue -> setQueue(listOf(video), 0)
            QueueAddOutcome.QueueCreated -> onQueueMutated("queue-created-add")
            QueueAddOutcome.Inserted -> onQueueMutated("queue-add")
        }
    }

    fun playVideoAtIndex(
        index: Int,
        loadStreamsInPlayer: Boolean = true,
    ) {
        if (index == queue.currentIndex) return
        advanceAfterPage = null
        val video = queue.moveTo(index) ?: return
        startPlaybackFromQueue(video, loadStreamsInPlayer)
        updateQueueState()
    }

    /** @return what an undo needs to put the video back; null when nothing was removed or the call was posted. */
    fun removeVideoAtIndex(index: Int): RemovedQueueEntry? {
        if (!isOnMainThread()) {
            mainHandler.post { removeVideoAtIndex(index) }
            return null
        }
        val removed = queue.removeAt(index) ?: return null

        preload.clear()
        onQueueMutated("queue-remove")
        return removed
    }

    fun restoreRemovedVideo(entry: RemovedQueueEntry) {
        if (!isOnMainThread()) {
            mainHandler.post { restoreRemovedVideo(entry) }
            return
        }
        if (!queue.restore(entry)) return

        preload.clear()
        onQueueMutated("queue-restore")
    }

    fun moveVideoAtIndex(
        fromIndex: Int,
        toIndex: Int,
    ) {
        if (!isOnMainThread()) {
            mainHandler.post { moveVideoAtIndex(fromIndex, toIndex) }
            return
        }
        if (!queue.move(fromIndex, toIndex)) return

        preload.clear()
        onQueueMutated("queue-move")
    }

    private fun onQueueMutated(reason: String) {
        updateQueueState()
        preload.request(reason)
    }

    private fun startPlaybackFromQueue(
        video: Video,
        loadStreamsInPlayer: Boolean,
    ) {
        // Reset player state for new video
        resetPlaybackStateForNewVideo(video.id)

        _playerState.value =
            _playerState.value.copy(
                currentVideoId = video.id,
                isPlaying = true,
                playWhenReady = true,
                isBuffering = true,
            )

        GlobalPlayerState.setCurrentVideo(video)
        startBackgroundService(
            videoId = video.id,
            title = video.title,
            channel = video.channelName,
            thumbnail = video.thumbnailUrl,
        )
        if (loadStreamsInPlayer) {
            playVideoFromServiceLayer(video, reason = "queue-advance")
        }
    }

    /** Where the queue's later pages will come from, saved with the queue so a restore carries on. */
    val queueSourceSpec: QueueSourceSpec? get() = queuePages.spec

    private fun onQueuePage(
        generation: Int,
        page: QueuePage?,
    ) {
        if (generation != queue.generation) return
        val waiting = advanceAfterPage
        advanceAfterPage = null
        if (page != null) {
            val added = queue.appendPage(generation, page.videos)
            queue.morePending = queuePages.hasMore
            autoNextLog("queue page added=$added more=${queuePages.hasMore}")
            onQueueMutated("queue-page")
            waiting?.invoke()
            return
        }
        autoNextLog("queue page failed waiting=${waiting != null}")
        if (waiting == null) return
        // The advance can't wait for a page that didn't come; it goes on as if the queue ended here,
        // and the next position change asks for the page again.
        queue.morePending = false
        waiting()
        queue.morePending = queuePages.hasMore
        updateQueueState()
    }

    private fun updateQueueState() {
        if (!queue.isEmpty) queuePages.onPosition(queue.remainingAfterCurrent)
        _playerState.value =
            _playerState.value.copy(
                hasNext = hasNext(),
                hasPrevious = hasPrevious(),
                queueTitle = queue.title,
                queueSize = queue.size,
                isQueueLooping = queue.loopEnabled,
                isQueueShuffled = queue.shuffleEnabled,
            )
    }

    fun toggleQueueLoop(enabled: Boolean) {
        if (!isOnMainThread()) {
            mainHandler.post { toggleQueueLoop(enabled) }
            return
        }
        queue.setLoopEnabled(enabled)
        preload.clear()
        onQueueMutated("queue-loop-toggle")
    }

    fun toggleQueueShuffle(enabled: Boolean) {
        if (!isOnMainThread()) {
            mainHandler.post { toggleQueueShuffle(enabled) }
            return
        }
        if (!queue.setShuffleEnabled(enabled)) return

        preload.clear()
        onQueueMutated("queue-shuffle-toggle")
    }

    fun setAutoplayCandidates(
        sourceVideoId: String,
        videos: List<Video>,
        enabled: Boolean = autoplayEnabled,
    ) {
        if (!isOnMainThread()) {
            autoNextLog("setAutoplayCandidates posted to main source=$sourceVideoId from=${Thread.currentThread().name}")
            mainHandler.post { setAutoplayCandidates(sourceVideoId, videos, enabled) }
            return
        }
        autoplayEnabled = enabled
        autoplaySourceVideoId = sourceVideoId
        val existingRelatedCandidates =
            relatedCandidatesSnapshot
                .takeIf { it.sourceVideoId == sourceVideoId }
                ?.videos
                .orEmpty()
        val relatedCandidates =
            PlayerRelatedVideosPolicy.select(
                videoId = sourceVideoId,
                primary = videos,
                fallback = emptyList(),
                current = existingRelatedCandidates,
            )
        relatedCandidatesSnapshot = RelatedCandidatesSnapshot(sourceVideoId, relatedCandidates)
        autoplayCandidates = relatedCandidates.filter { !it.isLive && !it.isUpcoming }
        Log.d(TAG, "Autoplay candidates for $sourceVideoId: ${autoplayCandidates.size}, enabled=$enabled")
        autoNextLog("setAutoplayCandidates source=$sourceVideoId input=${videos.size} filtered=${autoplayCandidates.size} enabled=$enabled")
        if (sourceVideoId == currentVideoId) {
            preload.request("autoplay-candidates")
        }
    }

    private fun hasNextForSession(): Boolean = hasNext() || (autoplayEnabled && autoplayCandidates.isNotEmpty())

    internal fun skipToNextFromSession(): Boolean {
        val expectedVideoId = nextSessionVideo()?.id
        autoNextLog("skipToNextFromSession expected=$expectedVideoId")
        if (expectedVideoId != null && advanceToPreloadedItem(expectedVideoId)) {
            autoNextLog("skipToNextFromSession using preloaded window")
            return true
        }
        return playNext(loadStreamsInPlayer = true) || playNextAutoplayCandidate()
    }

    private fun advanceToPreloadedItem(expectedVideoId: String): Boolean {
        val preloaded = preload.preloaded ?: return false
        if (preloaded.data.enrichedVideo.id != expectedVideoId) return false
        val p = player ?: return false
        if (p.currentMediaItemIndex >= p.mediaItemCount - 1) return false

        acquireAdvanceWakeLock()
        p.seekToNextMediaItem()
        p.playWhenReady = true
        p.play()
        return true
    }

    private fun playNextAutoplayCandidate(): Boolean {
        if (!autoplayEnabled || autoplayJob?.isActive == true || _playerState.value.isLooping) {
            autoNextLog("playNextAutoplayCandidate blocked")
            return false
        }

        val nextVideo =
            autoplayCandidates.firstOrNull() ?: run {
                autoNextLog("playNextAutoplayCandidate no candidate")
                return false
            }

        autoNextLog("playNextAutoplayCandidate starting ${nextVideo.id}")
        autoplayCandidates = autoplayCandidates.drop(1)
        playVideoFromServiceLayer(nextVideo, reason = "related-autoplay")
        return true
    }

    // ===== Autoplay countdown (delay before switching to the next video) =====

    internal fun nextSessionVideo(): Video? =
        when {
            hasNext() -> if (queueAutoplayEnabled) queue.nextVideo() else null
            autoplayEnabled -> autoplayCandidates.firstOrNull()
            else -> null
        }

    private fun emitPlaybackCompletion() {
        val videoId = currentVideoId ?: return
        val exoPlayer = player ?: return
        val durationMs = exoPlayer.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: return
        // A refocus glitch can report ENDED near the start; only a position at the end counts.
        if (!PlaybackResumePolicy.shouldRestartCompletedPlayback(exoPlayer.currentPosition, durationMs)) return
        _playbackCompletedEvent.tryEmit(PlaybackCompletion(videoId, durationMs))
    }

    // The preloaded next video shares the timeline, so the one that finished never reports ENDED.
    private fun emitCompletionOnAdvance(old: Player.PositionInfo) {
        val videoId = currentVideoId ?: return
        val windowDurationMs = windowDurationMs(old) ?: return
        val durationMs = PlaybackResumePolicy.finishedDurationOnAdvance(windowDurationMs, old.positionMs) ?: return
        _playbackCompletedEvent.tryEmit(PlaybackCompletion(videoId, durationMs))
    }

    private fun windowDurationMs(at: Player.PositionInfo): Long? {
        val timeline = player?.currentTimeline ?: return null
        if (at.mediaItemIndex !in 0 until timeline.windowCount) return null
        return timeline.getWindow(at.mediaItemIndex, Timeline.Window()).durationMs
    }

    // Until it is prepared, the player already names the next video but still holds the one before it.
    private fun reportPlace(
        report: VideoPlaceListener.(String, Long, Long) -> Unit = { id, position, duration -> onPlace(id, position, duration) },
    ) {
        val listener = videoPlaceListener ?: return
        val videoId = currentVideoId ?: return
        if (currentIsLiveStream || !_playerState.value.isPrepared) return
        val (positionMs, durationMs) = player?.let(::resumablePlace) ?: return
        listener.report(videoId, positionMs, durationMs)
    }

    private fun reportPlaceLeft(old: Player.PositionInfo) {
        val videoId = currentVideoId ?: return
        val durationMs = windowDurationMs(old)?.takeIf { it != C.TIME_UNSET && it > 0L } ?: return
        videoPlaceListener?.onPlace(videoId, old.positionMs.coerceIn(0L, durationMs), durationMs)
    }

    private fun maybeStartAutoplayCountdownOrAdvance() {
        if (writingHold) {
            autoNextLog("auto-advance held while a comment is written")
            heldAdvance = true
            releaseAdvanceWakeLock()
            return
        }
        val delaySeconds = autoplayCountdownSeconds
        val nextVideo = nextSessionVideo()
        if (delaySeconds > 0 && nextVideo != null) {
            startAutoplayCountdown(delaySeconds, nextVideo)
        } else {
            performAutoAdvance()
        }
    }

    private fun performAutoAdvance(viewerAsked: Boolean = false) {
        if (hasNext()) {
            // Queue autoplay can be disabled independently; manual next still works.
            if (!queueAutoplayEnabled) {
                autoNextLog("auto-advance queue disabled")
                return
            }
            if (queue.nextIndex() == null && queue.morePending && queuePages.load()) {
                autoNextLog("auto-advance waiting for the next queue page")
                advanceAfterPage = { performAutoAdvance(viewerAsked) }
                return
            }
            autoNextLog("auto-advance queue playNext")
            _autoAdvanceEvent.tryEmit(Unit)
            selfStarted.onAdvance(queue.nextIndex()?.let(queue::videoAt)?.id, viewerAsked)
            playNext(loadStreamsInPlayer = true)
        } else {
            autoNextLog("auto-advance related-autoplay")
            selfStarted.onAdvance(autoplayCandidates.firstOrNull()?.id, viewerAsked)
            if (playNextAutoplayCandidate()) _autoAdvanceEvent.tryEmit(Unit) else selfStarted.mark(null)
        }
    }

    internal fun startAutoplayCountdown(
        totalSeconds: Int,
        nextVideo: Video,
    ) {
        autoplayCountdownController.start(totalSeconds, nextVideo)
    }

    fun skipAutoplayCountdown() {
        if (!autoplayCountdownController.stop()) return
        autoNextLog("autoplay countdown skipped -> advance now")
        performAutoAdvance(viewerAsked = true)
    }

    fun cancelAutoplayCountdown() {
        if (!autoplayCountdownController.stop()) return
        releaseAdvanceWakeLock()
        autoNextLog("autoplay countdown cancelled")
    }

    /** Comments hold the countdown until they close; the overlay stays up with its remaining time. */
    fun setAutoplayHold(hold: Boolean) {
        autoplayCountdownController.setHold(hold)
    }

    @Volatile private var writingHold = false
    private var heldAdvance = false

    /**
     * Keeps this video while a comment on it is being written, with or without a countdown. The next video is taken off
     * the timeline, since the player would otherwise run on into it. Moves on when released, unless played again since.
     */
    fun setWritingHold(hold: Boolean) {
        if (writingHold == hold) return
        writingHold = hold
        val advance = heldAdvance && _playerState.value.hasEnded
        heldAdvance = false
        when {
            hold -> preload.clear()
            advance -> maybeStartAutoplayCountdownOrAdvance()
            else -> preload.schedule()
        }
    }

    fun restartFromAutoplayCountdown() {
        autoplayCountdownController.stop()
        releaseAdvanceWakeLock()
        player?.seekTo(0)
        player?.play()
        autoNextLog("autoplay countdown -> restart current")
    }

    private fun clearAutoplayCountdownInternal() {
        autoplayCountdownController.stop()
    }

    /** @param resume start where history left the video; a queue advance starts from the beginning. */
    private fun playVideoFromServiceLayer(
        video: Video,
        reason: String,
        resume: Boolean = false,
    ) {
        val context = appContext ?: return
        reportPlace()
        val resumeInAudioOnly = audioOnlyMode.isActive
        acquireAdvanceWakeLock()
        preload.clear()
        autoNextLog("playVideoFromServiceLayer start video=${video.id} reason=$reason resumeAudioOnly=$resumeInAudioOnly")
        denialReloads.onLoadStarted(video.id)
        autoplayJob?.cancel()
        autoplayJob =
            scope.launch {
                Log.d(TAG, "Service-layer playback start: ${video.id} ($reason)")
                try {
                    initialize(context)
                    GlobalPlayerState.setCurrentVideo(video)
                    startBackgroundService(
                        videoId = video.id,
                        title = video.title,
                        channel = video.channelName,
                        thumbnail = video.thumbnailUrl,
                    )
                    _playerState.value =
                        _playerState.value.copy(
                            currentVideoId = video.id,
                            isBuffering = true,
                            isPlaying = false,
                            playWhenReady = true,
                            isPrepared = false,
                            hasEnded = false,
                            error = null,
                        )

                    val startPositionMs = if (resume) resumePositionSource?.resumePositionMs(video.id) ?: 0L else 0L
                    val localCopyPath = localCopySource?.localCopyPath(video.id)
                    if (localCopyPath != null) {
                        if (shouldAbortServicePlaybackLoad(video.id, reason, checkpoint = "local-copy")) {
                            return@launch
                        }
                        setAutoplayCandidates(sourceVideoId = video.id, videos = emptyList(), enabled = autoplayEnabled)
                        val local = localCaptionSource?.captionsFor(video.id, localCopyPath)
                        if (shouldAbortServicePlaybackLoad(video.id, reason, checkpoint = "local-captions")) {
                            return@launch
                        }
                        playLocalFile(
                            videoId = video.id,
                            filePath = localCopyPath,
                            savedSegments = null,
                            preservePosition = startPositionMs.takeIf { it > 0L },
                            subtitles = local?.captions.orEmpty(),
                        )
                        local?.offsetMs?.takeIf { it != 0L }?.let(::setSubtitleOffset)
                        if (resumeInAudioOnly) {
                            audioOnlyMode.applyStreams(true)
                            setVideoTracksDisabled(true)
                        }
                        play()
                        autoNextLog("playVideoFromServiceLayer played download video=${video.id} reason=$reason")
                        return@launch
                    }

                    val extractionDeferred =
                        async(Dispatchers.IO) {
                            try {
                                withTimeoutOrNull(25000L) {
                                    io.github.aedev.flow.player.stream.InnerTubeVideoStreamExtractor
                                        .extract(video.id)
                                }
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                null
                            }
                        }

                    val extraction =
                        extractionDeferred.await() ?: run {
                            autoNextLog("playVideoFromServiceLayer extraction failed video=${video.id}")
                            if (io.github.aedev.flow.player.stream.InnerTubeVideoStreamExtractor
                                    .isGone(video.id) && hasNext()
                            ) {
                                // Posted so this job has finished and cleared itself before the next one starts.
                                mainHandler.post { playNext(loadStreamsInPlayer = true) }
                                return@launch
                            }
                            _playerState.value =
                                _playerState.value.copy(
                                    isBuffering = false,
                                    error = appContext?.getString(io.github.aedev.flow.R.string.error_unable_to_load_next_video).orEmpty(),
                                )
                            releaseAdvanceWakeLock()
                            return@launch
                        }
                    if (shouldAbortServicePlaybackLoad(video.id, reason, checkpoint = "streams-resolved")) {
                        return@launch
                    }
                    val enrichedVideo = InnerTubeVideoMapper.videoFromResult(video.id, extraction, fallback = video)
                    GlobalPlayerState.setCurrentVideo(enrichedVideo)
                    startBackgroundService(
                        videoId = enrichedVideo.id,
                        title = enrichedVideo.title,
                        channel = enrichedVideo.channelName,
                        thumbnail = enrichedVideo.thumbnailUrl,
                    )
                    setAutoplayCandidates(
                        sourceVideoId = enrichedVideo.id,
                        videos = visibleRelatedCandidates(enrichedVideo.id),
                        enabled = autoplayEnabled,
                    )

                    val committed =
                        prepareExtractedStreams(
                            videoId = enrichedVideo.id,
                            extracted = extraction,
                            startPositionMs = startPositionMs,
                            keepAudioOnly = resumeInAudioOnly,
                            beforeCommit = { !shouldAbortServicePlaybackLoad(video.id, reason, checkpoint = "before-commit") },
                        )
                    if (!committed) return@launch
                    play()
                    autoNextLog("playVideoFromServiceLayer loaded video=${video.id} reason=$reason")
                } catch (e: CancellationException) {
                    Log.d(TAG, "Service-layer playback cancelled for ${video.id} ($reason)")
                    autoNextLog("playVideoFromServiceLayer cancelled video=${video.id} reason=$reason")
                    releaseAdvanceWakeLock()
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Service-layer playback failed for ${video.id}", e)
                    autoNextLog(
                        "playVideoFromServiceLayer failed video=${video.id} reason=$reason " +
                            "error=${e.javaClass.simpleName}:${e.message}",
                    )
                    _playerState.value =
                        _playerState.value.copy(
                            isBuffering = false,
                            error =
                                e.message ?: appContext?.getString(io.github.aedev.flow.R.string.error_unable_to_load_next_video).orEmpty(),
                        )
                    releaseAdvanceWakeLock()
                } finally {
                    autoplayJob = null
                }
            }
    }

    /**
     * Turns an extraction into the viewer's preferred streams and prepares them at [startPositionMs].
     * Shared by background advances and denied-stream reloads, so both pick streams the same way.
     * False when [beforeCommit] declines, or there is no context to read preferences from.
     */
    private suspend fun prepareExtractedStreams(
        videoId: String,
        extracted: InnerTubeVideoStreamExtractor.VideoExtractionResult,
        startPositionMs: Long,
        keepAudioOnly: Boolean,
        beforeCommit: () -> Boolean = { true },
    ): Boolean {
        val context = appContext ?: return false
        val prefs = PlayerPreferences(context)
        val preferredQuality =
            if (NetworkState.isOnWifi(context)) {
                prefs.defaultQualityWifi.first()
            } else {
                prefs.defaultQualityCellular.first()
            }
        val preferredAudioLanguage = prefs.preferredAudioLanguage.first()
        val preferredSubtitleLanguage = prefs.preferredSubtitleLanguage.first()
        val preferredCodecKey = prefs.videoCodecPriority.first()
        val limitFrameRate = prefs.limitFrameRate30.first()
        val extraction =
            SabrSessionQuality.extraction(
                context,
                FrameRateLimit.extraction(extracted, limitFrameRate, preferredCodecKey),
                preferredQuality,
                limitFrameRate,
                preferredCodecKey,
            )
        val mergedVideoStreams =
            io.github.aedev.flow.player.stream.InnerTubeStreamBridge
                .convertVideoFormats(extraction.videoFormats)
        val mergedAudioStreams =
            io.github.aedev.flow.player.stream.InnerTubeStreamBridge
                .convertAudioFormats(extraction.audioFormats, stable = stableVolume)
        Log.d(
            TAG,
            "Extracted streams for $videoId: ${mergedVideoStreams.size} video, " +
                "${mergedAudioStreams.size} audio (client=${extraction.usedClient.clientName})",
        )

        val selected =
            ServicePlaybackStreamSelector.selectStreams(
                videoCandidates = mergedVideoStreams,
                audioCandidatesAll = mergedAudioStreams,
                preferredQuality = preferredQuality,
                preferredAudioLanguage = preferredAudioLanguage,
                preferredCodecKey = preferredCodecKey,
                offered = VideoDecoderSupport::offers,
            )
        if (!beforeCommit()) return false
        setStreams(
            videoId = videoId,
            videoStream = selected.first,
            audioStream = selected.second,
            videoStreams = mergedVideoStreams,
            audioStreams = mergedAudioStreams,
            subtitles =
                CaptionTrackResolver
                    .resolve(
                        extraction.playerResponse,
                        translateTo = preferredSubtitleLanguage,
                    ),
            durationSeconds = InnerTubeVideoMapper.durationSeconds(extraction),
            dashManifestUrl =
                extraction.takeIf { it.isLive }?.let { LiveSegmentSessions.open(videoId, it.playerResponse) }
                    ?: extraction.liveDashUrl,
            hlsUrl = extraction.liveHlsUrl,
            streamType = InnerTubeVideoMapper.streamType(extraction),
            startPosition = startPositionMs,
            sabrInfo = extraction.sabrInfo,
            itVideoFormats = extraction.videoFormats,
            itAudioFormats = extraction.audioFormats,
            preferredVideoCodec = preferredCodecKey,
            keepAudioOnly = keepAudioOnly,
            liveDvrEnabled = extraction.playerResponse.videoDetails?.isLiveDvrEnabled != false,
            livePegRule = LivePegPolicy.ruleFor(extraction.playerResponse),
        )
        return true
    }

    fun relatedCandidatesFor(videoId: String): List<Video> =
        relatedCandidatesSnapshot.takeIf { it.sourceVideoId == videoId }?.videos.orEmpty()

    private fun shouldAbortServicePlaybackLoad(
        videoId: String,
        reason: String,
        checkpoint: String,
    ): Boolean {
        val decision =
            ServicePlaybackLoadPolicy.decide(
                requestedVideoId = videoId,
                playerVideoId = _playerState.value.currentVideoId,
                globalVideoId = GlobalPlayerState.currentVideo.value?.id,
                isPreparedForRequestedVideo = isPreparedForPlayback(videoId),
            )
        if (decision == ServicePlaybackCommitDecision.COMMIT) return false

        autoNextLog(
            "playVideoFromServiceLayer skipped video=$videoId reason=$reason " +
                "checkpoint=$checkpoint decision=$decision",
        )
        releaseAdvanceWakeLock()
        return true
    }

    private data class RelatedCandidatesSnapshot(
        val sourceVideoId: String? = null,
        val videos: List<Video> = emptyList(),
    )

    /**
     * A preloaded video's related list is read once it plays, not when it is preloaded: most
     * preloads are never reached, and each read is a whole watch response held in memory (#2204).
     */
    private fun loadAutoplayCandidates(videoId: String) {
        scope.launch {
            val related =
                try {
                    visibleRelatedCandidates(videoId)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Related videos for $videoId not loaded", e)
                    return@launch
                }
            if (currentVideoId == videoId) setAutoplayCandidates(videoId, related, autoplayEnabled)
        }
    }

    private suspend fun visibleRelatedCandidates(videoId: String): List<Video> {
        val repository = YouTubeRepository.getInstance()
        val page = WatchRelatedPages(repository).firstPage(videoId)
        val candidates = page?.videos ?: repository.getRelatedCandidates(videoId)
        return withContext(Dispatchers.Default) {
            PlayerRelatedVideosPolicy.upNextFirst(
                PlayerRelatedVideosPolicy.sanitizeHidden(videoId, candidates, feedExclusionsSource, watchedSuggestionsSource),
                page?.upNextVideoId,
            )
        }
    }

    private suspend fun resolveStreamsForVideo(
        video: Video,
        context: Context,
    ): ResolvedStreamData? =
        coroutineScope {
            val extractionDeferred =
                async(Dispatchers.IO) {
                    try {
                        withTimeoutOrNull(25000L) {
                            io.github.aedev.flow.player.stream.InnerTubeVideoStreamExtractor
                                .extract(video.id)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                }
            val prefs = PlayerPreferences(context)
            val preferredQuality =
                if (NetworkState.isOnWifi(
                        context,
                    )
                ) {
                    prefs.defaultQualityWifi.first()
                } else {
                    prefs.defaultQualityCellular.first()
                }
            val preferredAudioLanguage = prefs.preferredAudioLanguage.first()
            val preferredSubtitleLanguage = prefs.preferredSubtitleLanguage.first()
            val preferredCodecKey = prefs.videoCodecPriority.first()
            val limitFrameRate = prefs.limitFrameRate30.first()
            val extraction =
                SabrSessionQuality.extraction(
                    context,
                    FrameRateLimit.extraction(extractionDeferred.await() ?: return@coroutineScope null, limitFrameRate),
                    preferredQuality,
                    limitFrameRate,
                    preferredCodecKey,
                )
            val enrichedVideo = InnerTubeVideoMapper.videoFromResult(video.id, extraction, fallback = video)
            val mergedVideoStreams =
                io.github.aedev.flow.player.stream.InnerTubeStreamBridge
                    .convertVideoFormats(extraction.videoFormats)
            val mergedAudioStreams =
                io.github.aedev.flow.player.stream.InnerTubeStreamBridge
                    .convertAudioFormats(extraction.audioFormats, stable = stableVolume)
            val selected =
                ServicePlaybackStreamSelector.selectStreams(
                    videoCandidates = mergedVideoStreams,
                    audioCandidatesAll = mergedAudioStreams,
                    preferredQuality = preferredQuality,
                    preferredAudioLanguage = preferredAudioLanguage,
                    preferredCodecKey = preferredCodecKey,
                    offered = VideoDecoderSupport::offers,
                )
            ResolvedStreamData(
                enrichedVideo = enrichedVideo,
                videoStream = selected.first,
                audioStream = selected.second.atAudioQuality(mergedAudioStreams, resolvedAudioQuality()),
                videoStreams = mergedVideoStreams,
                audioStreams = mergedAudioStreams,
                subtitles =
                    CaptionTrackResolver
                        .resolve(
                            extraction.playerResponse,
                            translateTo = preferredSubtitleLanguage,
                        ),
                durationSeconds = InnerTubeVideoMapper.durationSeconds(extraction),
                dashManifestUrl = extraction.liveDashUrl,
                streamType = InnerTubeVideoMapper.streamType(extraction),
                preferredCodec = preferredCodecKey,
                itVideoFormats = extraction.videoFormats,
                itAudioFormats = extraction.audioFormats,
                extraction = extraction,
            )
        }

    private fun nextPreloadTarget(): PreloadTarget? {
        if (autoplayCountdownSeconds > 0 || writingHold) return null
        val fromQueue = hasNext()
        val nextVideo =
            when {
                fromQueue -> if (queueAutoplayEnabled) queue.nextVideo() else null
                autoplayEnabled && autoplayCandidates.isNotEmpty() -> autoplayCandidates.first()
                else -> null
            } ?: return null
        if (nextVideo.isLive || nextVideo.isUpcoming) return null
        return PreloadTarget(nextVideo, fromQueue)
    }

    private fun promotePreloadedItem() {
        val pre = preload.consume() ?: return
        autoNextLog("promotePreloadedItem ${pre.data.enrichedVideo.id} fromQueue=${pre.fromQueue}")
        val data = pre.data
        // Before the id changes: the watch page's load for it starts from that change.
        data.extraction?.let { InnerTubeVideoStreamExtractor.handOffPromoted(data.enrichedVideo.id, it) }
        Log.d(TAG, "Gapless: promoting auto-advanced item ${data.enrichedVideo.id} (fromQueue=${pre.fromQueue})")

        mediaLoader?.releaseSabr()
        currentSabrInfo = null
        sabrPreferred = false

        if (pre.fromQueue) {
            queue.nextIndex()?.let { nextIndex -> queue.moveTo(nextIndex) }
        } else {
            autoplayCandidates = autoplayCandidates.filter { it.id != data.enrichedVideo.id }
        }

        innerTubeVideoFormats = data.itVideoFormats
        innerTubeAudioFormats = data.itAudioFormats
        currentDurationSeconds = data.durationSeconds
        currentDashManifestUrl = data.dashManifestUrl
        currentHlsUrl = null
        currentIsLiveStream = false
        pendingInitialLiveEdgeSeek = false
        currentVideoId = data.enrichedVideo.id

        availableVideoStreams = StreamProcessor.processVideoStreams(data.videoStreams)
        availableAudioStreams = StreamProcessor.processAudioStreams(data.audioStreams, resolvedAudioQuality())
        castAudioStreams = data.audioStreams
        subtitleTracks.load(data.enrichedVideo.id, StreamProcessor.processCaptions(data.subtitles), acceptsEmbedded = false)
        resetSubtitleDelayFor(data.enrichedVideo.id)
        val ladder = AdaptiveLadder.forPreload(data.videoStream, autoLadderStreams(availableVideoStreams), data.preferredCodec)
        currentVideoStream = data.videoStream ?: ladder.lastOrNull() ?: availableVideoStreams.firstOrNull()
        currentAudioStream = data.audioStream
        applySubtitleTrackSelection()

        qualityManager?.resetForNewVideo()
        qualityManager?.setAvailableStreams(availableVideoStreams)
        qualityManager?.preferredCodecKey = data.preferredCodec
        qualityManager?.isDashSource = !currentDashManifestUrl.isNullOrEmpty()
        qualityManager?.setCurrentStream(currentVideoStream)
        qualityManager?.setActiveLadder(if (AdaptiveDashManifest.build(ladder, data.durationSeconds) != null) ladder else emptyList())
        if (data.videoStream != null) {
            qualityManager?.setManualMode(VideoCodecUtils.qualityHeightFromStream(data.videoStream))
        }

        playbackTracker?.reset()
        startPlaybackTracker()

        sponsorBlockHandler?.reset()
        sponsorBlockHandler?.loadSegments(data.enrichedVideo.id)

        GlobalPlayerState.setCurrentVideo(data.enrichedVideo)
        startBackgroundService(
            videoId = data.enrichedVideo.id,
            title = data.enrichedVideo.title,
            channel = data.enrichedVideo.channelName,
            thumbnail = data.enrichedVideo.thumbnailUrl,
        )
        setAutoplayCandidates(data.enrichedVideo.id, emptyList(), autoplayEnabled)
        loadAutoplayCandidates(data.enrichedVideo.id)

        val isAutoMode = data.videoStream == null
        _playerState.value =
            _playerState.value.copy(
                currentVideoId = data.enrichedVideo.id,
                sourceVideoAspectRatio = resolveSourceVideoAspectRatio(),
                isBuffering = false,
                isPlaying = player?.isPlaying ?: false,
                playWhenReady = player?.playWhenReady ?: true,
                hasEnded = false,
                isPrepared = true,
                error = null,
                effectiveQuality =
                    currentVideoStream
                        ?.let(VideoCodecUtils::qualityHeightFromStream)
                        ?.let(QualityManager::normalizeQualityHeight)
                        ?: 0,
                availableQualities = buildAvailableQualityOptions(),
                availableAudioTracks = StreamProcessor.toAudioTrackOptions(availableAudioStreams),
                availableSubtitles = subtitleTracks.options,
                selectedSubtitleUrl = subtitleTracks.selected?.url,
                currentQuality =
                    if (isAutoMode) {
                        0
                    } else {
                        currentVideoStream
                            ?.let(VideoCodecUtils::qualityHeightFromStream)
                            ?.let(QualityManager::normalizeQualityHeight)
                            ?: 0
                    },
                currentQualityKey = if (isAutoMode) null else currentVideoStream?.content?.takeIf { it.isNotBlank() },
                currentAudioTrack = StreamProcessor.indexOfAudioTrack(availableAudioStreams, currentAudioStream),
                isLive = false,
                isAtLiveEdge = false,
                liveDurationMs = 0L,
            )
        updateQueueState()
        _autoAdvanceEvent.tryEmit(Unit)

        player?.let { p ->
            val idx = p.currentMediaItemIndex
            for (i in idx - 1 downTo 0) {
                runCatching { p.removeMediaItem(i) }
            }
        }

        preload.restartAfterAdvance()
    }

    // ===== Playback Controls =====

    fun play() {
        startPausedVideoId = null
        if (audioOnlyMode.needsVideoRestore) {
            restoreVideoOutput()
        }
        val p = player ?: return
        if (reloadClearedMediaIfNeeded(playWhenReadyOverride = true)) return
        if (p.playbackState == Player.STATE_IDLE) {
            if (p.mediaItemCount > 0) {
                Log.d(TAG, "play(): player IDLE with media — calling prepare()")
                p.prepare()
            }
        }
        p.play()
    }

    fun recoverClearedMediaAfterForeground(): Boolean = reloadClearedMediaIfNeeded(automatic = true)

    /** Reloads an emptied player at its saved place, without extracting the video again. */
    fun retryClearedMedia(): Boolean = reloadClearedMediaIfNeeded(playWhenReadyOverride = true)

    private fun reloadClearedMediaIfNeeded(
        playWhenReadyOverride: Boolean? = null,
        automatic: Boolean = false,
    ): Boolean {
        val p = player ?: return false
        // Empty is the signal, not IDLE: a prepare() on an emptied player moves it to ENDED.
        if (p.mediaItemCount > 0) return false
        val recovery = clearedMediaRecoveryState.pendingFor(currentVideoId) ?: return false
        if (automatic && !recovery.restoresOnForeground) return false
        val resumePosition = recovery.positionMs.takeIf { it > 0L }
        val shouldPlay = playWhenReadyOverride ?: recovery.playWhenReady
        Log.w(
            TAG,
            "reloadClearedMedia: reloading ${recovery.videoId} " +
                "(resumePos=$resumePosition playWhenReady=$shouldPlay local=${recovery.localFilePath != null})",
        )
        val loaded =
            loadMediaInternal(
                videoStream = currentVideoStream,
                audioStream = currentAudioStream,
                preservePosition = resumePosition,
                localFilePath = recovery.localFilePath,
                playWhenReady = shouldPlay,
            )
        if (loaded) {
            clearedMediaRecoveryState.complete(recovery)
        }
        return loaded
    }

    fun pause() = player?.pause()

    /**
     * Nudges the playhead one frame.
     *
     * Only while paused: stepping a running player just fights playback. VOD seeks are
     * CLOSEST_SYNC, which would snap back to the same keyframe every time, so the step is made
     * EXACT and the parameter restored afterwards. Stepping backwards is slower than forwards
     * because it decodes forward from the preceding keyframe, which on YouTube can be seconds back.
     */
    fun stepFrame(forward: Boolean) {
        val p = player ?: return
        if (p.isPlaying || currentIsLiveStream || p.isCurrentMediaItemLive) return
        val target =
            FrameStepPolicy.stepTarget(
                positionMs = p.currentPosition,
                durationMs = p.duration,
                frameRate = p.videoFormat?.frameRate,
                forward = forward,
            ) ?: return
        p.setSeekParameters(SeekParameters.EXACT)
        p.seekTo(target)
        p.setSeekParameters(SeekParameters.CLOSEST_SYNC)
    }

    /**
     * VOD seeks snap to the closest keyframe, which can land after a chapter start or a linked
     * timestamp, so jumps to a named moment pass [exact] (#2149).
     */
    fun seekTo(
        position: Long,
        exact: Boolean = false,
    ) {
        val p = player ?: return
        val isLive = currentIsLiveStream || p.isCurrentMediaItemLive
        if (!isLive && !scrubPreviewing && skipSegmentAt(position)) return
        val target = resolveSeekTarget(p, position)
        val isEndBoundary = !isLive && isEndBoundarySeek(position, p.duration)
        val exactVod = !isLive && (isEndBoundary || exact)
        if (isLive || exactVod) {
            p.setSeekParameters(SeekParameters.EXACT)
        }
        if (isLive) {
            markLiveDisplaySeek(target)
        }
        p.seekTo(target)
        if (isLive) {
            updateLiveEdgeState(p)
        } else if (exactVod) {
            p.setSeekParameters(SeekParameters.CLOSEST_SYNC)
        }
    }

    private fun skipSegmentAt(position: Long): Boolean {
        val segmentEnd = sponsorBlockHandler?.skipTargetForSeek(position) ?: return false
        skipToSegmentEnd(segmentEnd)
        return true
    }

    fun skipToSegmentEnd(endPositionMs: Long) {
        val p = player ?: return
        val isLive = currentIsLiveStream || p.isCurrentMediaItemLive
        val target = resolveSeekTarget(p, endPositionMs)
        p.setSeekParameters(SeekParameters.EXACT)
        if (isLive) {
            markLiveDisplaySeek(target)
        }
        p.seekTo(target)
        if (isLive) {
            updateLiveEdgeState(p)
        } else {
            p.setSeekParameters(SeekParameters.CLOSEST_SYNC)
        }
    }

    fun seekToLiveTimeline(position: Long) {
        val p = player ?: return
        if (_playerState.value.isSeekLocked) return
        val isLive = currentIsLiveStream || p.isCurrentMediaItemLive
        val target = resolveSeekTarget(p, position)
        if (isLive) {
            p.setSeekParameters(SeekParameters.EXACT)
            markLiveDisplaySeek(target)
        }
        p.seekTo(target)
        if (isLive) {
            updateLiveEdgeState(p)
        }
    }

    private fun resolveSeekTarget(
        player: ExoPlayer,
        requestedPositionMs: Long,
    ): Long =
        seekTarget(
            requestedPositionMs = requestedPositionMs,
            durationMs = player.duration,
            isLive = currentIsLiveStream || player.isCurrentMediaItemLive,
            lengthSeconds = currentDurationSeconds,
        )

    fun seekToLiveEdge(resetSpeed: Boolean = true) {
        val p = player ?: return
        if (resetSpeed) {
            setPlaybackSpeed(1.0f)
        }
        if (p.currentMediaItem != null) {
            p.seekToDefaultPosition(p.currentMediaItemIndex)
        } else {
            p.seekToDefaultPosition()
        }
        val liveEdgePosition =
            p.duration
                .takeIf { it > 0L && it != C.TIME_UNSET }
                ?: p.currentPosition.coerceAtLeast(0L)
        markLiveDisplaySeek(liveEdgePosition)
        updateLiveEdgeState(p)
    }

    private fun pegToLiveAfterStall(exoPlayer: ExoPlayer) {
        val behindLiveMs = LiveEdgePolicy.behindLiveMs(exoPlayer.duration, exoPlayer.currentPosition)
        if (!LivePegPolicy.shouldPeg(livePegRule, behindLiveMs)) return
        autoNextLog("live stall left playback ${behindLiveMs}ms behind on a stream without DVR -> seekToLiveEdge")
        seekToLiveEdge(resetSpeed = false)
    }

    private fun markLiveDisplaySeek(positionMs: Long) {
        liveSessionLog.onSeek()
        pendingLiveDisplaySeekPositionMs = positionMs.coerceAtLeast(0L)
        pendingLiveDisplaySeekAtMs = SystemClock.elapsedRealtime()
    }

    fun consumeRecentLiveDisplaySeek(maxAgeMs: Long = 2_000L): Long? {
        val position = pendingLiveDisplaySeekPositionMs ?: return null
        if (SystemClock.elapsedRealtime() - pendingLiveDisplaySeekAtMs > maxAgeMs) {
            pendingLiveDisplaySeekPositionMs = null
            return null
        }
        pendingLiveDisplaySeekPositionMs = null
        return position
    }

    fun setScrubbingModeEnabled(enabled: Boolean) {
        scrubPreviewing = enabled
        player?.let { p ->
            val isLive = currentIsLiveStream || p.isCurrentMediaItemLive
            p.setSeekParameters(
                if (enabled || isLive) SeekParameters.EXACT else SeekParameters.CLOSEST_SYNC,
            )
        }
    }

    /** A drag previews every frame it crosses, so only the seek on release may skip a segment. */
    fun finishScrubPreview() {
        scrubPreviewing = false
    }

    /** Where a seek to [position] ends up, for a seek bar that holds its value until the player arrives. */
    fun seekLandingFor(position: Long): Long {
        if (currentIsLiveStream || player?.isCurrentMediaItemLive == true) return position
        return sponsorBlockHandler?.seekLandingFor(position) ?: position
    }

    fun replay() {
        // The countdown keeps running behind a replay otherwise and switches video mid-way through it.
        if (autoplayCountdownController.stop()) releaseAdvanceWakeLock()
        player?.let { exoPlayer ->
            if (exoPlayer.currentMediaItem != null) {
                exoPlayer.seekToDefaultPosition(exoPlayer.currentMediaItemIndex)
            } else {
                exoPlayer.seekTo(0L)
            }
            _playerState.value = _playerState.value.copy(hasEnded = false)
            exoPlayer.play()
        }
    }

    fun toggleLoop(enabled: Boolean) {
        manualLoopEnabled = enabled
        updateEffectiveLoopState()
    }

    private fun updateEffectiveLoopState() {
        if (!isOnMainThread()) {
            mainHandler.post { updateEffectiveLoopState() }
            return
        }
        val looping = manualLoopEnabled || globalLoopEnabled
        if (_playerState.value.isLooping == looping) return
        _playerState.value = _playerState.value.copy(isLooping = looping)
        // The next video may already be appended; left there, the player plays into it instead of ending (#1912).
        if (looping) preload.clear() else preload.schedule()
    }

    fun stop() {
        reportPlace()
        autoplayJob?.cancel()
        autoplayJob = null
        releaseAdvanceWakeLock()
        preload.clear()
        currentLocalFilePath = null
        clearedMediaRecoveryState.clear()
        audioOnlyMode.reset()
        pendingInitialLiveEdgeSeek = false
        setVideoTracksDisabled(false)
        updateLivePlaybackMode(isLive = false)
        playbackTracker?.stop()
        player?.stop()
        player?.clearMediaItems()
        qualityManager?.resetForNewVideo()
        _playerState.value =
            _playerState.value.copy(
                isPlaying = false,
                playWhenReady = false,
                isBuffering = false,
                isPrepared = false,
                hasEnded = false,
                currentVideoId = null,
                liveDurationMs = 0L,
            )
    }

    fun getPlayer(): ExoPlayer? = player

    internal fun statsReadings(): PlayerStatsReadings =
        PlayerStatsReadings(
            bandwidthBitsPerSecond = bandwidthMeter?.bitrateEstimate ?: 0L,
            decoderName = analyticsLogger?.activeDecoderName,
            gainDb = audioFeaturesManager?.appliedLoudnessDb,
            surfaceFrame = surfaceManager?.getSurfaceHolder()?.surfaceFrame,
        )

    fun getCastVideoStreams(): List<VideoStream> = availableVideoStreams

    fun getCastAudioStreams(): List<AudioStream> = StreamProcessor.streamsOfTrack(castAudioStreams, currentAudioStream)

    fun getCurrentPosition(): Long = player?.currentPosition ?: 0L

    /** The live segment under a seek bar [positionMs], while a live stream plays from its segments. */
    fun liveSegmentAt(positionMs: Long): LiveSegmentPosition? {
        if (!LiveSegmentSessions.isSessionUri(currentDashManifestUrl)) return null
        val session = LiveSegmentSessions.forVideo(currentVideoId) ?: return null
        val p = player ?: return null
        val timeline = p.currentTimeline
        if (timeline.isEmpty) return null
        val window = timeline.getWindow(p.currentMediaItemIndex, Timeline.Window())
        return session.clock.segmentAt(window.positionInFirstPeriodUs, positionMs)
    }

    fun getDuration(): Long = player?.duration ?: 0L

    fun isPlaying(): Boolean = player?.isPlaying ?: false

    fun isPreparedForPlayback(videoId: String): Boolean {
        val p = player ?: return false
        val state = _playerState.value
        return state.currentVideoId == videoId &&
            state.isPrepared &&
            p.currentMediaItem != null &&
            p.playbackState != Player.STATE_IDLE
    }

    fun hasAbandonedPlayback(): Boolean = errorHandler?.hasGivenUp() == true || denialReloads.hasGivenUpOn(currentVideoId)

    private fun resolveSourceVideoAspectRatio(): Float? {
        val innerTubeDimensions =
            innerTubeVideoFormats
                .asSequence()
                .filterNot { it.isAudio }
                .mapNotNull { format ->
                    val width = format.width ?: return@mapNotNull null
                    val height = format.height ?: return@mapNotNull null
                    width to height
                }
        val extractedDimensions =
            availableVideoStreams
                .asSequence()
                .map { stream -> stream.width to stream.height }
        return sourceVideoAspectRatio((innerTubeDimensions + extractedDimensions).asIterable())
    }

    private fun buildAvailableQualityOptions(): List<QualityOption> {
        val directOptions = qualityManager?.buildQualityOptions().orEmpty()
        val autoOptions = directOptions.filter { it.height == 0 }
        val playableOptions = directOptions.filter { it.height != 0 }
        val existingKeys =
            playableOptions
                .map { VideoCodecUtils.streamSizeKey(it.height, it.codecKey) }
                .toHashSet()

        val sabrOptions =
            if (currentSabrInfo != null) {
                sabrVideoFormats()
                    .filter { !it.isAudio && it.itag > 0 }
                    .filter { VideoDecoderSupport.offers(VideoCodecUtils.codecKeyFromMimeType(it.mimeType)) }
                    .groupBy {
                        VideoCodecUtils.streamSizeKey(
                            qualityHeightFromFormat(it),
                            VideoCodecUtils.codecKeyFromMimeType(it.mimeType),
                        )
                    }.values
                    .mapNotNull { formats ->
                        val best = formats.maxByOrNull { it.averageBitrate ?: it.bitrate } ?: return@mapNotNull null
                        val height = qualityHeightFromFormat(best)
                        val codecKey = VideoCodecUtils.codecKeyFromMimeType(best.mimeType)
                        if (VideoCodecUtils.streamSizeKey(height, codecKey) in existingKeys) return@mapNotNull null
                        QualityOption(
                            height = height,
                            label =
                                "${VideoCodecUtils.qualityLabelWithFrameRate(height, best.fps ?: 0)} " +
                                    VideoCodecUtils.codecLabelFromKey(codecKey),
                            bitrate = (best.averageBitrate ?: best.bitrate).toLong(),
                            codecKey = codecKey,
                            streamKey = "$SABR_QUALITY_KEY_PREFIX${best.itag}",
                            isHdr = best.colorInfo?.isHdr == true,
                        )
                    }
            } else {
                emptyList()
            }

        val auto = autoOptions.ifEmpty { listOf(QualityOption(height = 0, label = "Auto", bitrate = 0L)) }
        val sortedOptions =
            (playableOptions + sabrOptions).sortedWith(
                compareByDescending<QualityOption> { it.height }
                    .thenBy { VideoCodecUtils.playbackCodecRank(it.codecKey) }
                    .thenByDescending { it.bitrate },
            )
        return auto + sortedOptions
    }

    private fun sabrVideoFormats(): List<PlayerResponse.StreamingData.Format> =
        innerTubeVideoFormats.ifEmpty { currentSabrInfo?.videoFormats.orEmpty() }

    private fun isSabrSessionOnly(): Boolean =
        !currentIsLiveStream && innerTubeVideoFormats.isEmpty() && currentSabrInfo?.videoFormats?.isNotEmpty() == true

    private fun isSabrSessionStalled(): Boolean =
        isSabrSessionOnly() && player?.let { it.playbackState == Player.STATE_BUFFERING && it.playWhenReady } == true

    private fun downshiftSabrSession(): Boolean {
        val info = currentSabrInfo ?: return false
        val throughput = mediaLoader?.getActiveSabrOrchestrator()?.measuredThroughputBps ?: 0L
        val target =
            SabrSessionQuality.downshift(info.videoFormats, info.videoItag, throughput, SabrSessionQuality::decodableForAuto)
                ?: return false
        val height = qualityHeightFromFormat(target)
        Log.w(TAG, "SABR stalled on itag=${info.videoItag} at ${throughput / 1000} kbps; dropping to ${height}p (itag=${target.itag})")
        return switchSabrVideo(target, height, "$SABR_QUALITY_KEY_PREFIX${target.itag}")
    }

    private fun switchSabrQuality(option: QualityOption): Boolean {
        val streamKey = option.streamKey ?: return false
        val itag = streamKey.removePrefix(SABR_QUALITY_KEY_PREFIX).toIntOrNull() ?: return false
        val format = sabrVideoFormats().firstOrNull { it.itag == itag && !it.isAudio }
        if (format == null) {
            Log.w(TAG, "No SABR video format found for itag=$itag")
            return false
        }
        sabrStall.pinned = true
        Log.d(TAG, "Switching SABR quality to ${option.label} (itag=$itag)")
        return switchSabrVideo(format, option.height, streamKey)
    }

    private fun switchSabrVideo(
        format: PlayerResponse.StreamingData.Format,
        height: Int,
        streamKey: String,
    ): Boolean {
        val baseSabr = currentSabrInfo ?: return false
        val position = player?.currentPosition ?: 0L
        val shouldPlay = player?.playWhenReady ?: true
        currentSabrInfo =
            baseSabr.copy(
                videoItag = format.itag,
                videoLmt = format.lastModified ?: 0L,
                videoXtags = format.xtags.orEmpty(),
                videoHeight = format.height ?: 0,
                videoMimeType = format.mimeType,
                durationMs = format.approxDurationMs?.toLongOrNull() ?: baseSabr.durationMs,
            )

        _playerState.value =
            _playerState.value.copy(
                currentQuality = height,
                effectiveQuality = height,
                currentQualityKey = streamKey,
                isBuffering = true,
            )

        scope.launch {
            mediaLoader?.releaseSabr()
            player?.stop()
            player?.clearMediaItems()
            val loaded = loadMediaInternal(currentVideoStream, currentAudioStream, position)
            if (loaded) {
                player?.playWhenReady = shouldPlay
            }
        }
        return true
    }

    private fun qualityHeightFromFormat(format: PlayerResponse.StreamingData.Format): Int =
        VideoCodecUtils.qualityHeightFromFormat(format.qualityLabel, format.height ?: format.width ?: 0)

    // ===== Quality & Audio Management =====

    fun switchQualityByHeight(height: Int) =
        if (currentIsLiveStream) {
            switchLiveQuality(height)
        } else {
            qualityManager?.switchQualityByHeight(height, qualitySwitchPositionMs())
        }

    fun switchQuality(height: Int) = switchQualityByHeight(height)

    fun switchQuality(option: QualityOption): Boolean? {
        if (option.streamKey?.startsWith(SABR_QUALITY_KEY_PREFIX) == true) {
            return switchSabrQuality(option)
        }
        if (currentIsLiveStream) return switchLiveQuality(option.height)
        return qualityManager?.switchQuality(option, qualitySwitchPositionMs())
    }

    private fun updateLiveQualityOptions(tracks: Tracks) {
        val heightToFps = HashMap<Int, Int>()
        var portrait = false
        tracks.groups
            .asSequence()
            .filter { it.type == C.TRACK_TYPE_VIDEO }
            .forEach { group ->
                for (i in 0 until group.length) {
                    val format = group.getTrackFormat(i)
                    val height = VideoCodecUtils.qualityClass(format.width, format.height).takeIf { it > 0 } ?: continue
                    if (format.height > format.width && format.width > 0) portrait = true
                    val fps = if (format.frameRate > 0f) format.frameRate.toInt() else 0
                    heightToFps[height] = maxOf(heightToFps[height] ?: 0, fps)
                }
            }
        val heights = heightToFps.keys.sortedDescending()
        if (heights.isEmpty() || heights == liveQualityHeights) return
        liveQualityHeights = heights
        liveIsPortrait = portrait

        val options =
            listOf(QualityOption(height = 0, label = "Auto", bitrate = 0L)) +
                heights.map { h ->
                    val label = VideoCodecUtils.qualityLabelWithFrameRate(h, heightToFps[h] ?: 0)
                    QualityOption(height = h, label = label, bitrate = 0L, streamKey = "$LIVE_QUALITY_KEY_PREFIX$h")
                }
        val manualHeight =
            _playerState.value.currentQualityKey
                ?.removePrefix(LIVE_QUALITY_KEY_PREFIX)
                ?.toIntOrNull()
        _playerState.value = _playerState.value.copy(availableQualities = options)

        if (pendingLiveQualityHeight > 0 && manualHeight == null) {
            val target = LiveQualitySelection.snapToOffered(pendingLiveQualityHeight, heights) ?: return
            pendingLiveQualityHeight = 0
            Log.d(TAG, "Applying live quality: ${target}p (portrait=$liveIsPortrait)")
            switchLiveQuality(target, byUser = false)
        }
    }

    private fun applyLiveCodecPreference() {
        val selector = trackSelector ?: return
        selector.setParameters(
            selector
                .buildUponParameters()
                .setPreferredVideoMimeTypes(*VideoCodecUtils.preferredVideoMimeTypes(preferredVideoCodecKey))
                .build(),
        )
    }

    /** Leaves `effectiveQuality` to `onVideoSizeChanged`, which reports the frame actually decoded. */
    private fun switchLiveQuality(
        height: Int,
        byUser: Boolean = true,
    ): Boolean {
        val selector = trackSelector ?: return false
        val builder =
            selector
                .buildUponParameters()
                .setPreferredVideoMimeTypes(*VideoCodecUtils.preferredVideoMimeTypes(preferredVideoCodecKey))
        if (height <= 0) {
            builder
                .resetVideoSizeTo(videoSizeCap)
                .setForceHighestSupportedBitrate(false)
        } else {
            val (maxWidth, maxHeight) = LiveQualitySelection.maxVideoSize(height, liveIsPortrait)
            builder
                .setMinVideoSize(0, 0)
                .setMaxVideoSize(maxWidth, maxHeight)
                .setForceHighestSupportedBitrate(true)
        }
        selector.setParameters(builder.build())
        if (byUser) currentVideoId?.let { liveQualityPick = LiveQualityPick(it, height.coerceAtLeast(0)) }
        _playerState.value =
            _playerState.value.copy(
                currentQuality = if (height <= 0) 0 else height,
                currentQualityKey = if (height <= 0) null else "$LIVE_QUALITY_KEY_PREFIX$height",
            )
        return true
    }

    private fun publishLocalAudioTracks(tracks: Tracks) {
        val groups = LocalAudioTracks.groups(tracks)
        _playerState.value =
            _playerState.value.copy(
                availableAudioTracks = LocalAudioTracks.options(groups),
                currentAudioTrack = LocalAudioTracks.selectedIndex(groups),
            )
    }

    fun switchAudioTrack(index: Int) {
        if (LocalMediaIds.isLocal(currentVideoId)) {
            val p = player ?: return
            LocalAudioTracks.select(p.trackSelectionParameters, LocalAudioTracks.groups(p.currentTracks), index)?.let { chosen ->
                p.trackSelectionParameters = chosen
                _playerState.value = _playerState.value.copy(currentAudioTrack = index)
            }
            return
        }
        if (index in availableAudioStreams.indices) {
            currentAudioStream = availableAudioStreams[index]
            audioFeaturesManager?.onAudioStreamChanged(currentVideoId, currentAudioStream)
            val position = player?.currentPosition ?: 0L
            val wasPlaying = player?.isPlaying ?: false
            if (audioOnlyMode.isActive) {
                loadMediaInternal(null, currentAudioStream, audioOnly = true)
            } else {
                loadMediaInternal(currentVideoStream, currentAudioStream)
            }
            player?.seekTo(position)
            if (wasPlaying) player?.play()
            _playerState.value = _playerState.value.copy(currentAudioTrack = index)
        }
    }

    /**
     * Moves what is playing to the normal or DRC copy of the same track, from the formats this
     * video's response already listed: the SABR session asks GVS for the other copy's FormatId and a
     * direct stream reloads the other copy's URL, both at the current position.
     */
    private fun applyStableVolume(enabled: Boolean) {
        _playerState.value = _playerState.value.copy(isStableVolumeEnabled = enabled)
        if (stableVolume == enabled) return
        stableVolume = enabled
        if (currentIsLiveStream || currentLocalFilePath != null) return
        val audio = StableVolumeVariants.stream(currentAudioStream, innerTubeAudioFormats, enabled)
        val sabr = StableVolumeVariants.sabr(currentSabrInfo, innerTubeAudioFormats, enabled)
        if (audio === currentAudioStream && sabr == currentSabrInfo) return
        availableAudioStreams = StableVolumeVariants.streams(availableAudioStreams, innerTubeAudioFormats, enabled)
        castAudioStreams = StableVolumeVariants.streams(castAudioStreams, innerTubeAudioFormats, enabled)
        reloadWithAudio(audio, sabr)
    }

    /** The audio quality to load now: Auto depends on the network the device is on. */
    private fun resolvedAudioQuality(): MusicAudioQuality =
        videoAudioQuality.resolve(onWifi = appContext?.let(NetworkState::isOnWifi) ?: true)

    /** High keeps the stream the picker chose. */
    private fun AudioStream?.atAudioQuality(
        streams: List<AudioStream>,
        quality: MusicAudioQuality,
    ): AudioStream? = if (quality == MusicAudioQuality.HIGH) this else VideoAudioQuality.stream(this, streams, quality)

    /** Moves the video that is playing to the chosen audio quality, at the same place and in the same language. */
    private fun applyVideoAudioQuality(chosen: MusicAudioQuality) {
        if (videoAudioQuality == chosen) return
        videoAudioQuality = chosen
        if (preload.preloaded != null) {
            preload.clear()
            preload.request("audio-quality")
        }
        if (currentIsLiveStream || currentLocalFilePath != null) return
        if (innerTubeAudioFormats.isEmpty() && currentSabrInfo?.audioFormats.isNullOrEmpty()) return
        val quality = resolvedAudioQuality()
        val streams = InnerTubeStreamBridge.convertAudioFormats(innerTubeAudioFormats, stable = stableVolume)
        availableAudioStreams = StreamProcessor.processAudioStreams(streams.ifEmpty { availableAudioStreams }, quality)
        val audio = VideoAudioQuality.stream(currentAudioStream, streams, quality)
        val sabr = VideoAudioQuality.sabr(currentSabrInfo, innerTubeAudioFormats, quality, stableVolume)
        if (audio === currentAudioStream && sabr == currentSabrInfo) return
        reloadWithAudio(audio, sabr)
    }

    private fun reloadWithAudio(
        audio: AudioStream?,
        sabr: SabrStreamInfo?,
    ) {
        currentSabrInfo = sabr
        currentAudioStream = audio
        audioFeaturesManager?.onAudioStreamChanged(currentVideoId, audio)
        val p = player ?: return
        if (p.currentMediaItem == null) return
        val audioOnly = audioOnlyMode.isActive
        loadMediaInternal(
            videoStream = if (audioOnly) null else currentVideoStream,
            audioStream = audio,
            preservePosition = p.currentPosition,
            audioOnly = audioOnly,
            playWhenReady = p.playWhenReady,
        )
    }

    /** Shows the track whose option has [url], or turns captions off for null. */
    fun selectSubtitle(url: String?) {
        subtitleTracks.select(url)
        Log.d(TAG, "Subtitle selected: ${subtitleTracks.selected?.label}")
        publishSubtitles()
        applySubtitleTrackSelection()
    }

    /**
     * Shifts captions by [offsetMs] for the video that is playing: positive shows them later. The
     * track on screen is reloaded so a caption already showing moves too.
     */
    fun setSubtitleOffset(offsetMs: Long) {
        subtitleDelayVideoId = currentVideoId
        subtitleDelay.offsetUs = offsetMs * 1_000L
        publishSubtitles()
        trackSelector?.let { subtitleTracks.refresh(it) }
    }

    /** A new video starts in sync; the same video prepared again keeps its shift. */
    private fun resetSubtitleDelayFor(videoId: String) {
        if (videoId == subtitleDelayVideoId) return
        subtitleDelayVideoId = videoId
        subtitleDelay.offsetUs = 0L
    }

    private fun applySubtitleTrackSelection() {
        val selector = trackSelector ?: return
        subtitleTracks.apply(selector, player?.currentTracks ?: Tracks.EMPTY)
    }

    private fun publishSubtitles() {
        _playerState.value =
            _playerState.value.copy(
                availableSubtitles = subtitleTracks.options,
                selectedSubtitleUrl = subtitleTracks.selected?.url,
                subtitleOffsetMs = subtitleDelay.offsetUs / 1_000L,
            )
    }

    // ===== Audio Features =====

    fun setPlaybackSpeed(speed: Float) = audioFeaturesManager?.setPlaybackSpeed(player, speed)

    fun setPlaybackPitch(semitones: Float) = audioFeaturesManager?.setPlaybackPitch(semitones)

    /**
     * A held boost keeps the surface's frame-rate vote and the decoder's operating rate at the normal speed.
     * Media3 re-sets both to fps × speed on every change: a 90 Hz panel then switches display modes, and some
     * hardware decoders hold their output, each time on press and on lift (#2546).
     */
    fun beginSpeedBoost(speed: Float) {
        player?.let { speedHold.begin(it.playbackParameters.speed) }
        player?.videoChangeFrameRateStrategy = C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF
        setPlaybackSpeed(speed)
    }

    fun endSpeedBoost(restoreSpeed: Float) {
        setPlaybackSpeed(restoreSpeed)
        speedHold.end()
        player?.videoChangeFrameRateStrategy = C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS
    }

    fun toggleSkipSilence(isEnabled: Boolean) = audioFeaturesManager?.toggleSkipSilence(isEnabled, appContext)

    fun toggleVolumeNormalization(isEnabled: Boolean) = audioFeaturesManager?.toggleVolumeNormalization(isEnabled, appContext)

    fun toggleSponsorBlock(isEnabled: Boolean) {
        sponsorBlockHandler?.setEnabled(isEnabled)
        appContext?.let { ctx ->
            scope.launch { PlayerPreferences(ctx).setSponsorBlockEnabled(isEnabled) }
        }
    }

    /** The segments the seek bar and the skip button show; disabled categories are left out. */
    val sponsorSegments: StateFlow<List<SponsorBlockSegment>>
        get() = sponsorBlockHandler?.visibleSegments ?: MutableStateFlow(emptyList())

    /** Segments a "skip once" category already skipped in this video; they show the skip button now. */
    val sbSkippedOnce: StateFlow<Set<String>>
        get() = sponsorBlockHandler?.skippedOnce ?: MutableStateFlow(emptySet())

    val sponsorBlockOffForVideo: StateFlow<Boolean>
        get() = sponsorBlockHandler?.disabledForCurrentVideo ?: MutableStateFlow(false)

    fun setSponsorBlockOffForVideo(off: Boolean) {
        sponsorBlockHandler?.setDisabledForCurrentVideo(off, getCurrentPosition())
    }

    fun reloadSponsorSegments(videoId: String) = sponsorBlockHandler?.reloadSegments(videoId)

    /** Emits the display label of a subtitle track whose fetch failed and will not be retried. */
    val subtitleLoadFailedEvent: SharedFlow<SubtitleLoadFailure>
        get() = _subtitleLoadFailedEvent

    val skipEvent: SharedFlow<SponsorBlockSkip>
        get() = sponsorBlockHandler?.skipEvent ?: MutableSharedFlow()

    val sbToastEvent: SharedFlow<SponsorBlockSegment>
        get() = sponsorBlockHandler?.toastEvent ?: MutableSharedFlow()

    val sbCategoryActions: Map<String, SponsorBlockAction>
        get() = sponsorBlockHandler?.categoryActions ?: emptyMap()

    // ===== Surface Management =====

    fun attachVideoSurface(
        holder: SurfaceHolder?,
        forceAttach: Boolean = false,
    ): Boolean? {
        val wasSurfaceValid = surfaceManager?.isSurfaceValid() == true
        val attached = surfaceManager?.attachVideoSurface(holder, player, forceAttach)
        if (attached == true) {
            if (!wasSurfaceValid) {
                pendingSurfaceFirstFrameStartedAtMs = SystemClock.elapsedRealtime()
                Log.w(
                    "FlowVideoLifecycle",
                    "surfaceAttached video=$currentVideoId pos=${player?.currentPosition} " +
                        "pwr=${player?.playWhenReady} force=$forceAttach",
                )
            }
            val p = player
            val reenablesVideo = audioOnlyMode.isActive
            val resyncPausedVideo =
                p != null && !wasSurfaceValid && !audioOnlyMode.isActive &&
                    p.currentMediaItem != null &&
                    VideoSurfacePolicy.shouldResyncOnSurfaceReattach(
                        playWhenReady = p.playWhenReady,
                        isLive = currentIsLiveStream,
                        playbackState = p.playbackState,
                    )
            if (p != null && currentVideoStream != null) {
                if (audioOnlyMode.isActive) {
                    Log.d(TAG, "attachVideoSurface: was in audio-only mode — restoring video stream")
                    restoreVideoOutput()
                } else if (p.currentMediaItem == null) {
                    Log.d(TAG, "attachVideoSurface: no media item — loading media now")
                    loadMediaInternal(currentVideoStream, currentAudioStream)
                } else if (p.playbackState == Player.STATE_IDLE) {
                    Log.d(TAG, "attachVideoSurface: surface back and player IDLE — calling prepare()")
                    p.prepare()
                    if (p.playWhenReady) p.play()
                }
            }
            if (resyncPausedVideo && p != null) {
                resyncAfterSurfaceReattach(p)
            } else if (
                p != null &&
                VideoSurfacePolicy.shouldWatchFirstFrame(
                    wasSurfaceValid = wasSurfaceValid,
                    reenabledVideo = reenablesVideo,
                    isAudioOnly = audioOnlyMode.isActive,
                    isLive = currentIsLiveStream,
                )
            ) {
                armSurfaceFirstFrameWatchdog(p)
            }
        }
        return attached
    }

    /**
     * Catches a surface that came back but never drew.
     *
     * While playing, a stale read-ahead corrects itself as the clock advances, so the re-attach
     * above deliberately leaves playback alone. What does not correct itself is a codec whose
     * output surface was swapped and which then renders nothing at all — the picture stays black
     * while the audio keeps going, and only another surface change brings it back (#1064). A first
     * frame normally lands in about a tenth of a second, so silence well past that is evidence of
     * that state rather than a slow device, and the same flush the paused path uses recovers it.
     */
    private fun armSurfaceFirstFrameWatchdog(p: ExoPlayer) {
        surfaceFirstFrameWatchdog?.cancel()
        surfaceFirstFrameWatchdog =
            scope.launch {
                delay(SURFACE_FIRST_FRAME_TIMEOUT_MS)
                if (pendingSurfaceFirstFrameStartedAtMs == 0L) return@launch
                if (surfaceManager?.isSurfaceValid() != true) return@launch
                if (p.playbackState != Player.STATE_READY || !p.playWhenReady) return@launch
                Log.w(
                    "FlowVideoLifecycle",
                    "surfaceFirstFrameTimeout video=$currentVideoId pos=${p.currentPosition} — forcing a flush",
                )
                resyncAfterSurfaceReattach(p)
            }
    }

    /**
     * Realigns the video codec with the playhead after its surface came back.
     *
     * The seek is one millisecond short of the current position on purpose: a seek that resolves to
     * the position the player already reports never reaches the code that disables the renderers,
     * so the codec keeps decoding from wherever its read-ahead had got to. While paused that can be
     * ten seconds past the playhead, and playback then shows a frozen frame until the clock catches
     * up. Exact seek parameters keep the one-millisecond step from snapping to a sync frame.
     */
    private fun resyncAfterSurfaceReattach(p: ExoPlayer) {
        val position = p.currentPosition
        val target = VideoSurfacePolicy.resyncSeekTargetMs(position)
        Log.w(
            "FlowVideoLifecycle",
            "surfaceReattachResync video=$currentVideoId pos=$position target=$target",
        )
        p.setSeekParameters(SeekParameters.EXACT)
        p.seekTo(target)
        p.setSeekParameters(SeekParameters.CLOSEST_SYNC)
    }

    fun detachVideoSurface(holder: SurfaceHolder? = null) {
        val hadManagedSurface = surfaceManager?.getSurfaceHolder() != null
        surfaceManager?.detachVideoSurface(holder, player, appContext)
        if (hadManagedSurface) {
            _firstFrameVideoId.value = null
            surfaceFirstFrameWatchdog?.cancel()
            surfaceFirstFrameWatchdog = null
            pendingSurfaceFirstFrameStartedAtMs = 0L
            Log.w(
                "FlowVideoLifecycle",
                "surfaceDetached video=$currentVideoId pos=${player?.currentPosition} pwr=${player?.playWhenReady}",
            )
        }
    }

    suspend fun awaitSurfaceReady(timeoutMillis: Long = 1000) = surfaceManager?.awaitSurfaceReady(timeoutMillis) ?: false

    fun continueVideoPlaybackInBackground() {
        autoNextLog("continueVideoPlaybackInBackground")
        switchToAudioOnly()
        val p = player
        val current = GlobalPlayerState.currentVideo.value
        val state = _playerState.value
        if (current != null &&
            BackgroundHandoffPolicy.needsServiceLayerReload(
                isSameVideo = state.currentVideoId == current.id,
                hasMediaItem = p?.currentMediaItem != null,
                playbackState = p?.playbackState,
                isPrepared = state.isPrepared,
            )
        ) {
            autoNextLog("continueVideoPlaybackInBackground service-load current=${current.id}")
            playVideoFromServiceLayer(current, reason = "background-handoff-unprepared", resume = true)
            return
        }
        resumePlaybackIfStalled(p)
    }

    fun handleMemoryPressure(
        trimLevel: Int,
        videoVisible: Boolean,
    ) {
        when (MemoryPressurePolicy.responseTo(trimLevel, videoVisible)) {
            MemoryPressureResponse.NONE -> {}

            MemoryPressureResponse.DROP_PRELOAD -> {
                Log.w(TAG, "Memory pressure level=$trimLevel while video is visible; dropping the preload only")
                preload.clear()
            }

            MemoryPressureResponse.RELEASE_VIDEO -> {
                releaseVideoForMemoryPressure(trimLevel)
            }
        }
    }

    private fun releaseVideoForMemoryPressure(trimLevel: Int) {
        Log.w(TAG, "Critical memory pressure level=$trimLevel; releasing video-heavy player state")
        mediaLoader?.releaseSabr()
        val p = player ?: return
        val shouldKeepPlaying = p.playWhenReady || p.isPlaying
        if (shouldKeepPlaying) {
            switchToAudioOnly()
        } else {
            captureClearedMediaRecovery(p)
            p.stop()
            p.clearMediaItems()
        }
    }

    private fun captureClearedMediaRecovery(
        p: ExoPlayer,
        restoresOnForeground: Boolean = true,
    ) {
        if (p.mediaItemCount == 0) return
        clearedMediaRecoveryState.capture(
            videoId = currentVideoId,
            positionMs = p.currentPosition,
            playWhenReady = p.playWhenReady,
            localFilePath = currentLocalFilePath,
            restoresOnForeground = restoresOnForeground,
        )
    }

    private fun qualitySwitchPositionMs(): Long {
        val p = player ?: return 0L
        return clearedMediaRecoveryState.takeReloadPosition(
            videoId = currentVideoId,
            playerEmpty = p.mediaItemCount == 0,
            currentPositionMs = p.currentPosition,
        )
    }

    fun switchToAudioOnly() {
        val p = player ?: return
        autoNextLog("switchToAudioOnly")
        enterAudioOnly(p)
        resumePlaybackIfStalled(p)
        preload.schedule()
    }

    /**
     * Turns video off with a pause on leaving the app, so Play from the notification resumes audio
     * only, as background playback does (#1298). It neither resumes nor preloads: a pause fetches
     * nothing. Coming back to the app restores video as it does after background playback.
     */
    fun parkVideoForBackground() {
        val p = player ?: return
        autoNextLog("parkVideoForBackground")
        enterAudioOnly(p)
    }

    private fun enterAudioOnly(p: ExoPlayer) {
        audioOnlyMode.enter()
        setVideoTracksDisabled(true)
        p.setWakeMode(
            if (currentLocalFilePath != null) androidx.media3.common.C.WAKE_MODE_LOCAL else androidx.media3.common.C.WAKE_MODE_NETWORK,
        )
    }

    fun setVideoOutputIsSurfaceView(value: Boolean) {
        videoOutputIsSurfaceView = value
    }

    fun restoreVideoOutput() {
        val p = player ?: return
        val displayInteractive = isDisplayInteractive()
        // A 360 video's spherical view hands Media3 its own surface, so no managed holder ever exists.
        val surfaceValid = surfaceManager?.isSurfaceValid() == true || _playerState.value.showsSpherical
        val canRestore =
            VideoSurfacePolicy.canRestoreVideoOutput(
                outputIsSurfaceView = videoOutputIsSurfaceView,
                isDisplayInteractive = displayInteractive,
                isSurfaceValid = surfaceValid,
            )
        if (!audioOnlyMode.restore(canRestore)) {
            autoNextLog(
                "restoreVideoOutput deferred held=${audioOnlyMode.held} interactive=$displayInteractive surfaceValid=$surfaceValid",
            )
            return
        }
        autoNextLog("restoreVideoOutput")
        setVideoTracksDisabled(false)
        p.setWakeMode(androidx.media3.common.C.WAKE_MODE_LOCAL)
        resumePlaybackIfStalled(p)
    }

    private fun resumePlaybackIfStalled(p: Player?) {
        if (p != null && p.playWhenReady && !p.isPlaying && p.playbackState != Player.STATE_ENDED) {
            p.play()
        }
    }

    fun isInAudioOnlyMode(): Boolean = audioOnlyMode.isActive

    /** Whether the viewer chose sound only; see [AudioOnlyMode.held]. Callers switch the tracks themselves. */
    fun holdSoundOnly(held: Boolean) {
        autoNextLog("holdSoundOnly $held")
        audioOnlyMode.hold(held)
        _soundOnlyHeld.value = held
    }

    fun isVideoSurfaceRestorePending(): Boolean = audioOnlyMode.restorePending

    fun setSurfaceReady(ready: Boolean) {
        surfaceManager?.setSurfaceReady(ready)
        if (ready) {
            val p = player
            if (p != null && currentVideoStream != null) {
                when {
                    p.currentMediaItem == null -> {
                        Log.d(TAG, "setSurfaceReady: no media item yet, loading media")
                        loadMediaInternal(currentVideoStream, currentAudioStream)
                    }

                    p.playbackState == Player.STATE_IDLE -> {
                        Log.d(TAG, "setSurfaceReady: player idle, calling prepare() to recover")
                        p.prepare()
                        if (p.playWhenReady) p.play()
                    }
                }
            }
        }
    }

    // ===== Cache & Background Service =====

    fun getCacheSize(): Long = cacheManager?.getCacheSize() ?: 0L

    suspend fun clearCacheForCurrentVideo() {
        val videoId = currentVideoId ?: return
        Log.d(TAG, "Clearing $videoId from the media cache due to persistent stream errors")
        withContext(Dispatchers.IO) { cacheManager?.clearVideo(videoId) }
    }

    fun startBackgroundService(
        videoId: String,
        title: String,
        channel: String,
        thumbnail: String,
    ) = backgroundServiceManager.startService(appContext, videoId, title, channel, thumbnail)

    fun stopBackgroundService() = backgroundServiceManager.stopService(appContext)

    // ===== Bandwidth & Renderer Info =====

    fun getBandwidthEstimate(): Long = bandwidthMeter?.bitrateEstimate ?: 0L

    /** The streams a preloaded ladder may hold; the same filter Auto applies to the playing video. */
    private fun autoLadderStreams(streams: List<VideoStream>): List<VideoStream> =
        VideoDecoderSupport.forAuto(streams).filter(videoSizeCap::fits)

    private fun stallSnapshot(): StallSnapshot {
        val format = player?.videoFormat
        return StallSnapshot(
            positionMs = player?.currentPosition ?: 0L,
            bufferedAheadMs = player?.totalBufferedDuration ?: 0L,
            height = format?.height ?: 0,
            codec = format?.let { VideoCodecUtils.codecKeyFromMimeType(it.sampleMimeType.orEmpty()) } ?: "audio",
            client = if (isSabrSessionOnly()) "sabr" else StreamDenialClassifier.clientOf(currentVideoStream?.content) ?: "none",
            bitsPerSecond = getBandwidthEstimate(),
            network = appContext?.let(NetworkState::kind) ?: "unknown",
        )
    }

    fun logBandwidthInfo() {
        val mbps = getBandwidthEstimate() / 1_000_000.0
        Log.d(TAG, "Bandwidth: ${"%.2f".format(mbps)} Mbps")
    }

    fun isVideoRendererAvailable(): Boolean {
        player?.let { p ->
            if (p.playbackState == Player.STATE_IDLE || p.playbackState == Player.STATE_BUFFERING) return true
            if (p.currentTracks.groups.any { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }) return true
            trackSelector?.currentMappedTrackInfo?.let { info ->
                for (i in 0 until info.rendererCount) {
                    if (info.getTrackGroups(i).length > 0 && p.getRendererType(i) == C.TRACK_TYPE_VIDEO) return true
                }
            }
        }
        return false
    }

    // ===== Clear & Release =====

    fun clearCurrentVideo() {
        reportPlace()
        preload.clear()
        videoStallLog.stop()
        audioOnlyMode.reset()
        setVideoTracksDisabled(false)
        updateLivePlaybackMode(isLive = false)
        mediaLoader?.releaseSabr()
        player?.stop()
        player?.clearMediaItems()
        qualityManager?.resetForNewVideo()
        currentVideoId = null
        currentVideoStream = null
        currentAudioStream = null
        currentLocalFilePath = null
        clearedMediaRecoveryState.clear()
        _playerState.value =
            _playerState.value.copy(
                isPlaying = false,
                currentVideoId = null,
                currentQuality = 0,
                currentQualityKey = null,
                bufferedPercentage = 0f,
                isBuffering = false,
                isPrepared = false,
                hasEnded = false,
                isLive = false,
                isAtLiveEdge = false,
                liveDurationMs = 0L,
            )
    }

    fun clearAll() {
        clearCurrentVideo()
        manualLoopEnabled = false
        autoplayCandidates = emptyList()
        autoplaySourceVideoId = null
        advanceAfterPage = null
        queuePages.clear()
        queue.clear()
        _playerState.value =
            _playerState.value.copy(
                hasNext = false,
                hasPrevious = false,
                queueTitle = null,
                queueSize = 0,
                isQueueLooping = false,
                isQueueShuffled = false,
                isLooping = globalLoopEnabled,
            )
    }

    private fun updateLiveEdgeState(player: ExoPlayer) {
        if (!currentIsLiveStream && !player.isCurrentMediaItemLive) return
        val atLiveEdge = isPlayerAtLiveEdge(player)
        if (_playerState.value.isAtLiveEdge != atLiveEdge || !_playerState.value.isLive) {
            _playerState.value =
                _playerState.value.copy(
                    isLive = true,
                    isAtLiveEdge = atLiveEdge,
                )
        }
    }

    private fun isPlayerAtLiveEdge(player: ExoPlayer): Boolean {
        if (!currentIsLiveStream && !player.isCurrentMediaItemLive) return false
        return LiveEdgePolicy.isAtEdge(player.duration, player.currentPosition)
    }

    fun release() {
        Log.d(TAG, "release() called")
        releaseAdvanceWakeLock()
        advanceWakeLock = null
        preload.clear()
        releaseVideoMediaSession()
        pendingReloadJob?.cancel()
        pendingReloadJob = null
        mediaLoader?.releaseSabr()
        clearedMediaRecoveryState.clear()
        playbackTracker?.stop()
        audioFeaturesManager?.clearPlayer()
        buildScope.close()
        surfaceManager?.release(player)
        audioSessionAnnouncer?.detach()
        audioSessionAnnouncer = null
        diskReadAhead?.release()
        diskReadAhead = null
        sabrStall.stop()
        bandwidthSeedRecorder?.release()
        bandwidthSeedRecorder = null
        viewportJob?.cancel()
        viewportJob = null
        softwareAv1Job?.cancel()
        softwareAv1Job = null
        player?.release()
        player = null
        playerFactory.clearPreferences()
        trackSelector = null
        appContext = null
        cacheManager?.release()
        cacheManager = null
        _playerState.value = EnhancedPlayerState()
        Log.d(TAG, "Player released")
    }

    // ===== Error Recovery =====

    private fun reloadCurrentStream(
        preservePosition: Long?,
        reason: String,
    ) {
        val video = currentVideoStream ?: return
        val audio = currentAudioStream ?: availableAudioStreams.firstOrNull()
        val pos = preservePosition ?: player?.currentPosition ?: 0L
        Log.d(TAG, "Reloading ${VideoCodecUtils.qualityHeightFromStream(video)}p at ${pos}ms ($reason)")
        player?.stop()
        player?.clearMediaItems()
        loadMediaInternal(video, audio, pos)
    }

    private fun reloadPlaybackManager() {
        pendingReloadJob?.cancel()
        val videoId = currentVideoId
        val waitMs = reloadBackoff.nextDelayMs(SystemClock.elapsedRealtime(), videoId)
        val job =
            scope.launch(start = CoroutineStart.LAZY) {
                try {
                    if (reloadBackoff.isFirst(waitMs)) {
                        delay(waitMs)
                    } else {
                        PlayerDiagnostics.logWarning(TAG, "Reloads keep failing; the next waits ${waitMs}ms or for the connection")
                        awaitReloadTurn(waitMs, connectivityChanges())
                        // A stream loaded meanwhile, by the user or another recovery, has done this reload's job.
                        val loadedMeanwhile = player?.let { it.playbackState != Player.STATE_IDLE } == true
                        if (currentVideoId != videoId || loadedMeanwhile) return@launch
                    }

                    val pos = player?.currentPosition ?: 0L
                    player?.stop()
                    player?.clearMediaItems()

                    if (qualityManager?.isAdaptiveQualityEnabled == false) {
                        reloadCurrentStream(pos, "manual-quality-reload")
                        return@launch
                    }

                    currentVideoStream?.let { stream ->
                        if (qualityManager?.hasStreamFailed(stream.content) == true) {
                            val working =
                                qualityManager?.getWorkingStreams()?.maxByOrNull {
                                    VideoCodecUtils.qualityHeightFromStream(it)
                                }
                            if (working != null) {
                                currentVideoStream = working
                                qualityManager?.resetStreamErrors()
                            } else {
                                onPlaybackShutdown()
                                return@launch
                            }
                        }
                    }

                    currentVideoStream?.let { loadMediaInternal(it, currentAudioStream, pos) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Error reloading", e)
                    onPlaybackShutdown()
                } finally {
                    if (pendingReloadJob === coroutineContext[Job]) pendingReloadJob = null
                }
            }
        pendingReloadJob = job
        job.start()
    }

    private fun connectivityChanges(): Flow<Boolean> =
        appContext?.let { NetworkConnectivityObserver(it).observeReachability() } ?: emptyFlow()

    private fun attemptQualityDowngrade() {
        val newStream = qualityManager?.attemptQualityDowngrade()
        if (newStream != null) {
            currentVideoStream = newStream
            loadMediaInternal(newStream, currentAudioStream)
        } else {
            _playerState.value =
                _playerState.value.copy(
                    error =
                        appContext
                            ?.getString(io.github.aedev.flow.R.string.error_unable_to_play_quality_options)
                            .orEmpty(),
                    isPlaying = false,
                    isBuffering = false,
                )
            onPlaybackShutdown()
        }
    }

    private fun onPlaybackShutdown() {
        clearAutoplayCountdownInternal()
        preload.clear()
        releaseAdvanceWakeLock()
        errorHandler?.handlePlaybackShutdown(player)
    }

    /**
     * Called by [PlaybackRefocusEffect] when the player is stuck in an unrecoverable state
     * after a screen-off/on cycle (duration still 0 after all poll attempts).
     */
    fun handleRefocusStuck(videoId: String?) {
        val p = player ?: return
        if (isRecoveringStreams(videoId) || hasAbandonedPlayback()) return
        if (reloadClearedMediaIfNeeded(automatic = true)) {
            return
        }
        // Emptied by a decoder failure: the error screen's Retry owns the reload, not a resume.
        if (p.mediaItemCount == 0 && clearedMediaRecoveryState.pendingFor(videoId) != null) return
        errorHandler?.handleRefocusStuck(p, videoId)
    }
}

// Backward compatibility type aliases
typealias EnhancedPlayerState = io.github.aedev.flow.player.state.EnhancedPlayerState
typealias QualityOption = io.github.aedev.flow.player.state.QualityOption
typealias AudioTrackOption = io.github.aedev.flow.player.state.AudioTrackOption
typealias SubtitleOption = io.github.aedev.flow.player.state.SubtitleOption

/**
 * How long a re-attached surface may stay blank before it is treated as stuck rather than slow. A
 * first frame measured on a real device lands around 120 ms.
 */
private const val SURFACE_FIRST_FRAME_TIMEOUT_MS = 1_200L
