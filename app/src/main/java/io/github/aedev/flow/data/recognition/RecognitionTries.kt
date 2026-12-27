package io.github.aedev.flow.data.recognition

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

/** Seconds of audio heard before each try: two short early ones, then the full clip (#2803). */
internal val RECOGNITION_TRY_SCHEDULE_MS = listOf(3_000L, 6_000L, 12_000L)

/** What one try at matching the audio heard so far came back with. */
internal sealed interface TryOutcome {
    data class Match(
        val result: RecognitionResult,
    ) : TryOutcome

    data object NoMatch : TryOutcome

    data class Failed(
        val error: Throwable,
    ) : TryOutcome
}

/**
 * Listens through [chunks] and sends everything heard so far to [tryMatch] each time a point of
 * [scheduleMs] is reached, while the microphone keeps listening. The first match stops listening;
 * a no-match keeps listening for the next try; any other failure ends the recognition at once, so
 * an offline phone fails at the first try instead of after the whole clip.
 *
 * Tries run one at a time. A try still waiting on the network when the next point is reached is
 * not queued behind: the newest, longest clip replaces any the try has not started yet.
 * [onListeningDone] runs once the microphone has stopped without a match.
 */
internal suspend fun recognizeWhileListening(
    chunks: Flow<ByteArray>,
    bytesPerSecond: Int,
    scheduleMs: List<Long> = RECOGNITION_TRY_SCHEDULE_MS,
    onListeningDone: () -> Unit = {},
    tryMatch: suspend (pcm: ByteArray) -> TryOutcome,
): TryOutcome =
    coroutineScope {
        val clips = Channel<ByteArray>(Channel.CONFLATED)
        val listening =
            launch {
                val heard = ByteArrayOutputStream()
                var next = 0
                chunks.collect { chunk ->
                    heard.write(chunk)
                    while (next < scheduleMs.size && heard.size() >= bytesFor(scheduleMs[next], bytesPerSecond)) {
                        clips.trySend(heard.toByteArray())
                        next++
                    }
                }
                check(heard.size() > 0) { "No audio was captured" }
                if (next < scheduleMs.size) clips.trySend(heard.toByteArray())
                onListeningDone()
                clips.close()
            }
        var outcome: TryOutcome = TryOutcome.NoMatch
        for (clip in clips) {
            outcome = tryMatch(clip)
            if (outcome !is TryOutcome.NoMatch) {
                listening.cancel()
                break
            }
        }
        outcome
    }

private fun bytesFor(
    ms: Long,
    bytesPerSecond: Int,
): Long = ms * bytesPerSecond / 1_000L
