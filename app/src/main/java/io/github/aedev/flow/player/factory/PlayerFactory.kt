package io.github.aedev.flow.player.factory

import android.content.Context
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.AdaptiveTrackSelection
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.BandwidthMeter
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.exoplayer.util.EventLogger
import io.github.aedev.flow.BuildConfig
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.player.PlaybackPriority
import io.github.aedev.flow.player.analytics.DedupingAnalyticsCollector
import io.github.aedev.flow.player.analytics.PlaybackSessionStats
import io.github.aedev.flow.player.audio.shouldHandleAudioFocus
import io.github.aedev.flow.player.buffer.RamBufferManager
import io.github.aedev.flow.player.config.PlayerConfig
import io.github.aedev.flow.player.config.VideoSizeCap
import io.github.aedev.flow.player.quality.ViewportTrackSelection
import io.github.aedev.flow.player.renderer.CustomRenderersFactory
import io.github.aedev.flow.player.renderer.SpeedHold
import io.github.aedev.flow.player.subtitle.SubtitleDelay
import io.github.aedev.flow.utils.NetworkState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

@UnstableApi
class PlayerFactory {
    companion object {
        private const val TAG = "PlayerFactory"
        private const val EVENT_LOG_TAG = "FlowVideoEvents"
        private const val STATS_LOG_TAG = "FlowPlaybackStats"
    }

    private class CachedPrefs(
        val audioLanguage: String,
        val minBufferMs: Int,
        val maxBufferMs: Int,
        val bufferForPlaybackMs: Int,
        val bufferRebufferMs: Int,
        val playDuringCalls: Boolean,
        val bandwidthSeeds: Map<Int, Long>,
    )

    private var cachedPrefs: CachedPrefs? = null

    private fun ensurePrefs(context: Context): CachedPrefs = cachedPrefs ?: runBlocking { readPrefs(context) }.also { cachedPrefs = it }

    /** Drops the preferences read for the released player, so the next one is built with today's settings. */
    fun clearPreferences() {
        cachedPrefs = null
    }

    /** How much of the next queued video to buffer, read each time one is queued so a Data Saver change applies. */
    fun nextVideoPreloadConfiguration(context: Context): ExoPlayer.PreloadConfiguration {
        val preloadUs = LoadControlFactory.nextVideoPreloadUs(ensurePrefs(context).bufferForPlaybackMs, NetworkState.isDataSaverOn(context))
        return if (preloadUs > 0) ExoPlayer.PreloadConfiguration(preloadUs) else ExoPlayer.PreloadConfiguration.DEFAULT
    }

    suspend fun preloadPreferences(context: Context) {
        if (cachedPrefs == null) cachedPrefs = readPrefs(context)
    }

    private suspend fun readPrefs(context: Context): CachedPrefs {
        val prefs = PlayerPreferences(context)
        return CachedPrefs(
            audioLanguage = prefs.preferredAudioLanguage.first(),
            minBufferMs = prefs.minBufferMs.first(),
            maxBufferMs = prefs.maxBufferMs.first(),
            bufferForPlaybackMs = prefs.bufferForPlaybackMs.first(),
            bufferRebufferMs = prefs.bufferForPlaybackAfterRebufferMs.first(),
            playDuringCalls = prefs.playDuringCalls.first(),
            bandwidthSeeds = freshSeeds(prefs),
        )
    }

    private suspend fun freshSeeds(prefs: PlayerPreferences): Map<Int, Long> =
        BandwidthSeeds.fresh(BandwidthSeeds.decode(prefs.bandwidthSeeds.first()), System.currentTimeMillis())

    /** Seeded from this network type's last measured speed when recent, else Media3's per-country table. */
    fun createBandwidthMeter(context: Context): DefaultBandwidthMeter =
        DefaultBandwidthMeter
            .Builder(context)
            .apply { ensurePrefs(context).bandwidthSeeds.forEach { (type, bits) -> setInitialBitrateEstimate(type, bits) } }
            .setResetOnNetworkTypeChange(true)
            .build()

