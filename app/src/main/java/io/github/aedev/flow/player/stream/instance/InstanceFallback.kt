package io.github.aedev.flow.player.stream.instance

import io.github.aedev.flow.data.local.VideoInstance
import io.github.aedev.flow.data.local.VideoInstanceUse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

/** What YouTube's failure to give a video says about asking somebody else for it. */
internal enum class YouTubeFailure {
    /** This network or visitor was refused, or nobody answered, so the next video would fail the same way. */
    NETWORK,

    /** This video is refused to this viewer, which a server elsewhere may not be. */
    VIDEO,

    /** The video is gone, or has to be paid for: an instance has nothing to give either. */
    FINAL,
}

/**
 * Decides whether YouTube or the user's instance answers for a video. YouTube goes first unless the user said
 * otherwise. Once it has refused the network, the instance goes first for [PREFER_MS], so each video after that
 * does not wait for the same refusal again.
 */
internal class InstanceFallback<T : Any>(
    private val clockMs: () -> Long,
) {
    @Volatile
    private var preferUntilMs = Long.MIN_VALUE

    @Volatile
    private var slowInARow = 0

    private val refusals = LinkedHashMap<String, Int>()

    fun reset() {
        preferUntilMs = Long.MIN_VALUE
        slowInARow = 0
        synchronized(refusals) { refusals.clear() }
    }

    /** Notes that streams YouTube gave for [videoId] were refused while playing. */
    fun onStreamsRefused(videoId: String) =
        synchronized(refusals) {
            refusals[videoId] = (refusals.remove(videoId) ?: 0) + 1
            while (refusals.size > MAX_REFUSALS_KEPT) refusals.remove(refusals.keys.first())
        }

    /**
     * @param hedged the instance is asked too once YouTube has taken [HEDGE_MS], since a blocked network often
     *   answers nothing at all and the page's own time limit would end the load first.
     */
    suspend fun resolve(
        videoId: String,
        instance: VideoInstance?,
        hedged: Boolean,
        failure: () -> YouTubeFailure,
        askInstance: suspend (VideoInstance) -> T?,
        askYouTube: suspend () -> T?,
    ): T? {
        instance ?: return askYouTube()
        if (goesFirst(videoId, instance)) {
            askInstance(instance)?.let { return it }
            preferUntilMs = Long.MIN_VALUE
            return askYouTube()
        }
        return coroutineScope {
            val youTube = async { attempt(askYouTube) }
            val early = if (hedged) withTimeoutOrNull(HEDGE_MS) { youTube.await() } else youTube.await()
            if (early?.getOrNull() != null) slowInARow = 0
            if (early == null) {
                race(youTube, async { askInstance(instance) })
            } else {
                early.getOrNull() ?: afterFailure(instance, failure(), askInstance) ?: early.getOrThrow()
            }
        }
    }

    private fun goesFirst(
        videoId: String,
        instance: VideoInstance,
    ): Boolean =
        instance.use == VideoInstanceUse.FIRST ||
            clockMs() < preferUntilMs ||
            synchronized(refusals) { (refusals[videoId] ?: 0) >= REFUSALS_BEFORE_INSTANCE }

    private suspend fun afterFailure(
        instance: VideoInstance,
        failure: YouTubeFailure,
        askInstance: suspend (VideoInstance) -> T?,
    ): T? {
        if (failure == YouTubeFailure.FINAL) return null
        return askInstance(instance)?.also {
            if (failure == YouTubeFailure.NETWORK) preferUntilMs = clockMs() + PREFER_MS
        }
    }

    private suspend fun race(
        youTube: Deferred<Result<T?>>,
        instance: Deferred<T?>,
    ): T? {
        val instanceFirst =
            select {
                youTube.onAwait { false }
                instance.onAwait { true }
            }
        val first = if (instanceFirst) instance.await() else youTube.await().getOrNull()
        if (first == null) return if (instanceFirst) youTube.await().getOrThrow() else instance.await()
        if (instanceFirst && ++slowInARow >= SLOW_BEFORE_PREFERRED) preferUntilMs = clockMs() + PREFER_MS
        youTube.cancel()
        instance.cancel()
        return first
    }

    private suspend fun attempt(ask: suspend () -> T?): Result<T?> =
        try {
            Result.success(ask())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    companion object {
        const val HEDGE_MS = 8_000L
        const val PREFER_MS = 10 * 60_000L
        const val REFUSALS_BEFORE_INSTANCE = 2
        const val SLOW_BEFORE_PREFERRED = 2
        private const val MAX_REFUSALS_KEPT = 16
    }
}
