package io.github.aedev.flow.player.crossfade

import android.os.Handler
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import java.io.IOException

/** When a seek inside a song crossfades, and over how long (#2775). */
internal object SeekCrossfadePolicy {
    const val DEFAULT_MS = 500L
    val DURATIONS_MS: List<Long> = listOf(150L, 250L, 500L, 750L, 1_000L)

    /** How long a seek waits to hear the old position on its tail before going through plainly; some streams take over a second. */
    const val HOLD_MS = 1_500L

    /** A tail started when the seek bar was touched is dropped if no seek comes this long after. */
    const val ARM_IDLE_MS = 5_000L

    /** The tail takes the old position over from the session this gradually, so two copies a little apart blend. */
    const val SWAP_MS = 60L

    /** A seek this close to the end, with the song's own crossfade still to come, keeps the end clear for it. */
    private const val END_MARGIN_MS = 1_000L

    /** Room the old position needs after the press for its tail to start and be heard. */
    private const val MIN_TAIL_ROOM_MS = 1_000L

    data class Settings(
        val enabled: Boolean = false,
        val fadeMs: Long = DEFAULT_MS,
    )

    /**
     * Stages a seek may take over: nothing is under way, or the song's end is only lining up a muted tail,
     * which a seek away from the end drops anyway. A fade or a skip already sounding keeps its tail.
     */
    private val FREE_STAGES = setOf(CrossfadeStage.IDLE, CrossfadeStage.PREPARED, CrossfadeStage.WAITING_FOR_TAIL, CrossfadeStage.ALIGNING)

    fun crossfaderFree(stage: CrossfadeStage): Boolean = stage in FREE_STAGES

    /** What a seek finds: [crossfaderFree] is false while a song crossfade or a skip sounds a tail of its own. */
    data class Moment(
        val playing: Boolean,
        val crossfaderFree: Boolean,
        val live: Boolean,
        val positionMs: Long,
        val targetMs: Long,
        val durationMs: Long,
        val speed: Float,
        val songFadeMs: Long,
        val leadMs: Long,
    )

    fun fades(
        settings: Settings,
        moment: Moment,
    ): Boolean {
        if (!settings.enabled || settings.fadeMs <= 0L) return false
        if (!moment.playing || !moment.crossfaderFree || moment.live) return false
        if (moment.durationMs == C.TIME_UNSET || moment.durationMs <= 0L) return true
        val speed = moment.speed.coerceAtLeast(0.1f)
        val songEnd = if (moment.songFadeMs > 0L) moment.songFadeMs + CrossfadePolicy.ALIGN_WINDOW_MS else 0L
        val endWindowMs = ((settings.fadeMs + songEnd + END_MARGIN_MS) * speed).toLong()
        val tailRoomMs = ((moment.leadMs + MIN_TAIL_ROOM_MS) * speed).toLong()
        return moment.durationMs - moment.targetMs > endWindowMs && moment.durationMs - moment.positionMs > tailRoomMs
    }
}

/**
 * A seek inside a song plays the old position on, on a tail, and fades it out under the new one (#2775).
 * Media3 drops the audio it has queued when the session seeks, so the old sound stops before the new one
 * starts; only a second player already sounding covers that. The session therefore keeps playing until
 * the tail is heard. Meanwhile [heldPositionMs] is where the seek will land, which the media session
 * reports as playing there, not as Media3's buffering placeholder (#2790). The tail then takes over over
 * [SeekCrossfadePolicy.SWAP_MS], the session takes the seek muted at that spot, and the fade runs on the
 * [MusicCrossfader] that owns this, as a skip's does.
 *
 * Touching the seek bar [arm]s the tail before the seek is known, so that most of its start happens while
 * the finger is still down; the seek that follows takes it over (#2790).
 */
