package io.github.aedev.flow.ui.screens.playlists

import io.github.aedev.flow.data.local.LikedVideoInfo
import io.github.aedev.flow.data.local.LikedVideosRepository
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.repository.YouTubeRepository
import io.github.aedev.flow.utils.PerformanceDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore

private const val ENRICHMENT_STUB_LIMIT = 50
private const val ENRICHMENT_CHUNK_SIZE = 5
private const val ENRICHMENT_CHUNK_DELAY_MS = 300L

/** Fills in, once each and one pass at a time, playlist rows saved without a title and likes saved without a channel. */
internal class PlaylistStubEnrichment(
    private val scope: CoroutineScope,
    private val youTubeRepository: YouTubeRepository,
    private val repository: PlaylistRepository,
    private val likedVideos: LikedVideosRepository,
) {
    private val attempted = HashSet<String>()
    private val semaphore = Semaphore(1)

    /**
     * Likes saved before they carried a channel and length get them once, so rows show a
     * duration and the channel opens; a like already filled in is never fetched again.
     */
    fun completeLikeDetails(likes: List<LikedVideoInfo>) {
        val sparse = likes.filter { it.channelId.isNullOrBlank() && it.videoId !in attempted }.take(ENRICHMENT_STUB_LIMIT)
        if (sparse.isEmpty() || !semaphore.tryAcquire()) return
        attempted.addAll(sparse.map { it.videoId })
        scope.launch(PerformanceDispatcher.networkIO) {
            try {
                sparse.chunked(ENRICHMENT_CHUNK_SIZE).forEach { chunk ->
                    chunk.forEach { like ->
                        val video = runCatching { youTubeRepository.getVideo(like.videoId) }.getOrNull() ?: return@forEach
                        likedVideos.updateDetails(like.withDetailsOf(video))
                    }
                    delay(ENRICHMENT_CHUNK_DELAY_MS)
                }
            } finally {
                semaphore.release()
            }
        }
    }

    fun enrichStubs(videos: List<Video>) {
        val stubs =
            videos
                .asSequence()
                .filter { it.title.isEmpty() && it.id !in attempted }
                .take(ENRICHMENT_STUB_LIMIT)
                .toList()
        if (stubs.isEmpty()) return
        if (!semaphore.tryAcquire()) return
        attempted.addAll(stubs.map { it.id })
        scope.launch(PerformanceDispatcher.networkIO) {
            try {
                stubs.chunked(ENRICHMENT_CHUNK_SIZE).forEach { chunk ->
                    chunk.forEach { video ->
                        try {
                            val refreshed = youTubeRepository.getVideo(video.id) ?: return@forEach
                            repository.updateVideoMetadata(refreshed)
                        } catch (_: Exception) {
                        }
                    }
                    delay(ENRICHMENT_CHUNK_DELAY_MS)
                }
            } finally {
                semaphore.release()
            }
        }
    }
}
