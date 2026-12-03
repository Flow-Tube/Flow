package io.github.aedev.flow.platform.memory

import android.os.Debug
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.util.UnstableApi
import coil3.ImageLoader
import dagger.Lazy
import io.github.aedev.flow.data.local.WatchProgressStore
import io.github.aedev.flow.data.music.MusicCache
import io.github.aedev.flow.data.repository.YouTubeRepository
import io.github.aedev.flow.di.ApplicationScope
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.player.factory.LoadControlFactory
import io.github.aedev.flow.player.factory.PlayerBuffers
import io.github.aedev.flow.player.sabr.integration.SabrSegmentBuffer
import io.github.aedev.flow.utils.FlowCrashHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * While Flow is on screen, checks the Java heap every 30 s, or every 5 s while it is over 60 % full,
 * and then adds a crash breadcrumb naming what holds memory and what the collector did since the last
 * check. An OutOfMemoryError report also gets both at the moment of the crash, so it shows what grew
 * (#2204, #2542, #2580).
 */
@Singleton
class HeapSampler
    @Inject
    constructor(
        private val gauges: MemoryGauges,
        private val youTubeRepository: Lazy<YouTubeRepository>,
        private val watchProgressStore: Lazy<WatchProgressStore>,
        private val imageLoader: Lazy<ImageLoader>,
        @ApplicationScope private val scope: CoroutineScope,
    ) {
        private class GcSample(
            val stats: GcStats,
            val atMs: Long,
        )

        @Volatile
        private var lastGc: GcSample? = null

        fun install() {
            FlowCrashHandler.holdingsReader = { HeapPressure.describeHoldings(holdings(), gcSince(lastGc, readGc())) }
            scope.launch(Dispatchers.Main.immediate) {
                ProcessLifecycleOwner.get().lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    // A fresh baseline, so no window spans the time Flow spent in the background.
                    lastGc = readGc()
                    var high = false
                    while (true) {
                        delay(HeapPressure.nextSampleDelayMs(high))
                        high = sample()
                    }
                }
            }
        }

        private fun sample(): Boolean {
            val gc = readGc()
            val previous = lastGc
            lastGc = gc
            val runtime = Runtime.getRuntime()
            val used = runtime.totalMemory() - runtime.freeMemory()
            val max = runtime.maxMemory()
            if (!HeapPressure.isHigh(used, max)) return false
            FlowCrashHandler.recordPhase("heap", HeapPressure.describe(used, max, holdings(), gcSince(previous, gc)))
            return true
        }

        private fun readGc() = GcSample(GcStats.parse(Debug::getRuntimeStat), SystemClock.elapsedRealtime())

        private fun gcSince(
            previous: GcSample?,
            now: GcSample,
        ): String? = now.stats.describeSince(previous?.stats, now.atMs - (previous?.atMs ?: 0L))

        @OptIn(UnstableApi::class)
        private fun holdings(): Map<String, Int> {
            val music = MusicCache.getCacheStats()
            return gauges.snapshot() +
                mapOf(
                    "watch" to youTubeRepository.get().watchCacheEntries(),
                    "bufferMb" to (PlayerBuffers.heldBytes() / BYTES_PER_MB).toInt(),
                    "sabrKb" to (SabrSegmentBuffer.queuedBytes() / BYTES_PER_KB).toInt(),
                    "progressRows" to watchProgressStore.get().heldRows,
                    "musicLists" to music.trendingCount + music.genreCount + music.searchCount + music.relatedCount,
                    "innertube" to YouTube.responsesInFlight,
                    "channelKb" to (YouTube.channelBrowseChars / BYTES_PER_KB).toInt(),
                    "coilMb" to ((imageLoader.get().memoryCache?.size ?: 0L) / BYTES_PER_MB).toInt(),
                    "bufferTargetMb" to LoadControlFactory.videoTargetBufferBytes / BYTES_PER_MB,
                )
        }

        private companion object {
            const val BYTES_PER_MB = 1024 * 1024
            const val BYTES_PER_KB = 1024
        }
    }
