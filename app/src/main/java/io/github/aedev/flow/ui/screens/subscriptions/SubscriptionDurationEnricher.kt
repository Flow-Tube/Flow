package io.github.aedev.flow.ui.screens.subscriptions

import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.subscriptions.fetchSubscriptionPlayerMetadata
import io.github.aedev.flow.utils.PerformanceDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext

private const val DURATION_ENRICHMENT_BATCH_SIZE = 3
private const val DURATION_METADATA_TIMEOUT_MS = 4_000L

/**
 * Fills in durations for the feed rows on screen, which RSS leaves out, a few lookups at a time. One run at a time;
 * a scroll during a run is picked up when it ends. Each batch's results are handed over as soon as it ends, so a run
 * cut short by a scroll or by leaving the screen keeps what it already found (#2573). [checkStreams] runs the same
 * lookups for the stream rows that matter wherever they are in the list (#2837). Called on the main thread.
 */
internal class SubscriptionDurationEnricher(
    private val scope: CoroutineScope,
    private val playerPreferences: PlayerPreferences,
    private val recentVideos: () -> List<Video>,
    private val startedStreams: suspend () -> List<Video>,
    private val onEnriched: suspend (Map<String, Video>) -> Unit,
) {
    private val nextLookupAt = mutableMapOf<String, Long>()
    private var job: Job? = null
    private var visibleVideoIds: Set<String> = emptySet()
    private var hasPendingVisible = false
    private var hasPendingStreams = false

    fun updateVisibleVideoIds(videoIds: Set<String>) {
        val opened = visibleVideoIds.isEmpty()
        visibleVideoIds = videoIds
        if (videoIds.isEmpty()) {
            hasPendingVisible = false
            hasPendingStreams = false
            job?.cancel()
            job = null
            return
        }
        if (opened) hasPendingStreams = true
        scheduleVisible()
        if (hasPendingStreams && job?.isActive != true) checkStreams()
    }

    /** Looks up scheduled streams past their start and rows already live, on or off screen, while the feed shows. */
    fun checkStreams() {
        if (visibleVideoIds.isEmpty()) return
        if (job?.isActive == true) {
            hasPendingStreams = true
            return
        }
        hasPendingStreams = false
        lookUp {
            streamWatchCandidates(
                started = startedStreams(),
                videos = recentVideos(),
                nextLookupAtMillis = nextLookupAt,
                nowMillis = System.currentTimeMillis(),
            )
        }
    }

    private fun scheduleVisible() {
        if (job?.isActive == true) {
            hasPendingVisible = true
            return
        }

        val visibleWindow =
            visibleSubscriptionEnrichmentWindow(
                videos = recentVideos(),
                visibleVideoIds = visibleVideoIds,
            )
        val candidates =
            missingDurationCandidates(
                videos = visibleWindow,
                nextLookupAtMillis = nextLookupAt,
                nowMillis = System.currentTimeMillis(),
            )
        if (candidates.isEmpty()) return

        hasPendingVisible = false
        lookUp { candidates }
    }

    private fun lookUp(pick: suspend () -> List<Video>) {
        job =
            scope.launch(Dispatchers.Main) {
                val runningJob = coroutineContext[Job]
                try {
                    pick().chunked(DURATION_ENRICHMENT_BATCH_SIZE).forEach { batch ->
                        val lookups =
                            supervisorScope {
                                batch
                                    .map { video ->
                                        async(PerformanceDispatcher.networkIO) {
                                            video to fetchSubscriptionPlayerMetadata(video, DURATION_METADATA_TIMEOUT_MS)
                                        }
                                    }.awaitAll()
                            }
                        val now = System.currentTimeMillis()
                        lookups.forEach { (video, lookup) -> nextLookupAt[video.id] = now + nextLookupDelayMillis(video, lookup, now) }
                        val answers = lookups.mapNotNull { it.second }
                        answers.filter { it.refusedToViewer }.forEach { playerPreferences.markVideoUnplayable(it.videoId) }
                        val enriched = answers.mapNotNull { it.enriched }.associateBy { it.id }
                        if (enriched.isNotEmpty()) withContext(NonCancellable) { onEnriched(enriched) }
                    }
                } finally {
                    withContext(NonCancellable) {
                        if (job === runningJob) {
                            job = null
                            when {
                                visibleVideoIds.isEmpty() -> Unit
                                hasPendingVisible -> scheduleVisible()
                                hasPendingStreams -> checkStreams()
                            }
                        }
                    }
                }
            }
    }
}
