package io.github.aedev.flow.player.analytics

import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.analytics.AnalyticsCollector
import androidx.media3.exoplayer.analytics.DefaultAnalyticsCollector
import androidx.media3.exoplayer.source.MediaSource
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy

/**
 * Media3's collector with duplicate periods dropped from the queue it is given. Its tracker builds
 * an ImmutableMap keyed by period id, which throws when Media3 has queued one period twice
 * (androidx/media#2987, #2591). Only analytics bookkeeping keys on the id, so playback is unaffected.
 *
 * A proxy rather than Kotlin's `by`: delegation skips Java default methods, and most of the
 * collector's callbacks are default methods of `Player.Listener`.
 */
@UnstableApi
object DedupingAnalyticsCollector {
    // Found by its parameters, which R8 does not rename: updateMediaPeriodQueueInfo(queue, readingPeriod).
    private val updateQueue =
        AnalyticsCollector::class.java.declaredMethods.single {
            it.parameterTypes.contentEquals(arrayOf(List::class.java, MediaSource.MediaPeriodId::class.java))
        }

    fun create(delegate: AnalyticsCollector = DefaultAnalyticsCollector(Clock.DEFAULT)): AnalyticsCollector {
        lateinit var proxy: AnalyticsCollector
        proxy =
            Proxy.newProxyInstance(
                AnalyticsCollector::class.java.classLoader,
                arrayOf(AnalyticsCollector::class.java),
            ) { _, method, args ->
                when {
                    method.name == "equals" && method.parameterCount == 1 -> {
                        proxy === args?.get(0)
                    }

                    method.name == "hashCode" && method.parameterCount == 0 -> {
                        System.identityHashCode(proxy)
                    }

                    method.name == "toString" && method.parameterCount == 0 -> {
                        "Deduping($delegate)"
                    }

                    else -> {
                        val forwarded = if (method == updateQueue) arrayOf(distinct(args!![0]), args[1]) else args
                        try {
                            method.invoke(delegate, *(forwarded ?: emptyArray()))
                        } catch (e: InvocationTargetException) {
                            throw e.targetException
                        }
                    }
                }
            } as AnalyticsCollector
        return proxy
    }

    private fun distinct(queue: Any?): List<*> {
        val list = queue as List<*>
        return if (list.size < 2) list else list.distinct()
    }
}
