package io.github.aedev.flow.data.music.artwork

import io.github.aedev.flow.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_OMV
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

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

/**
 * Reads the song↔video pairing YouTube Music's `/next` sends with a song that has a video
 * version: a `playlistPanelVideoWrapperRenderer` whose primary item is the song and whose
 * `counterpart` is the video. Only an official music video counts; a lyric video, a fan upload or
 * a live take would put someone else's picture on the song.
 */
internal object MusicVideoCounterpart {
    fun officialVideoFor(
        response: JsonElement,
        songId: String,
    ): String? {
        for (wrapper in response.objectsUnder(WRAPPER)) {
            val primaryId = (wrapper["primaryRenderer"] as? JsonObject)?.panelVideoId() ?: continue
            if (primaryId != songId) continue
            val counterparts = wrapper["counterpart"] as? JsonArray ?: continue
            for (entry in counterparts) {
                val renderer = (entry as? JsonObject)?.get("counterpartRenderer") as? JsonObject ?: continue
                val videoId = renderer.panelVideoId()?.takeIf { it != songId } ?: continue
                if (renderer.firstString(VIDEO_TYPE) == MUSIC_VIDEO_TYPE_OMV) return videoId
            }
        }
        return null
    }

    private const val WRAPPER = "playlistPanelVideoWrapperRenderer"
    private const val VIDEO_TYPE = "musicVideoType"

    private fun JsonObject.panelVideoId(): String? =
        ((this["playlistPanelVideoRenderer"] as? JsonObject)?.get("videoId") as? JsonPrimitive)
            ?.contentOrNull
            ?.takeIf(String::isNotBlank)

    private fun JsonElement.objectsUnder(key: String): Sequence<JsonObject> =
        sequence {
            when (val element = this@objectsUnder) {
                is JsonObject -> {
                    (element[key] as? JsonObject)?.let { yield(it) }
                    element.values.forEach { yieldAll(it.objectsUnder(key)) }
                }

                is JsonArray -> {
                    element.forEach { yieldAll(it.objectsUnder(key)) }
                }

                else -> {}
            }
        }

    private fun JsonElement.firstString(key: String): String? =
        when (this) {
            is JsonObject -> (this[key] as? JsonPrimitive)?.contentOrNull ?: values.firstNotNullOfOrNull { it.firstString(key) }
            is JsonArray -> firstNotNullOfOrNull { it.firstString(key) }
            else -> null
        }
}
