package io.github.aedev.flow.player.crossfade

import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import io.github.aedev.flow.player.error.PlayerDiagnostics
import java.util.Locale

/**
 * A few warning lines per crossfade, so a user's Settings › Diagnostics copy can line a heard drop
 * up with the fade's own moments and with any audio underrun (#2450). Warning level is what that
 * copy reads from logcat; nothing here runs per fade step. [CrossfadePlatformTrace] adds the phone's
 * side under the same tag, since a drop can happen with nothing wrong in Flow's own players.
 */
internal object CrossfadeTrace {
    private const val TAG = "CrossfadeTrace"

    fun log(
        event: String,
        detail: String = "",
    ) {
        val line = line(SystemClock.elapsedRealtime(), event, detail)
        Log.w(TAG, line)
        PlayerDiagnostics.logWarning(TAG, line)
    }

    fun line(
        nowMs: Long,
        event: String,
        detail: String,
    ): String = if (detail.isEmpty()) "t=$nowMs $event" else "t=$nowMs $event $detail"

    fun underrun(
        role: String,
        bufferSize: Int,
        bufferSizeMs: Long,
        elapsedSinceLastFeedMs: Long,
    ): String = "player=$role buffer=${bufferSize}B/${bufferSizeMs}ms sinceFeed=${elapsedSinceLastFeedMs}ms"

    fun level(value: Float): String = String.format(Locale.ROOT, "%.3f", value)

    /** Releases a tail and logs how long the release held the main thread, with the volume it left at. */
    fun release(
        player: ExoPlayer,
        detail: String,
    ) {
        val before = "vol=${level(player.volume)} state=${player.playbackState}"
        val began = SystemClock.elapsedRealtime()
        player.release()
        log("tail release", "$detail $before took=${SystemClock.elapsedRealtime() - began}ms")
    }

    @OptIn(UnstableApi::class)
    fun track(
        role: String,
        config: AudioSink.AudioTrackConfig,
    ): String =
        "player=$role rate=${config.sampleRate} channels=${Integer.bitCount(config.channelConfig)} encoding=${config.encoding} " +
            "offload=${config.offload} buffer=${config.bufferSize}B"

    /**
     * Logs [player]'s underruns and the moments its audio track opens and closes, as [role], while
     * [active] says a crossfade is set up; the result stops it. Media3 closes a track on its own thread
     * after the player is told to, so these are the moments the phone actually sees.
     */
    @OptIn(UnstableApi::class)
    fun watchAudio(
        player: ExoPlayer,
        role: String,
        active: () -> Boolean,
    ): () -> Unit {
        val listener =
            object : AnalyticsListener {
                override fun onAudioUnderrun(
                    eventTime: AnalyticsListener.EventTime,
                    bufferSize: Int,
                    bufferSizeMs: Long,
                    elapsedSinceLastFeedMs: Long,
                ) {
                    if (active()) log("underrun", underrun(role, bufferSize, bufferSizeMs, elapsedSinceLastFeedMs))
                }

                override fun onAudioTrackInitialized(
                    eventTime: AnalyticsListener.EventTime,
                    audioTrackConfig: AudioSink.AudioTrackConfig,
                ) {
                    if (active()) log("track open", track(role, audioTrackConfig))
                }

                override fun onAudioTrackReleased(
                    eventTime: AnalyticsListener.EventTime,
                    audioTrackConfig: AudioSink.AudioTrackConfig,
                ) {
                    if (active()) log("track closed", track(role, audioTrackConfig))
                }
            }
        player.addAnalyticsListener(listener)
        return { player.removeAnalyticsListener(listener) }
    }
}
