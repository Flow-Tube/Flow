package io.github.aedev.flow.player.buffer

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.upstream.DefaultAllocator
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.data.local.BufferDurations
import io.github.aedev.flow.data.local.RamBufferPreferences
import io.github.aedev.flow.di.ApplicationScope
import io.github.aedev.flow.platform.memory.DeviceTier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The one owner of the video player's opt-in RAM buffer: its settings, the plan resolved from them,
 * Android's memory pressure, and what the player reports back. The load control and the retaining
 * media periods read the plan from here; the settings page reads [snapshot].
 *
 * The playback thread writes the runtime fields and any thread reads them, so each is volatile and
 * none depends on another being read at the same instant. Attach and detach run on the main thread.
 */
@UnstableApi
@Singleton
class RamBufferManager
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val preferences: RamBufferPreferences,
        deviceTier: DeviceTier,
        @ApplicationScope private val appScope: CoroutineScope,
    ) {
        /** How much media this device's heap can hold: the suggested target and the hard ceiling. */
        val heap: HeapBudget = RamBufferPolicy.heapBudget(Runtime.getRuntime().maxMemory(), deviceTier.isSmallHeap)

        @Volatile private var config: RamBufferConfig? = null

        @Volatile private var session: Session? = null

        @Volatile private var plan: RamBufferPlan? = null

        @Volatile private var pressureLevel = MemoryPressure.NORMAL

        @Volatile private var pressureSinceMs = 0L

        @Volatile private var positionUs = 0L

        @Volatile private var forwardUs = 0L

        @Volatile private var backwardUs = 0L

        @Volatile private var durationUs: Long? = null

        @Volatile private var refilling = false

        @Volatile private var loadingRequested = false

        @Volatile private var memoryLimited = false

        private val releasedToPool = AtomicLong()
        private val reclaimSteps = AtomicLong()
        private var configJob: Job? = null

        private class Session(
            val allocator: DefaultAllocator,
            val classic: BufferDurations,
            val unmanagedTargetBytes: Long,
        )

        private val memoryCallbacks =
            object : ComponentCallbacks2 {
                override fun onTrimMemory(level: Int) {
                    // UI_HIDDEN and BACKGROUND only say the app left the screen; background audio may still play.
                    @Suppress("DEPRECATION")
                    val pressure =
                        when (level) {
                            ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL,
                            ComponentCallbacks2.TRIM_MEMORY_COMPLETE,
                            -> MemoryPressure.CRITICAL

                            ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE,
                            ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW,
                            ComponentCallbacks2.TRIM_MEMORY_MODERATE,
                            -> MemoryPressure.MODERATE

                            else -> return
                        }
                    onPressure(pressure)
                }

                @Deprecated("Still delivered on every supported API level")
                override fun onLowMemory() = onPressure(MemoryPressure.CRITICAL)

                override fun onConfigurationChanged(newConfig: Configuration) = Unit
            }

        /** Reads the settings off the main thread, so building the player does not wait on DataStore. */
        suspend fun preload() {
            if (config == null) config = preferences.config.first()
        }

        /** The stored settings; a blocking read only when [preload] has not run, as the player's other settings do. */
        fun currentConfig(): RamBufferConfig = config ?: runBlocking { preferences.config.first() }.also { config = it }

        /**
         * Binds the player built in RAM buffering mode: its allocator, the Buffer page's durations for
         * when forward management is off, and the stock byte target for when RAM management is off.
         * Settings saved while it is bound apply to it at once.
         */
        fun attach(
            allocator: DefaultAllocator,
            classic: BufferDurations,
            unmanagedTargetBytes: Long,
        ): RamBufferPlan {
            detach()
            session = Session(allocator, classic, unmanagedTargetBytes)
            val resolved = replan(currentConfig())
            context.registerComponentCallbacks(memoryCallbacks)
            configJob =
                appScope.launch {
                    preferences.config.collect { stored ->
                        config = stored
                        replan(stored)
                    }
                }
            Log.d(TAG, "Attached: $resolved, heap ${heap.heapLimitMb} MB, suggested ${heap.suggestedMb} MB")
            return resolved
        }

        /** Unbinds the released player; nothing keeps collecting settings or memory callbacks after it. */
        fun detach() {
            if (session == null) return
            configJob?.cancel()
            configJob = null
            runCatching { context.unregisterComponentCallbacks(memoryCallbacks) }
            session = null
            plan = null
            positionUs = 0L
            forwardUs = 0L
            backwardUs = 0L
            durationUs = null
            refilling = false
            loadingRequested = false
            memoryLimited = false
            releasedToPool.set(0L)
            reclaimSteps.set(0L)
        }

        /** The plan the bound player runs on; null when none is bound. */
        fun plan(): RamBufferPlan? = plan

        /** Memory pressure decays back to normal [PRESSURE_HOLD_MS] after Android last reported it. */
        fun pressure(): MemoryPressure =
            if (pressureLevel != MemoryPressure.NORMAL && SystemClock.elapsedRealtime() - pressureSinceMs > PRESSURE_HOLD_MS) {
                MemoryPressure.NORMAL.also { restorePressure() }
            } else {
                pressureLevel
            }

        fun forwardUs(): Long = forwardUs

        fun allocatedBytes(): Long = session?.allocator?.totalBytesAllocated?.toLong() ?: 0L

        fun recordLoading(
            forwardBufferedUs: Long,
            decision: LoadDecision,
        ) {
            forwardUs = forwardBufferedUs
            refilling = decision.refilling
            loadingRequested = decision.load
            memoryLimited = decision.memoryLimited
        }

        fun recordRetention(
            playbackPositionUs: Long,
            retainedStartUs: Long,
            periodDurationUs: Long?,
            releasedBytes: Long,
            reclaimed: Boolean,
        ) {
            positionUs = playbackPositionUs
            backwardUs = (playbackPositionUs - retainedStartUs).coerceAtLeast(0L)
            durationUs = periodDurationUs
            if (releasedBytes > 0) releasedToPool.addAndGet(releasedBytes)
            if (reclaimed) reclaimSteps.incrementAndGet()
        }

        fun snapshot(): RamBufferSnapshot {
            val bound = session
            val current = plan
            val pressure = pressure()
            return RamBufferSnapshot(
                active = bound != null,
                playbackPositionUs = positionUs,
                forwardUs = forwardUs,
                backwardUs = backwardUs,
                durationUs = durationUs,
                refilling = refilling,
                loadingRequested = loadingRequested,
                memoryLimited = memoryLimited,
                allocatorTargetBytes = current?.let { RamBufferPolicy.budgetBytes(it, pressure) } ?: 0L,
                allocatedBytes = bound?.allocator?.totalBytesAllocated?.toLong() ?: 0L,
                pooledBytes = bound?.allocator?.unusedBytesAllocated?.toLong() ?: 0L,
                releasedToPoolBytes = releasedToPool.get(),
                reclaimSteps = reclaimSteps.get(),
                pressure = pressure,
                systemLowMemory = systemLowMemory(),
            )
        }

        /** Applies the current plan's budget to the allocator: the pool it keeps for reuse never exceeds it. */
        fun applyAllocatorTarget() {
            val bound = session ?: return
            val current = plan ?: return
            bound.allocator.setTargetBufferSize(
                RamBufferPolicy.budgetBytes(current, pressure()).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            )
        }

        private fun replan(stored: RamBufferConfig): RamBufferPlan {
            val bound = checkNotNull(session)
            return RamBufferPolicy
                .plan(stored, bound.classic, heap, bound.unmanagedTargetBytes)
                .also {
                    plan = it
                    applyAllocatorTarget()
                }
        }

        private fun onPressure(pressure: MemoryPressure) {
            if (plan?.let { it.memoryManaged && it.reclaimUnderPressure } != true) return
            pressureLevel = pressure
            pressureSinceMs = SystemClock.elapsedRealtime()
            Log.i(TAG, "Memory pressure $pressure: budget ${plan?.let { RamBufferPolicy.budgetBytes(it, pressure) / BYTES_PER_MB }} MB")
            applyAllocatorTarget()
        }

        private fun restorePressure() {
            pressureLevel = MemoryPressure.NORMAL
            applyAllocatorTarget()
        }

        private fun systemLowMemory(): Boolean {
            val manager = context.getSystemService(ActivityManager::class.java) ?: return false
            return ActivityManager.MemoryInfo().also(manager::getMemoryInfo).lowMemory
        }

        private companion object {
            const val TAG = "RamBuffer"
            const val BYTES_PER_MB = 1024L * 1024L
            const val PRESSURE_HOLD_MS = 30_000L
        }
    }
