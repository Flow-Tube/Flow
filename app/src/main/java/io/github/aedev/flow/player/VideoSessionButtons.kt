package io.github.aedev.flow.player

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.core.content.IntentCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.NotificationButton
import io.github.aedev.flow.data.local.NotificationButtonPair
import androidx.media3.session.R as SessionR

/** What the video notification's seek, repeat and shuffle buttons show and do. */
internal object VideoSessionControls {
    /** [seekStepSeconds] is null while the card keeps previous and next. */
    data class State(
        val videoLooping: Boolean,
        val queueLooping: Boolean,
        val queueShuffled: Boolean,
        val queueSize: Int,
        val seekStepSeconds: Int? = null,
        val extras: NotificationButtonPair = NotificationButtonPair.REPEAT_SHUFFLE,
    ) {
        val hasQueue: Boolean get() = queueSize > 1

        val repeat: RepeatMode
            get() = videoRepeatMode(queueLoop = queueLooping && hasQueue, videoLoop = videoLooping)

        /**
         * The extra buttons in the order they are offered, the chosen two first: the card draws only as
         * many as fit. Shuffle needs a queue, and Close is offered only when chosen.
         */
        val extraButtons: List<NotificationButton>
            get() =
                buildList {
                    add(NotificationButton.REPEAT)
                    if (hasQueue) add(NotificationButton.SHUFFLE)
                    if (NotificationButton.CLOSE in extras) add(NotificationButton.CLOSE)
                }.sortedByDescending { it in extras }
    }

    data class LoopTarget(
        val videoLoop: Boolean,
        val queueLoop: Boolean,
    )

    data class SeekIcons(
        val back: Int,
        val forward: Int,
    )

    /** The card's seek step: the double-tap step, or [DEFAULT_SEEK_STEP_SECONDS] while double tap is off. */
    fun seekStepSeconds(
        enabled: Boolean,
        doubleTapSeconds: Int,
    ): Int? = if (enabled) doubleTapSeconds.takeIf { it > 0 } ?: DEFAULT_SEEK_STEP_SECONDS else null

    /** Media3 draws numbered icons for 5, 10, 15 and 30 seconds only. */
    @OptIn(UnstableApi::class)
    fun seekIcons(seconds: Int): SeekIcons =
        when (seconds) {
            5 -> SeekIcons(CommandButton.ICON_SKIP_BACK_5, CommandButton.ICON_SKIP_FORWARD_5)
            10 -> SeekIcons(CommandButton.ICON_SKIP_BACK_10, CommandButton.ICON_SKIP_FORWARD_10)
            15 -> SeekIcons(CommandButton.ICON_SKIP_BACK_15, CommandButton.ICON_SKIP_FORWARD_15)
            30 -> SeekIcons(CommandButton.ICON_SKIP_BACK_30, CommandButton.ICON_SKIP_FORWARD_30)
            else -> SeekIcons(CommandButton.ICON_SKIP_BACK, CommandButton.ICON_SKIP_FORWARD)
        }

    /** The same icons as [seekIcons], as the drawables a picture-in-picture button takes. */
    fun seekDrawables(seconds: Int): SeekIcons =
        when (seconds) {
            5 -> SeekIcons(SessionR.drawable.media3_icon_skip_back_5, SessionR.drawable.media3_icon_skip_forward_5)
            10 -> SeekIcons(SessionR.drawable.media3_icon_skip_back_10, SessionR.drawable.media3_icon_skip_forward_10)
            15 -> SeekIcons(SessionR.drawable.media3_icon_skip_back_15, SessionR.drawable.media3_icon_skip_forward_15)
            30 -> SeekIcons(SessionR.drawable.media3_icon_skip_back_30, SessionR.drawable.media3_icon_skip_forward_30)
            else -> SeekIcons(SessionR.drawable.media3_icon_skip_back, SessionR.drawable.media3_icon_skip_forward)
        }

    /** [positionMs] moved by [deltaMs], kept inside the video when its length is known ([durationMs] < 0 when not). */
    fun seekTarget(
        positionMs: Long,
        deltaMs: Long,
        durationMs: Long,
    ): Long {
        val target = (positionMs + deltaMs).coerceAtLeast(0L)
        return if (durationMs >= 0L) target.coerceAtMost(durationMs) else target
    }

    const val DEFAULT_SEEK_STEP_SECONDS = 10

    /** Off, then the whole queue, then this video; a single video goes straight to looping itself. */
    fun nextLoop(state: State): LoopTarget {
        val next = state.repeat.next().let { if (it == RepeatMode.ALL && !state.hasQueue) RepeatMode.ONE else it }
        return LoopTarget(videoLoop = next == RepeatMode.ONE, queueLoop = next == RepeatMode.ALL)
    }
}

/**
 * Seek, repeat, shuffle and close on the video session, for the media card and older notifications. The last
 * three are session commands because the queue lives in the app: the player only ever holds the
 * current video. Seek buttons in the back and forward slots take the place of previous and next there,
 * while media keys keep using previous and next.
 * [onMediaKey] takes a media key first and returns true when it handled it elsewhere.
 */
