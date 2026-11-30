package io.github.aedev.flow.player.stream

import io.github.aedev.flow.innertube.models.response.PlayerResponse
import java.util.concurrent.ConcurrentHashMap

/**
 * A video every client refused in a way that fits a re-release under a new id (#2306), with what
 * YouTube still said about it. [labelSafe]: a web or TV client refused it too, so it is not a label
 * video only the app clients turn away.
 */
data class MovedCandidate(
    val details: PlayerResponse.VideoDetails,
    val labelSafe: Boolean,
)

/** What the last failed extraction of each video left for the music player's redirect. */
internal object MovedCandidates {
    private val refusedDetails = ConcurrentHashMap<String, PlayerResponse.VideoDetails>()
    private val candidates = ConcurrentHashMap<String, MovedCandidate>()

    fun clear(videoId: String) {
        refusedDetails.remove(videoId)
        candidates.remove(videoId)
    }

    fun noteRefused(details: PlayerResponse.VideoDetails?) {
        details?.let { refusedDetails[it.videoId] = it }
    }

    fun settle(
        videoId: String,
        failureReasons: List<String>,
    ) {
        val details = refusedDetails.remove(videoId) ?: return
        if (!PlayabilityVerdict.mayHaveMoved(failureReasons)) return
        candidates[videoId] = MovedCandidate(details, PlayabilityVerdict.labelSafeRefusal(failureReasons))
    }

    fun of(videoId: String): MovedCandidate? = candidates[videoId]
}
