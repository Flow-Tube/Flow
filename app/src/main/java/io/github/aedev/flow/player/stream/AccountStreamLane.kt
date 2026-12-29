package io.github.aedev.flow.player.stream

import android.util.Log
import io.github.aedev.flow.data.account.AccountAnswer
import io.github.aedev.flow.data.account.AccountAudio
import io.github.aedev.flow.player.error.PlayerDiagnostics
import io.github.aedev.flow.player.error.StreamDenialClassifier
import io.github.aedev.flow.player.error.StreamDenialKind
import io.github.aedev.flow.player.stream.InnerTubeVideoStreamExtractor.VideoExtractionResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The account's own way to a song's streams ([AccountAudio]), beside the anonymous client ladder and apart from it: what
 * goes wrong here rests this lane only, and never demotes a client or replaces the visitor every other request uses.
 * Without a [source] nothing here does anything.
 */
internal open class AccountStreamLane(
    private val scope: CoroutineScope,
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    @Volatile
    var source: AccountAudio? = null

    private class Mark(
        val videoId: String,
        val session: Any?,
    )

    private val lock = Any()
    private val marks = LinkedHashMap<String, Mark>()
    private val refusedAtMs = HashMap<String, Long>()
    private var failures = 0
    private var lastRefusalMs: Long? = null

    @Volatile
    private var restUntilMs = 0L

    fun isReady(): Boolean = source?.isReady() == true && clockMs() >= restUntilMs

    fun owns(url: String?): Boolean = markOf(url) != null

    /** False for a url the account got under a sign-in that has ended. Any other url is not this lane's to judge. */
    fun isUsable(url: String?): Boolean = markOf(url)?.let { it.session == source?.session() } ?: true

    /**
     * Notes that the stream host turned [url] down; false when it is not this lane's. A song is asked for once more, so
     * its next request may still be served, and a second refusal of it rests the lane.
     */
    fun onRefused(url: String?): Boolean {
        val mark = markOf(url) ?: return false
        if (StreamDenialClassifier.classify(url, clockMs() / 1000) == StreamDenialKind.URL_EXPIRED) return true
        val now = clockMs()
        val again =
            synchronized(lock) {
                refusedAtMs.entries.removeAll { now - it.value > REFUSAL_MEMORY_MS }
                lastRefusalMs = now
                refusedAtMs.put(mark.videoId, now) != null
            }
        note("account stream of ${mark.videoId} refused${if (again) " again" else ""}")
        if (again) rest(REFUSED_REST_MS)
        return true
    }

    /** The account's streams of [videoId], or null when it has none better or could not be asked. */
    suspend fun ask(videoId: String): VideoExtractionResult? {
        val account = source?.takeIf { isReady() } ?: return null
        val session = account.session() ?: return null
        val answer =
            try {
                withTimeoutOrNull(ANSWER_TIMEOUT_MS) { account.streams(videoId, doubted = isDoubted()) }
                    ?: AccountAnswer.Failed(refused = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                note("account streams of $videoId failed: ${e.javaClass.simpleName}")
                AccountAnswer.Failed(refused = false)
            }
        return when (answer) {
            is AccountAnswer.Streams -> {
                synchronized(lock) { failures = 0 }
                answer.result.takeIf { account.session() == session }?.also { remember(videoId, session, it) }
            }

            AccountAnswer.NothingBetter -> {
                synchronized(lock) { failures = 0 }
                null
            }

            is AccountAnswer.Failed -> {
                val resting = synchronized(lock) { (++failures >= FAILURES_BEFORE_REST).also { if (it) failures = 0 } }
                if (resting) rest(if (answer.refused) REFUSED_REST_MS else UNREACHABLE_REST_MS)
                null
            }
        }
    }

    /**
     * [videoId]'s streams from the account when they come in time, else from [today]. The account is asked alone until
     * [hurry] completes, which is when somebody waits for the song: then both are asked, and once today's streams are
     * there the account's get [GRACE_MS] more. An account request that loses still finishes, as it is already sent.
     */
    suspend fun resolve(
        videoId: String,
        hurry: Deferred<Unit>,
        today: suspend () -> VideoExtractionResult?,
    ): VideoExtractionResult? {
        if (!isReady()) return today()
        val account = scope.async { ask(videoId) }
        select {
            account.onAwait {}
            hurry.onAwait {}
        }
        if (account.isCompleted) return account.await() ?: today()
        val anonymous = scope.async { runCatching { today() } }
        try {
            val first =
                select {
                    account.onAwait { it }
                    anonymous.onAwait { null }
                }
            if (first != null) return first
            val fallback = anonymous.await()
            val better = if (fallback.getOrNull() == null) account.await() else withTimeoutOrNull(GRACE_MS) { account.await() }
            return better ?: fallback.getOrThrow()
        } finally {
            anonymous.cancel()
        }
    }

    private fun remember(
        videoId: String,
        session: Any,
        result: VideoExtractionResult,
    ) {
        val answers = (result.audioFormats + result.videoFormats).mapNotNullTo(HashSet()) { answerId(it.url) }
        synchronized(lock) {
            answers.forEach { marks[it] = Mark(videoId, session) }
            while (marks.size > MAX_MARKS) marks.remove(marks.keys.first())
        }
    }

    private fun markOf(url: String?): Mark? {
        if (source == null) return null
        val id = answerId(url) ?: return null
        return synchronized(lock) { marks[id] }
    }

    private fun answerId(url: String?): String? = StreamDenialClassifier.queryParam(url, "ei")

    private fun isDoubted(): Boolean = synchronized(lock) { lastRefusalMs?.let { clockMs() - it < DOUBT_MS } == true }

    private fun rest(forMs: Long) {
        restUntilMs = clockMs() + forMs
        note("account streams rest for ${forMs / 60_000} min")
    }

    private fun note(message: String) {
        Log.w(TAG, message)
        PlayerDiagnostics.logWarning(TAG, message)
    }

    companion object {
        /** YouTube's audio formats only a paying account is offered: AAC and Opus at about 256 kbps. */
        val ACCOUNT_ITAGS = setOf(141, 774)

        const val GRACE_MS = 700L
        const val ANSWER_TIMEOUT_MS = 8_000L
        const val REFUSED_REST_MS = 30 * 60_000L
        const val UNREACHABLE_REST_MS = 2 * 60_000L
        const val DOUBT_MS = 60 * 60_000L
        private const val REFUSAL_MEMORY_MS = 10 * 60_000L
        private const val FAILURES_BEFORE_REST = 2
        private const val MAX_MARKS = 128
        private const val TAG = "AccountStreams"
    }
}

/** The lane this process uses. The app fills its source at start in a build with sign-in. */
internal object AccountStreams : AccountStreamLane(CoroutineScope(SupervisorJob() + Dispatchers.IO))
