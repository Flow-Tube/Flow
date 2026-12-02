package io.github.aedev.flow.player.crossfade

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sqrt

/** When and how a pause fades the music out and a resume fades it back in (#2552). */
internal object PauseFadePolicy {
    const val DEFAULT_MS = 400L
    val DURATIONS_MS: List<Long> = listOf(200L, 400L, 700L, 1_000L, 1_500L)

    /** A resume that hasn't been heard by then ramps anyway. */
    const val AUDIO_WAIT_MS = 1_500L

    /** Silence before the real pause, so the end of the fade is played out and not cut. */
    const val SILENT_HOLD_MS = 60L

    /** The volume comes back only after the player has stopped, so the stop itself stays silent. */
    const val RESTORE_DELAY_MS = 150L

    /** A pause fade ends this long before the song does, so the pause isn't lost to the next song. */
    private const val END_MARGIN_MS = 150L
    private const val MIN_FADE_MS = 60L

    /** A song this close to its start is a new song or a restart, which plays at full volume. */
    const val MIN_RESUME_POSITION_MS = 1_000L

    data class Settings(
        val enabled: Boolean = false,
        val fadeMs: Long = DEFAULT_MS,
        val crossfadeMs: Long = 0L,
    )

    fun progress(
        elapsedMs: Long,
        clockMs: Long,
    ): Float = (elapsedMs.toFloat() / clockMs.coerceAtLeast(1L)).coerceIn(0f, 1f)

    /** Equal power: the level drops evenly to the ear. */
    fun outGain(progress: Float): Float = cos(progress.coerceIn(0f, 1f) * PI / 2).toFloat()

    /** Quadratic: equal power rises so steeply from silence that it sounds like no fade at all. */
    fun inGain(progress: Float): Float = progress.coerceIn(0f, 1f).let { it * it }

    /** Where a fade-out stands when it starts from [gain], so a reversed fade carries on without a jump. */
    fun outProgressFrom(gain: Float): Float = (acos(gain.coerceIn(0f, 1f).toDouble()) * 2 / PI).toFloat()

    fun inProgressFrom(gain: Float): Float = sqrt(gain.coerceIn(0f, 1f))

    /** How long a pause fades out with [remainingMs] of the song left; 0 pauses at once. */
    fun fadeOutMs(
        settings: Settings,
        playing: Boolean,
        remainingMs: Long?,
    ): Long {
        if (!settings.enabled || !playing) return 0L
        val ms = if (remainingMs == null) settings.fadeMs else minOf(settings.fadeMs, remainingMs - END_MARGIN_MS)
        return if (ms < MIN_FADE_MS) 0L else ms
    }

    /**
     * Whether a resume at [positionMs] fades in. Not near the start, which is a new song or a restart,
     * and not so near the end that a crossfade would take the song while it still rises.
     */
    fun fadesIn(
        settings: Settings,
        positionMs: Long,
        remainingMs: Long?,
    ): Boolean {
        if (!settings.enabled || positionMs < MIN_RESUME_POSITION_MS) return false
        if (remainingMs == null) return true
        val crossfadeWindow = if (settings.crossfadeMs > 0L) settings.crossfadeMs + CrossfadePolicy.ALIGN_WINDOW_MS else END_MARGIN_MS
        return remainingMs > settings.fadeMs + crossfadeWindow
    }

    /** What is left of the song in real time, or null when its length isn't known. */
    fun remainingMs(
        positionMs: Long,
        durationMs: Long,
        speed: Float,
    ): Long? =
        if (durationMs == C.TIME_UNSET || durationMs <= 0L) {
            null
        } else {
            ((durationMs - positionMs) / speed.coerceAtLeast(0.1f)).toLong()
        }
}

/**
 * Fades the session player out before a pause and back in after a resume (#2552). Only pauses and
 * plays that reach [pause] and [play] fade, which is every controller: the app, the notification, the
 * lock screen, a headset button and the sleep timer. Audio focus pauses happen inside ExoPlayer and
 * stay immediate, as do seeks, song changes, errors and stops. The volume moves in [FADE_STEP_MS] steps
 * through [scale], which the service multiplies into the session's volume.
 *
 * A resume holds the volume at 0 until the audio is actually heard ([AnalyticsListener.onAudioPositionAdvancing]),
 * then ramps from that moment, so the ramp isn't spent before a Bluetooth headset plays anything.
 */
