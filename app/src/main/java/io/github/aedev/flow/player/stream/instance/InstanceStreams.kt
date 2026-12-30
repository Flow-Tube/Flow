package io.github.aedev.flow.player.stream.instance

import android.os.SystemClock
import android.util.Log
import io.github.aedev.flow.data.local.VideoInstance
import io.github.aedev.flow.player.error.PlayerDiagnostics
import io.github.aedev.flow.player.stream.InnerTubeVideoStreamExtractor.VideoExtractionResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** The user's instance in this process, kept current by the application from the device preferences (#2739). */
object InstanceStreams {
    private const val TAG = "InstanceStreams"
    private const val LOAD_WAIT_MS = 500L

    private class Setting(
        val instance: VideoInstance?,
    )

    private val setting = MutableStateFlow<Setting?>(null)
    private val api = InstanceApi()
    private val fallback = InstanceFallback<VideoExtractionResult>(clockMs = SystemClock::elapsedRealtime)

    fun set(instance: VideoInstance?) {
        fallback.reset()
        setting.value = Setting(instance)
    }

    /** Notes that streams of [videoId] were refused while playing, so a second time the instance is asked. */
    fun onStreamsRefused(videoId: String) = fallback.onStreamsRefused(videoId)

    /** [askYouTube]'s streams or the instance's, by [InstanceFallback]'s rules. Without an instance it only asks YouTube. */
    internal suspend fun resolve(
        videoId: String,
        hedged: Boolean,
        failure: () -> YouTubeFailure,
        askYouTube: suspend () -> VideoExtractionResult?,
    ): VideoExtractionResult? = fallback.resolve(videoId, current(), hedged, failure, { ask(it, videoId) }, askYouTube)

    /** The setting, waiting briefly on a cold start for the stored one rather than ignoring it. */
    private suspend fun current(): VideoInstance? =
        (setting.value ?: withTimeoutOrNull(LOAD_WAIT_MS) { setting.filterNotNull().first() })?.instance

    private suspend fun ask(
        instance: VideoInstance,
        videoId: String,
    ): VideoExtractionResult? {
        val answer = api.ask(instance, videoId)
        val outcome = if (answer is InstanceAnswer.Streams) "OK" else answer.toString()
        Log.w(TAG, "${instance.kind.key} instance for $videoId: $outcome")
        PlayerDiagnostics.logWarning(TAG, "${instance.kind.key} instance for $videoId: $outcome")
        return (answer as? InstanceAnswer.Streams)?.result
    }
}