@OptIn(UnstableApi::class)
internal class SeekCrossfade(
    private val session: ExoPlayer,
    private val handler: Handler,
    private val host: CrossfadeSkip.Host,
    private val quietly: (move: () -> Unit) -> Unit,
) {
    var settings = SeekCrossfadePolicy.Settings()

    private var pendingSeek: ((Long) -> Unit)? = null
    private var armed = false
    private val landing = HeldSeekLanding()
    private var ourTail: ExoPlayer? = null
    private var gain = 1f
    private var tailStartMs = 0L
    private var pressedAtMs = 0L
    private var playoutAtMs: Long? = null
    private var swapBeganAtMs = 0L
    private var leadMs = CrossfadePolicy.DEFAULT_SKIP_LEAD_MS
    private var sessionAnchor = PositionAnchor()
    private val steps = TailStartSteps()

    private val tailListener =
        object : AnalyticsListener {
            override fun onLoadStarted(
                eventTime: AnalyticsListener.EventTime,
                loadEventInfo: LoadEventInfo,
                mediaLoadData: MediaLoadData,
                retryCount: Int,
            ) = steps.mark("load", eventTime.realtimeMs)

            override fun onLoadError(
                eventTime: AnalyticsListener.EventTime,
                loadEventInfo: LoadEventInfo,
                mediaLoadData: MediaLoadData,
                error: IOException,
                wasCanceled: Boolean,
            ) = steps.mark("loadError", eventTime.realtimeMs)

            override fun onDownstreamFormatChanged(
                eventTime: AnalyticsListener.EventTime,
                mediaLoadData: MediaLoadData,
            ) = steps.mark("format", eventTime.realtimeMs)

            override fun onAudioDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long,
            ) = steps.mark("decoder", eventTime.realtimeMs)

            override fun onPlaybackStateChanged(
                eventTime: AnalyticsListener.EventTime,
                state: Int,
            ) {
                if (state == Player.STATE_READY) steps.mark("ready", eventTime.realtimeMs)
            }

            override fun onAudioTrackInitialized(
                eventTime: AnalyticsListener.EventTime,
                audioTrackConfig: AudioSink.AudioTrackConfig,
            ) = steps.mark("track", eventTime.realtimeMs)

            override fun onIsPlayingChanged(
                eventTime: AnalyticsListener.EventTime,
                isPlaying: Boolean,
            ) {
                if (isPlaying) steps.mark("playing", eventTime.realtimeMs)
            }

            override fun onAudioPositionAdvancing(
                eventTime: AnalyticsListener.EventTime,
                playoutStartSystemTimeMs: Long,
            ) {
                steps.mark("advancing", eventTime.realtimeMs)
                if ((armed || pendingSeek != null) && playoutAtMs == null) playoutAtMs = playoutStartSystemTimeMs
            }
        }
    private val holdStep = Runnable { hold() }
    private val swapStep = Runnable { swap() }
    private val lateStep = Runnable { nextLate() }
    private val disarmStep = Runnable { disarm() }

    /**
     * Moves the session to [positionMs] through [seek], with a fade when the settings and the moment allow.
     * A held seek lands later, where [heldPositionMs] says by then.
     */
    fun seek(
        positionMs: Long,
        seek: (Long) -> Unit,
    ) {
        if (pendingSeek != null) {
            pendingSeek = seek
            landing.start(positionMs, SystemClock.elapsedRealtime())
            return
        }
        val tail = host.tail
        if (tail != null && tail === ourTail && armed) {
            takeArmed(positionMs, seek)
            return
        }
        if (tail != null && tail === ourTail) {
            // The old position already plays on its tail, so only the position under it moves.
            quietly { seek(positionMs) }
            return
        }
        val item = session.currentMediaItem
        val moment = moment(positionMs)
        if (item == null || !SeekCrossfadePolicy.fades(settings, moment)) {
            seek(positionMs)
            return
        }
        startTail(item, moment.positionMs, moment.speed)
        holdSeek(seek, positionMs, moment.positionMs, item.mediaId)
    }

    /**
     * Starts the tail when the seek bar is touched, before the seek is known, so it is likely heard by the
     * time the finger lifts. Nothing changes out loud: the tail stays muted until a seek takes it over.
     */
    fun arm() {
        if (pendingSeek != null) return
        if (armed && host.tail === ourTail) {
            handler.removeCallbacks(disarmStep)
            handler.postDelayed(disarmStep, SeekCrossfadePolicy.ARM_IDLE_MS)
            return
        }
        val item = session.currentMediaItem ?: return
        val moment = moment(session.currentPosition)
        if (!SeekCrossfadePolicy.fades(settings, moment)) return
        startTail(item, moment.positionMs, moment.speed)
        armed = true
        CrossfadeTrace.log("seek armed", "id=${item.mediaId} at=${moment.positionMs}ms lead=${leadMs}ms")
        handler.postDelayed(disarmStep, SeekCrossfadePolicy.ARM_IDLE_MS)
    }

    private fun takeArmed(
        positionMs: Long,
        seek: (Long) -> Unit,
    ) {
        handler.removeCallbacks(disarmStep)
        armed = false
        val item = session.currentMediaItem
        if (item == null || !SeekCrossfadePolicy.fades(settings, moment(positionMs).copy(crossfaderFree = true))) {
            host.abort(null)
            seek(positionMs)
            return
        }
        pressedAtMs = SystemClock.elapsedRealtime()
        holdSeek(seek, positionMs, session.currentPosition, item.mediaId)
    }

    private fun disarm() {
        if (!armed || pendingSeek != null || host.tail !== ourTail) return
        armed = false
        CrossfadeTrace.log("seek disarmed", "no seek came within ${SeekCrossfadePolicy.ARM_IDLE_MS}ms")
        host.abort(null)
        host.schedule()
    }

    private fun moment(targetMs: Long) =
        SeekCrossfadePolicy.Moment(
            playing = session.isPlaying,
            crossfaderFree = SeekCrossfadePolicy.crossfaderFree(host.stage),
            live = session.isCurrentMediaItemLive,
            positionMs = session.currentPosition,
            targetMs = targetMs,
            durationMs = session.duration,
            speed = session.playbackParameters.speed,
            songFadeMs = host.settings.fadeMs,
            leadMs = leadMs,
        )

    private fun startTail(
        item: MediaItem,
        positionMs: Long,
        speed: Float,
    ) {
        gain = session.volume
        host.abort(null)
        pressedAtMs = SystemClock.elapsedRealtime()
        steps.start(pressedAtMs)
        playoutAtMs = null
        sessionAnchor = PositionAnchor()
        tailStartMs = positionMs + (leadMs * speed).toLong()
        host.startSkipTail(item.mediaId, gain, settings.fadeMs) {
            volume = 0f
            addAnalyticsListener(tailListener)
            setMediaItem(item, tailStartMs)
            playWhenReady = true
            prepare()
        }
        ourTail = host.tail
    }

    private fun holdSeek(
        seek: (Long) -> Unit,
        targetMs: Long,
        fromMs: Long,
        mediaId: String,
    ) {
        pendingSeek = seek
        landing.start(targetMs, pressedAtMs)
        CrossfadeTrace.log("seek held", "id=$mediaId from=${fromMs}ms to=${targetMs}ms lead=${leadMs}ms")
        handler.post(holdStep)
    }

    /** Where a held seek lands if it goes through now, or null when no seek is held. */
    fun heldPositionMs(): Long? {
        if (pendingSeek == null) return null
        val landsAt = landing.at(SystemClock.elapsedRealtime(), session.isPlaying, session.playbackParameters.speed)
        return session.duration.takeIf { it != C.TIME_UNSET && it > 0L }?.let { landsAt.coerceAtMost(it) } ?: landsAt
    }

    fun carries(player: ExoPlayer?): Boolean = player != null && player === ourTail

    /** After the hand-off, the tail still sounds the old spot while the session loads the new one. */
    fun covering(): Boolean = pendingSeek == null && carries(host.tail) && host.stage == CrossfadeStage.WAITING_FOR_NEXT_SONG

    /** Drops the fade, not the seek: one still waiting for its tail goes through plainly. */
    fun flush() {
        handler.removeCallbacks(holdStep)
        handler.removeCallbacks(swapStep)
        handler.removeCallbacks(lateStep)
        handler.removeCallbacks(disarmStep)
        armed = false
        ourTail = null
        val at = heldPositionMs() ?: return
        val seek = pendingSeek ?: return
        pendingSeek = null
        quietly { seek(at) }
    }

    private fun hold() {
        if (pendingSeek == null || host.tail !== ourTail) return
        val now = SystemClock.elapsedRealtime()
        sessionAnchor.estimate(session.currentPosition, now, session.playbackParameters.speed)
        val playoutAt = playoutAtMs
        if (playoutAt != null && System.currentTimeMillis() >= playoutAt) {
            beginSwap(playoutAt, now)
            return
        }
        if (now - pressedAtMs >= SeekCrossfadePolicy.HOLD_MS) {
            CrossfadeTrace.log("seek plain", "the tail was not heard after ${now - pressedAtMs}ms ${steps.summary()}")
            host.abort(null)
            host.schedule()
            return
        }
        handler.postDelayed(holdStep, FADE_STEP_MS)
    }

    private fun beginSwap(
        playoutAt: Long,
        now: Long,
    ) {
        val speed = session.playbackParameters.speed
        val tailMs = tailStartMs + ((System.currentTimeMillis() - playoutAt) * speed).toLong()
        val apartMs = tailMs - sessionAnchor.estimate(session.currentPosition, now, speed)
        leadMs = CrossfadePolicy.learnedSkipLeadMs(leadMs, apartMs)
        CrossfadeTrace.log("seek hand-off", "waited=${now - pressedAtMs}ms apart=${apartMs}ms nextLead=${leadMs}ms ${steps.summary()}")
        swapBeganAtMs = now
        handler.post(swapStep)
    }

    private fun swap() {
        val tail = host.tail
        if (pendingSeek == null || tail == null || tail !== ourTail) return
        val progress = CrossfadePolicy.progress(SystemClock.elapsedRealtime() - swapBeganAtMs, SeekCrossfadePolicy.SWAP_MS)
        tail.volume = gain * progress
        host.scaleSession(1f - progress)
        if (progress < 1f) {
            handler.postDelayed(swapStep, FADE_STEP_MS)
            return
        }
        handOff()
    }

    private fun handOff() {
        val at = heldPositionMs() ?: return
        val seek = pendingSeek ?: return
        pendingSeek = null
        host.restoreTailGain()
        host.scaleSession(0f)
        quietly { seek(at) }
        if (session.isPlaying) {
            host.startFade(late = false)
        } else {
            host.waitForNextSong()
            handler.postDelayed(lateStep, CrossfadePolicy.LATE_NEXT_SONG_MS)
        }
    }

    /** The new position is still loading, so the old one fades out anyway and the new one comes in quickly. */
    private fun nextLate() {
        if (host.tail === ourTail && host.stage == CrossfadeStage.WAITING_FOR_NEXT_SONG && !session.isPlaying) {
            host.startFade(late = true)
        }
    }
}

