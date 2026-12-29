package io.github.aedev.flow.ui.screens.player

import io.github.aedev.flow.data.model.LiveChatMessage
import io.github.aedev.flow.data.repository.LiveChatRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** [inFront]: the app is on screen. [panelVisible]: so is the chat itself. */
data class LiveChatSurface(
    val panelVisible: Boolean = false,
    val inFront: Boolean = false,
)

/**
 * The live chat transcript and the loop that drips it in.
 *
 * Availability is probed as soon as a live video starts, because the whole chat affordance is
 * hidden until it resolves. The polling loop behind it is gated on [setSurface]: a chat
 * nobody is looking at is a network round trip and a state write every few hundred milliseconds
 * for the length of a stream, and the player keeps its surfaces composed while they are hidden.
 * Leaving the panel keeps the transcript and its place in the chat, so reopening it shows what was
 * missed in one step (#3058). With [setBackgroundLoading] on, a chat that was opened once keeps
 * loading behind the player, one state write per page.
 *
 * A finished stream's chat replay goes through the same flows and the same visibility gate; its
 * pace comes from the video's position instead of the server's ([ChatReplayController]).
 */
internal class LiveChatController(
    private val repository: LiveChatRepository,
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
    private val replay: ChatReplayController? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val _messages = MutableStateFlow<List<LiveChatMessage>>(emptyList())
    val messages: StateFlow<List<LiveChatMessage>> = _messages.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _isAvailable = MutableStateFlow(false)
    val isAvailable: StateFlow<Boolean> = _isAvailable.asStateFlow()

    private var videoId: String? = null
    private var enabled = true

    @Volatile private var panelVisible = false
    private var inFront = false
    private var backgroundLoading = false
    private var openedOnce = false
    private var probeJob: Job? = null
    private var dripJob: Job? = null
    private var pendingContinuation: String? = null
    private var resumePoint: ResumePoint? = null
    private var undripped: List<LiveChatMessage> = emptyList()
    private val seen = LinkedHashSet<String>()
    private var isReplay = false
    private var replayTimeline: ChatReplayTimeline? = null

    fun start(videoId: String) {
        if (this.videoId == videoId) return
        stop()
        this.videoId = videoId
        _messages.value = emptyList()
        _isAvailable.value = false
        _isLoading.value = enabled
        if (enabled) probe(videoId)
    }

    /** A regular video: shows its chat replay when it was a stream that kept one. */
    fun startReplay(videoId: String) {
        if (replay == null || this.videoId == videoId) return
        stop()
        this.videoId = videoId
        isReplay = true
        _messages.value = emptyList()
        _isAvailable.value = false
        _isLoading.value = false
        if (enabled) probeReplay(videoId)
    }

    /** The Live chat setting: off, nothing is requested at all, not even whether a stream has chat. */
    fun setEnabled(value: Boolean) {
        if (enabled == value) return
        enabled = value
        val current = videoId ?: return
        if (value) {
            if (isReplay) {
                probeReplay(current)
            } else {
                _isLoading.value = true
                probe(current)
            }
        } else {
            probeJob?.cancel()
            dripJob?.cancel()
            forgetPlace()
            _messages.value = emptyList()
            _isAvailable.value = false
            _isLoading.value = false
        }
    }

    private fun probe(videoId: String) {
        probeJob =
            scope.launch(dispatcher) {
                val seed = repository.initialContinuation(videoId)
                if (this@LiveChatController.videoId != videoId) return@launch
                if (seed == null) {
                    _isAvailable.value = false
                    _isLoading.value = false
                    return@launch
                }
                _isAvailable.value = true
                _isLoading.value = false
                pendingContinuation = seed
                openedOnce = panelVisible
                updateLoop()
            }
    }

    private fun probeReplay(videoId: String) {
        val replay = replay ?: return
        probeJob =
            scope.launch(dispatcher) {
                val seed = replay.seedFor(videoId)
                if (this@LiveChatController.videoId != videoId || seed == null) return@launch
                replayTimeline = ChatReplayTimeline(seed)
                _isAvailable.value = true
                updateLoop()
            }
    }

    fun stop() {
        probeJob?.cancel()
        probeJob = null
        dripJob?.cancel()
        videoId = null
        isReplay = false
        forgetPlace()
    }

    private fun forgetPlace() {
        pendingContinuation = null
        resumePoint = null
        undripped = emptyList()
        replayTimeline = null
        openedOnce = false
        seen.clear()
    }

    fun setSurface(surface: LiveChatSurface) {
        panelVisible = surface.panelVisible
        inFront = surface.inFront
        updateLoop()
    }

    /** Whether a chat that was opened once keeps loading while its panel is closed. */
    fun setBackgroundLoading(value: Boolean) {
        backgroundLoading = value
        updateLoop()
    }

    private fun updateLoop() {
        val current = videoId?.takeIf { _isAvailable.value } ?: return
        if (panelVisible) openedOnce = true
        val wanted = panelVisible || (!isReplay && backgroundLoading && openedOnce && inFront)
        when {
            !wanted -> dripJob?.cancel()
            isReplay -> startReplayLoop(current)
            else -> startLoop(current)
        }
    }

    private fun startReplayLoop(videoId: String) {
        val replay = replay ?: return
        val timeline = replayTimeline ?: return
        if (dripJob?.isActive == true) return
        dripJob =
            scope.launch(dispatcher) {
                replay.run(
                    videoId = videoId,
                    timeline = timeline,
                    onMessages = { if (this@LiveChatController.videoId == videoId) _messages.value = it },
                )
            }
    }

    private fun startLoop(videoId: String) {
        val previous = dripJob
        if (previous?.isActive == true) return
        dripJob =
            scope.launch(dispatcher) {
                previous?.join()
                LiveChatSession(videoId).run()
            }
    }

    /** One run of the loop, from the panel opening (or background loading starting) until it is cancelled. */
    private inner class LiveChatSession(
        private val videoId: String,
    ) {
        /** The first page is what the reader missed: it is shown whole, and only later ones drip in. */
        private var catchingUp = true

        suspend fun run() {
            publish(takeUndripped())
            val resumed = resumePoint?.takeIf { it.videoId == videoId && clock() - it.receivedAtMs in 0..RESUME_WINDOW_MS }
            resumePoint = null
            var fromSeed = resumed == null
            var continuation = resumed?.continuation ?: seed()
            var failures = 0
            while (continuation != null && isCurrent()) {
                val page = repository.poll(continuation)
                if (page == null) {
                    if (!fromSeed) {
                        fromSeed = true
                        continuation = seed()
                        continue
                    }
                    if (++failures >= MAX_FAILURES) return
                    delay(RETRY_MS)
                    continue
                }
                failures = 0
                if (!isCurrent()) return
                continuation = page.nextContinuation
                resumePoint = continuation?.let { ResumePoint(videoId, it, clock()) }
                show(page, replaceOnGap = catchingUp && fromSeed)
                catchingUp = false
            }
        }

        private suspend fun seed(): String? {
            val probed = pendingContinuation
            pendingContinuation = null
            return probed ?: repository.initialContinuation(videoId)
        }

        private suspend fun show(
            page: LiveChatRepository.LiveChatPage,
            replaceOnGap: Boolean,
        ) {
            val hasGap = replaceOnGap && page.messages.isNotEmpty() && page.messages.none { it.id in seen }
            val fresh = page.messages.filter { seen.add(it.id) }
            trimSeen()
            if (catchingUp || !panelVisible || fresh.isEmpty()) {
                if (hasGap) _messages.value = fresh.takeLast(MAX_MESSAGES) else publish(fresh)
                delay(page.timeoutMs)
                return
            }
            val interval = (page.timeoutMs / fresh.size).coerceIn(MIN_DRIP_MS, MAX_DRIP_MS)
            undripped = fresh
            var consumed = 0L
            while (undripped.isNotEmpty() && isCurrent()) {
                if (!panelVisible) {
                    publish(takeUndripped())
                    break
                }
                publish(undripped.take(1))
                undripped = undripped.drop(1)
                delay(interval)
                consumed += interval
            }
            if (consumed < page.timeoutMs) delay(page.timeoutMs - consumed)
        }

        private fun isCurrent() = this@LiveChatController.videoId == videoId
    }

    private fun takeUndripped(): List<LiveChatMessage> = undripped.also { undripped = emptyList() }

    private fun trimSeen() {
        val oldest = seen.iterator()
        repeat(seen.size - MAX_SEEN_IDS) {
            oldest.next()
            oldest.remove()
        }
    }

    private fun publish(messages: List<LiveChatMessage>) {
        if (messages.isNotEmpty()) _messages.update { (it + messages).takeLast(MAX_MESSAGES) }
    }

    /** The token of the page after the last one read. YouTube answers an old one with an empty page and no error. */
    private data class ResumePoint(
        val videoId: String,
        val continuation: String,
        val receivedAtMs: Long,
    )

    private companion object {
        const val MAX_MESSAGES = 200
        const val MAX_SEEN_IDS = 1500
        const val RETRY_MS = 3000L
        const val MAX_FAILURES = 6
        const val MIN_DRIP_MS = 90L
        const val MAX_DRIP_MS = 250L

        /** A token still returned its whole gap after 210 s and nothing after 300 s. */
        const val RESUME_WINDOW_MS = 180_000L
    }
}