    fun createTrackSelector(
        context: Context,
        videoSizeCap: VideoSizeCap,
    ): DefaultTrackSelector {
        val trackSelectionFactory =
            ViewportTrackSelection.Factory(
                PlayerConfig.ABR_MIN_BUFFER_FOR_QUALITY_INCREASE_MS,
                PlayerConfig.ABR_MAX_BUFFER_FOR_QUALITY_DECREASE_MS,
                AdaptiveTrackSelection.DEFAULT_MIN_DURATION_TO_RETAIN_AFTER_DISCARD_MS,
                PlayerConfig.AUTO_BANDWIDTH_FRACTION,
            )
        val prefs = ensurePrefs(context)

        return DefaultTrackSelector(context, trackSelectionFactory).apply {
            val builder =
                buildUponParameters()
                    .setPreferredVideoMimeTypes(*PlayerConfig.PREFERRED_VIDEO_MIME_TYPES)
                    .setAllowVideoMixedMimeTypeAdaptiveness(false)
                    .setAllowMultipleAdaptiveSelections(true)
                    .setForceHighestSupportedBitrate(false)
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .setViewportSizeToPhysicalDisplaySize(context, true)
                    .setMaxVideoSize(videoSizeCap.maxWidth, videoSizeCap.maxHeight)

            when (prefs.audioLanguage) {
                "original", "" -> {}

                else -> {
                    builder.setPreferredAudioLanguage(prefs.audioLanguage)
                }
            }

            setParameters(builder.build())
        }
    }

    /** The stock video load control, or with [ramBuffer] the opt-in RAM buffering one bound to it. */
    fun createLoadControl(
        context: Context,
        ramBuffer: RamBufferManager? = null,
    ): LoadControl {
        val prefs = ensurePrefs(context)
        if (ramBuffer != null) {
            return LoadControlFactory.forVideoInRam(
                context = context,
                minMs = prefs.minBufferMs,
                maxMs = prefs.maxBufferMs,
                playbackMs = prefs.bufferForPlaybackMs,
                rebufferMs = prefs.bufferRebufferMs,
                manager = ramBuffer,
            )
        }
        return LoadControlFactory.forVideo(
            context = context,
            minMs = prefs.minBufferMs,
            maxMs = prefs.maxBufferMs,
            playbackMs = prefs.bufferForPlaybackMs,
            rebufferMs = prefs.bufferRebufferMs,
        )
    }

    fun createRenderersFactory(
        context: Context,
        audioProcessors: Array<AudioProcessor> = emptyArray(),
        subtitleDelay: SubtitleDelay = SubtitleDelay(),
        speedHold: SpeedHold = SpeedHold(),
    ): DefaultRenderersFactory =
        CustomRenderersFactory(context, audioProcessors, subtitleDelay, speedHold)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setEnableDecoderFallback(true)

    fun createPlayer(
        context: Context,
        trackSelector: DefaultTrackSelector,
        loadControl: LoadControl,
        renderersFactory: DefaultRenderersFactory,
        bandwidthMeter: BandwidthMeter,
        dataSourceFactory: DataSource.Factory?,
    ): ExoPlayer {
        val factory = dataSourceFactory ?: DefaultDataSource.Factory(context)
        val prefs = ensurePrefs(context)

        return ExoPlayer
            .Builder(context, renderersFactory)
            .experimentalSetDynamicSchedulingEnabled(PlayerConfig.ENABLE_DYNAMIC_SCHEDULING)
            .setTrackSelector(trackSelector)
            .setBandwidthMeter(bandwidthMeter)
            .setAudioAttributes(
                AudioAttributes
                    .Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                shouldHandleAudioFocus(prefs.playDuringCalls),
            ).setHandleAudioBecomingNoisy(true)
            .setDeviceVolumeControlEnabled(true)
            .setLoadControl(loadControl)
            .setPriorityTaskManager(PlaybackPriority.tasks)
            .setMediaSourceFactory(DefaultMediaSourceFactory(factory))
            .setAnalyticsCollector(DedupingAnalyticsCollector.create())
            .build()
            .also {
                it.setSeekParameters(SeekParameters.CLOSEST_SYNC)
                it.setWakeMode(C.WAKE_MODE_LOCAL)
                // Renderer, decoder, surface and stall events under one tag, so a stall can be
                // timed from logcat instead of argued about (#1298).
                if (BuildConfig.DEBUG) {
                    it.addAnalyticsListener(EventLogger(EVENT_LOG_TAG))
                    it.addAnalyticsListener(
                        PlaybackSessionStats(STATS_LOG_TAG, { (it.bufferedPosition - it.currentPosition).coerceAtLeast(0) }),
                    )
                }
                Log.d(TAG, "ExoPlayer instance created")
            }
    }
}
