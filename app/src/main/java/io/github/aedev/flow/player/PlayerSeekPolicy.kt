package io.github.aedev.flow.player

import androidx.media3.common.C

private const val UNKNOWN_LENGTH_END_GUARD_MS = 1_000L

internal fun isEndBoundarySeek(
    requestedPositionMs: Long,
    durationMs: Long,
): Boolean =
    durationMs > 0L &&
        durationMs != C.TIME_UNSET &&
        requestedPositionMs >= durationMs

/**
 * Where a seek to [requestedPositionMs] lands. A load opened past a stream's last media has nothing
 * to read and fails, and a SABR source rebuilt after a stall has no duration for its first seconds,
 * so a video seek then stops [UNKNOWN_LENGTH_END_GUARD_MS] short of YouTube's whole-second
 * [lengthSeconds], which can round past the stream's real end.
 */
internal fun seekTarget(
    requestedPositionMs: Long,
    durationMs: Long,
    isLive: Boolean,
    lengthSeconds: Long,
): Long {
    val end =
        durationMs.takeIf { it > 0L && it != C.TIME_UNSET }
            ?: lengthSeconds
                .takeIf { !isLive && it > 0L }
                ?.let { (it * 1_000L - UNKNOWN_LENGTH_END_GUARD_MS).coerceAtLeast(0L) }
            ?: Long.MAX_VALUE
    return requestedPositionMs.coerceIn(0L, end)
}
