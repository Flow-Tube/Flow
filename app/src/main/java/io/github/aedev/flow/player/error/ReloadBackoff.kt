package io.github.aedev.flow.player.error

import io.github.aedev.flow.player.config.PlayerConfig
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withTimeoutOrNull

/**
 * How long the reload after a playback error waits. The first reload of an incident waits
 * [firstDelayMs]. Each one that follows before playback has stayed up for [quietMs] waits twice as long,
 * up to [maxDelayMs]: a stream that keeps failing, as it does with no connection, used to be stopped,
 * cleared and loaded again every second for as long as the outage lasted, under the player's wake lock.
 */
internal class ReloadBackoff(
    private val firstDelayMs: Long = PlayerConfig.ERROR_RETRY_DELAY_MS,
    private val maxDelayMs: Long = PlayerConfig.ERROR_RETRY_MAX_DELAY_MS,
    private val quietMs: Long = PlayerConfig.ERROR_RETRY_QUIET_MS,
) {
    private var failures = 0
    private var lastDueAtMs = 0L
    private var videoId: String? = null

    /** The wait before the reload asked for at [nowMs] while [playingVideoId] is loaded. */
    fun nextDelayMs(
        nowMs: Long,
        playingVideoId: String?,
    ): Long {
        val settled = failures > 0 && nowMs - lastDueAtMs >= quietMs
        if (settled || playingVideoId != videoId) failures = 0
        videoId = playingVideoId
        val delayMs = (firstDelayMs shl failures.coerceAtMost(MAX_DOUBLINGS)).coerceIn(firstDelayMs, maxDelayMs)
        failures++
        lastDueAtMs = nowMs + delayMs
        return delayMs
    }

    /** Whether [delayMs] is the plain first wait, which runs exactly as a reload always has. */
    fun isFirst(delayMs: Long): Boolean = delayMs <= firstDelayMs

    private companion object {
        const val MAX_DOUBLINGS = 20
    }
}

/**
 * Waits out [delayMs] before a reload, or less when the connection comes back first: [connectivity] says
 * whether the device is online, now and on each change. A connection that cannot be watched only means
 * the whole wait.
 */
internal suspend fun awaitReloadTurn(
    delayMs: Long,
    connectivity: Flow<Boolean>,
) {
    withTimeoutOrNull(delayMs) {
        // The first value is the state the failure happened in, so only a later "online" is a return.
        connectivity.catch { }.drop(1).firstOrNull { it } ?: awaitCancellation()
    }
}