/**
 * Where a held seek lands: its target, moved on for as long as the old position plays while it waits.
 * The media session reports the seek as playing from the moment it is pressed, so landing here keeps
 * the seek bar from jumping back at the hand-off (#2790).
 */
internal class HeldSeekLanding {
    private var positionMs = 0.0
    private var atMs = 0L

    fun start(
        targetMs: Long,
        nowMs: Long,
    ) {
        positionMs = targetMs.toDouble()
        atMs = nowMs
    }

    fun at(
        nowMs: Long,
        playing: Boolean,
        speed: Float,
    ): Long {
        if (playing && nowMs > atMs) positionMs += (nowMs - atMs) * speed.toDouble()
        atMs = nowMs
        return positionMs.toLong()
    }
}

/**
 * When each step of a seek tail's start came, in ms after the press, for the trace (#2790): its first
 * load, the format, the decoder, READY, the audio track, playing, and the audio position first moving.
 */
internal class TailStartSteps {
    private val stepsMs = LinkedHashMap<String, Long>()
    private var pressedAtMs = 0L

    fun start(nowMs: Long) {
        stepsMs.clear()
        pressedAtMs = nowMs
    }

    fun mark(
        step: String,
        atMs: Long,
    ) {
        stepsMs.putIfAbsent(step, atMs - pressedAtMs)
    }

    fun summary(): String = stepsMs.entries.joinToString(" ") { (step, ms) -> "$step=${ms}ms" }
}