@OptIn(UnstableApi::class)
internal class VideoSessionButtons(
    private val context: Context,
    private val currentState: () -> VideoSessionControls.State,
    private val onLoop: (VideoSessionControls.LoopTarget) -> Unit,
    private val onShuffle: (Boolean) -> Unit,
    private val onClose: () -> Unit,
    private val onMediaKey: (KeyEvent) -> Boolean,
) {
    val callback: MediaSession.Callback =
        object : MediaSession.Callback {
            // Not super.onConnect: in Media3 1.11 it is an empty placeholder.
            override fun onConnectAsync(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
            ): ListenableFuture<MediaSession.ConnectionResult> {
                val result = mediaButtonConnection(session, controller)
                if (controller.isTrusted) {
                    result.setAvailableSessionCommands(
                        MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                            .buildUpon()
                            .add(REPEAT)
                            .add(SHUFFLE)
                            .add(CLOSE)
                            .build(),
                    )
                }
                return Futures.immediateFuture(result.build())
            }

            override fun onMediaButtonEvent(
                session: MediaSession,
                controllerInfo: MediaSession.ControllerInfo,
                intent: Intent,
            ): Boolean {
                val key = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                if (key != null && onMediaKey(key)) return true
                return super.onMediaButtonEvent(session, controllerInfo, intent)
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle,
            ): ListenableFuture<SessionResult> {
                val state = currentState()
                when (customCommand.customAction) {
                    REPEAT.customAction -> onLoop(VideoSessionControls.nextLoop(state))
                    SHUFFLE.customAction -> if (state.hasQueue) onShuffle(!state.queueShuffled)
                    CLOSE.customAction -> onClose()
                    else -> return super.onCustomCommand(session, controller, customCommand, args)
                }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
        }

    fun buttons(state: VideoSessionControls.State): List<CommandButton> =
        state.seekStepSeconds?.let(::seekButtons).orEmpty() +
            state.extraButtons.mapNotNull { button ->
                when (button) {
                    NotificationButton.REPEAT -> repeatButton(state)
                    NotificationButton.SHUFFLE -> shuffleButton(state)
                    NotificationButton.CLOSE -> closeButton()
                    NotificationButton.LIKE -> null
                }
            }

    private fun repeatButton(state: VideoSessionControls.State): CommandButton {
        val (repeatIcon, repeatIconRes) =
            when (state.repeat) {
                RepeatMode.ONE -> CommandButton.ICON_REPEAT_ONE to R.drawable.ic_repeat_one_on
                RepeatMode.ALL -> CommandButton.ICON_REPEAT_ALL to R.drawable.ic_repeat_on
                RepeatMode.OFF -> CommandButton.ICON_REPEAT_OFF to R.drawable.ic_repeat
            }
        return CommandButton
            .Builder(repeatIcon)
            .setDisplayName(context.getString(R.string.repeat))
            .setCustomIconResId(repeatIconRes)
            .setSessionCommand(REPEAT)
            .setSlots(CommandButton.SLOT_OVERFLOW)
            .build()
    }

    private fun shuffleButton(state: VideoSessionControls.State): CommandButton =
        CommandButton
            .Builder(if (state.queueShuffled) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF)
            .setDisplayName(context.getString(R.string.shuffle))
            .setCustomIconResId(if (state.queueShuffled) R.drawable.ic_shuffle_on else R.drawable.ic_shuffle)
            .setSessionCommand(SHUFFLE)
            .setSlots(CommandButton.SLOT_OVERFLOW)
            .build()

    private fun closeButton(): CommandButton =
        CommandButton
            .Builder(CommandButton.ICON_STOP)
            .setDisplayName(context.getString(R.string.close))
            .setCustomIconResId(R.drawable.ic_close)
            .setSessionCommand(CLOSE)
            .setSlots(CommandButton.SLOT_OVERFLOW)
            .build()

    private fun seekButtons(seconds: Int): List<CommandButton> {
        val icons = VideoSessionControls.seekIcons(seconds)
        val back =
            CommandButton
                .Builder(icons.back)
                .setDisplayName(context.resources.getQuantityString(R.plurals.video_notification_seek_back, seconds, seconds))
                .setPlayerCommand(Player.COMMAND_SEEK_BACK)
                .setSlots(CommandButton.SLOT_BACK)
                .build()
        val forward =
            CommandButton
                .Builder(icons.forward)
                .setDisplayName(context.resources.getQuantityString(R.plurals.video_notification_seek_forward, seconds, seconds))
                .setPlayerCommand(Player.COMMAND_SEEK_FORWARD)
                .setSlots(CommandButton.SLOT_FORWARD)
                .build()
        return listOf(back, forward)
    }

    private companion object {
        val REPEAT = SessionCommand("flow.video.REPEAT", Bundle.EMPTY)
        val SHUFFLE = SessionCommand("flow.video.SHUFFLE", Bundle.EMPTY)
        val CLOSE = SessionCommand("flow.video.CLOSE", Bundle.EMPTY)
    }
}
