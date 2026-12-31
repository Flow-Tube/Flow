package io.github.aedev.flow.ui.screens.shorts

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.withIndex

private val RETRY_WAITS_MS = longArrayOf(1_000L, 2_000L, 4_000L, 8_000L)

/**
 * Looks the reel on screen up again after its first lookup found no streams: a few tries, further apart
 * each time, and the same tries once more whenever [online] comes back. Returns when [prepare] found the
 * streams (true) or once [isRefused] says YouTube answered and will not play it (false).
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal suspend fun retryReelLookup(
    online: Flow<Boolean>,
    isRefused: () -> Boolean,
    prepare: suspend () -> Boolean,
): Boolean =
    online
        .distinctUntilChanged()
        // The first round runs whatever the signal says: a working network Android never validated reads as offline.
        .withIndex()
        .filter { (index, reachable) -> index == 0 || reachable }
        .transformLatest {
            for (wait in RETRY_WAITS_MS) {
                if (isRefused()) return@transformLatest emit(false)
                delay(wait)
                if (prepare()) return@transformLatest emit(true)
            }
            if (isRefused()) emit(false)
        }.first()

/**
 * Loads the reel on screen again when its player gave up on the connection, which it never does by itself:
 * the tries of [retryReelLookup], each started only once the one before it was [lost] too. A reel that
 * plays, or that failed for another reason, is left alone. Runs until cancelled.
 */
internal suspend fun reloadLostReel(
    lost: Flow<Boolean>,
    online: Flow<Boolean>,
    reload: () -> Unit,
) {
    lost.first { it }
    retryReelLookup(online, isRefused = { false }) {
        if (lost.first()) reload()
        lost.first { it }
        false
    }
}

/**
 * Looks the reel on screen up again when its player stopped for good, such as on a stream YouTube refuses
 * (#3130): at most [failure]'s tries, so a reel that is always refused cannot loop. Then the viewer is told,
 * and each Retry starts over. Runs until cancelled.
 */
internal suspend fun recoverStoppedReel(
    stopped: Flow<Boolean>,
    failure: ShortsReelFailure,
    reload: suspend () -> Unit,
) {
    while (true) {
        stopped.first { it }
        if (!failure.takeTry()) failure.awaitRetry()
        reload()
    }
}

/** What the reel on screen has left to try after a failure, and whether the viewer sees that it failed. */
@Stable
internal class ShortsReelFailure {
    var failedShortId by mutableStateOf<String?>(null)
        private set

    private var shortId: String? = null
    private var triesLeft = MAX_RELOADS
    private val retries = Channel<Unit>(Channel.CONFLATED)

    fun start(shortId: String) {
        this.shortId = shortId
        failedShortId = null
        triesLeft = MAX_RELOADS
        retries.tryReceive()
    }

    fun takeTry(): Boolean = (triesLeft > 0).also { if (it) triesLeft-- }

    /** Shows the failure until the viewer asks for another round. */
    suspend fun awaitRetry() {
        failedShortId = shortId
        retries.receive()
        failedShortId = null
        triesLeft = MAX_RELOADS
    }

    fun retry() {
        retries.trySend(Unit)
    }

    private companion object {
        const val MAX_RELOADS = 2
    }
}

/** Whether the player stopped because the connection failed: now, and at every change. Collect on the player's thread. */
internal fun Player.connectionLost(): Flow<Boolean> = errorMatches { it.isConnectionLoss() }

/** Whether the player stopped for any other reason, which no new try with the same streams would fix. */
internal fun Player.stoppedForGood(): Flow<Boolean> = errorMatches { it != null && !it.isConnectionLoss() }

private fun Player.errorMatches(matches: (PlaybackException?) -> Boolean): Flow<Boolean> =
    callbackFlow {
        val listener =
            object : Player.Listener {
                override fun onPlayerErrorChanged(error: PlaybackException?) {
                    trySend(matches(error))
                }
            }
        addListener(listener)
        trySend(matches(playerError))
        awaitClose { removeListener(listener) }
    }

private fun PlaybackException?.isConnectionLoss(): Boolean =
    this?.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
        this?.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