@OptIn(UnstableApi::class)
internal class PauseFade(
    private val session: ExoPlayer,
    private val holdCrossfade: (hold: Boolean) -> Boolean,
    private val onScaleChanged: () -> Unit,
) {
    private enum class Phase { IDLE, FADING_OUT, SILENT, WAITING_FOR_AUDIO, FADING_IN }

    private val handler = Handler(Looper.getMainLooper())
    private var phase = Phase.IDLE
    private var beganAtMs = 0L
    private var clockMs = 1L
    private var realPause: (() -> Unit)? = null
    private var pendingPause: SettableFuture<Unit>? = null

    var settings = PauseFadePolicy.Settings()

    /** What the session's volume is multiplied by: below 1 only while a pause or resume fades. */
    var scale = 1f
        private set

    private val step = Runnable { step() }
    private val audioLate = Runnable { if (phase == Phase.WAITING_FOR_AUDIO) fadeIn(SystemClock.elapsedRealtime(), 0f) }
    private val restore = Runnable { if (phase == Phase.IDLE) setScale(1f) }

    private val listener =
        object : Player.Listener {
            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) = settle()

            override fun onMediaItemTransition(
                mediaItem: MediaItem?,
                reason: Int,
            ) = settle()

            override fun onPlayWhenReadyChanged(
                playWhenReady: Boolean,
                reason: Int,
            ) {
                if (!playWhenReady) settle()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) settle()
            }

            override fun onPlayerError(error: PlaybackException) = settle()
        }

    private val audioListener =
        object : AnalyticsListener {
            override fun onAudioPositionAdvancing(
                eventTime: AnalyticsListener.EventTime,
                playoutStartSystemTimeMs: Long,
            ) {
                if (phase != Phase.WAITING_FOR_AUDIO) return
                val heardForMs = (System.currentTimeMillis() - playoutStartSystemTimeMs).coerceIn(0L, PauseFadePolicy.AUDIO_WAIT_MS)
                fadeIn(SystemClock.elapsedRealtime() - heardForMs, 0f)
            }
        }

    fun attach() {
        session.addListener(listener)
        session.addAnalyticsListener(audioListener)
    }

    fun release() {
        session.removeListener(listener)
        session.removeAnalyticsListener(audioListener)
        settle()
        handler.removeCallbacks(restore)
    }

    /** Fades out, then runs [pauseNow]; the future completes once the player has really paused. */
    fun pause(pauseNow: () -> ListenableFuture<*>): ListenableFuture<*> {
        if (phase == Phase.FADING_OUT || phase == Phase.SILENT) return pendingPause ?: pauseNow()
        handler.removeCallbacks(restore)
        val fadeMs = PauseFadePolicy.fadeOutMs(settings, session.isPlaying, remainingMs())
        // Paused first: a resume still rising returns to full volume only once nothing plays.
        if (fadeMs == 0L || !holdCrossfade(true)) return pauseNow().also { settle() }
        handler.removeCallbacks(audioLate)
        handler.removeCallbacks(step)
        clockMs = fadeMs
        beganAtMs = SystemClock.elapsedRealtime() - (PauseFadePolicy.outProgressFrom(scale) * fadeMs).toLong()
        phase = Phase.FADING_OUT
        realPause = { pauseNow() }
        val future = SettableFuture.create<Unit>()
        pendingPause = future
        handler.post(step)
        return future
    }

    /** Runs [playNow], fading in a resumed song once it is heard, or turning back a fade-out still under way. */
    fun play(playNow: () -> ListenableFuture<*>): ListenableFuture<*> {
        handler.removeCallbacks(restore)
        if (phase == Phase.FADING_OUT || phase == Phase.SILENT) {
            realPause = null
            completePause()
            holdCrossfade(false)
            fadeIn(SystemClock.elapsedRealtime(), PauseFadePolicy.inProgressFrom(scale))
            return playNow()
        }
        val resuming =
            !session.playWhenReady && (session.playbackState == Player.STATE_READY || session.playbackState == Player.STATE_BUFFERING)
        if (!resuming || !PauseFadePolicy.fadesIn(settings, session.currentPosition, remainingMs())) {
            if (phase == Phase.IDLE) setScale(1f)
            return playNow()
        }
        phase = Phase.WAITING_FOR_AUDIO
        setScale(0f)
        handler.postDelayed(audioLate, PauseFadePolicy.AUDIO_WAIT_MS)
        return playNow()
    }

    private fun fadeIn(
        beganAt: Long,
        fromProgress: Float,
    ) {
        handler.removeCallbacks(audioLate)
        handler.removeCallbacks(step)
        clockMs = settings.fadeMs.coerceAtLeast(1L)
        beganAtMs = beganAt - (fromProgress * clockMs).toLong()
        phase = Phase.FADING_IN
        handler.post(step)
    }

    private fun step() {
        val progress = PauseFadePolicy.progress(SystemClock.elapsedRealtime() - beganAtMs, clockMs)
        when (phase) {
            Phase.FADING_OUT -> {
                setScale(PauseFadePolicy.outGain(progress))
                if (progress >= 1f) {
                    phase = Phase.SILENT
                    handler.postDelayed(step, PauseFadePolicy.SILENT_HOLD_MS)
                    return
                }
            }

            Phase.SILENT -> {
                settle()
                return
            }

            Phase.FADING_IN -> {
                setScale(PauseFadePolicy.inGain(progress))
                if (progress >= 1f) {
                    phase = Phase.IDLE
                    return
                }
            }

            else -> {
                return
            }
        }
        handler.postDelayed(step, FADE_STEP_MS)
    }

    /** Ends any fade at once: a pause still fading out happens now, and the volume goes back to full. */
    private fun settle() {
        if (phase == Phase.IDLE && realPause == null && pendingPause == null) return
        handler.removeCallbacks(step)
        handler.removeCallbacks(audioLate)
        phase = Phase.IDLE
        val pauseNow = realPause
        realPause = null
        // Before the pause, so the pause's own listener call finds nothing left to settle.
        completePause()
        pauseNow?.invoke()
        if (session.playWhenReady) setScale(1f) else handler.postDelayed(restore, PauseFadePolicy.RESTORE_DELAY_MS)
    }

    private fun completePause() {
        val future = pendingPause ?: return
        pendingPause = null
        // Posted: the player completes it while still handling the call that settled it.
        handler.post { future.set(Unit) }
    }

    private fun setScale(value: Float) {
        if (scale == value) return
        scale = value
        onScaleChanged()
    }

    private fun remainingMs(): Long? =
        PauseFadePolicy.remainingMs(session.currentPosition, session.duration, session.playbackParameters.speed)
}
