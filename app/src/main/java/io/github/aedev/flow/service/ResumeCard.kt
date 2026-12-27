package io.github.aedev.flow.service

import android.content.Context
import android.service.media.MediaBrowserService.BrowserRoot
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionCommands
import io.github.aedev.flow.player.GlobalPlayerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Whether Android may keep a finished player's card with a Play button. It asks the music service that
 * for every card of the app, so for a video it would keep a card that starts the last song (#2996).
 * Once its own notification controller is connected, Media3 answers with that controller's commands and
 * never calls `onConnect`, so the refusal is those commands without the library root.
 */
@UnstableApi
internal class ResumeCard(
    private val context: Context,
    private val session: MediaSession,
    private val commands: SessionCommands,
    private val musicPlaying: () -> Boolean,
) {
    private var settingOn = true
    private var applied: Boolean? = null

    fun attach(
        scope: CoroutineScope,
        setting: Flow<Boolean>,
    ) {
        scope.launch {
            setting.distinctUntilChanged().collect {
                settingOn = it
                refresh()
            }
        }
        scope.launch {
            GlobalPlayerState.playerState
                .map { it.currentVideoId != null }
                .distinctUntilChanged()
                .collect { refresh() }
        }
    }

    fun refresh() {
        val controller = session.mediaNotificationControllerInfo ?: return
        if (isKept() == applied) return
        session.setAvailableCommands(controller, commandsFor(controller), MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS)
    }

    fun refuses(controller: MediaSession.ControllerInfo): Boolean =
        controller.connectionHints.getBoolean(BrowserRoot.EXTRA_RECENT) && !isKept()

    fun commandsFor(controller: MediaSession.ControllerInfo): SessionCommands {
        if (!session.isMediaNotificationController(controller)) return commands
        val kept = isKept()
        applied = kept
        return if (kept) commands else commands.buildUpon().remove(SessionCommand.COMMAND_CODE_LIBRARY_GET_LIBRARY_ROOT).build()
    }

    private fun isKept() =
        keepsResumeCard(
            videoLoaded = GlobalPlayerState.playerState.value.currentVideoId != null,
            musicPlaying = musicPlaying(),
            musicLoaded = session.player.currentMediaItem != null,
            settingOn = settingOn,
            cardAllowed = HeadphoneResume.isCardAllowed(context),
        )
}

/** [settingOn] counts while a song is loaded, because [cardAllowed] is written a moment after the song starts. */
internal fun keepsResumeCard(
    videoLoaded: Boolean,
    musicPlaying: Boolean,
    musicLoaded: Boolean,
    settingOn: Boolean,
    cardAllowed: Boolean,
): Boolean =
    when {
        videoLoaded && !musicPlaying -> false
        musicLoaded -> settingOn
        else -> cardAllowed
    }
