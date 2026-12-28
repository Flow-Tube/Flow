package io.github.aedev.flow.data.music.artwork

/** One stretch of a music video to play, in the video's own time. */
internal data class LoopClip(
    val startMs: Long,
    val endMs: Long,
)

/**
 * A song's official music video as motion artwork: its one video stream, the DASH manifest that
 * lets it seek by byte range (null when the stream has no index, so it plays as a file), and the
 * short clips that loop in place of the whole video.
 */
internal data class MusicVideoLoop(
    val videoId: String,
    val url: String,
    val dashManifest: String?,
    val clips: List<LoopClip>,
)

internal object MusicVideoClips {
    private const val CLIP_COUNT = 4
    private const val CLIP_MS = 3_000L

    /**
     * [CLIP_COUNT] clips of [CLIP_MS], one at each fifth of a video [durationMs] long, so they skip
     * the title cards at the start and the credits at the end. A video too short to space them out
     * plays whole; an unknown length gives no clips, and the stream loops whole.
     */
    fun plan(durationMs: Long): List<LoopClip> {
        if (durationMs <= 0L) return emptyList()
        if (durationMs < CLIP_COUNT * CLIP_MS * 2) return listOf(LoopClip(0L, durationMs))
        return (1..CLIP_COUNT).map { part ->
            val start = (durationMs * part / (CLIP_COUNT + 1) - CLIP_MS / 2).coerceAtLeast(0L)
            LoopClip(start, start + CLIP_MS)
        }
    }
}
