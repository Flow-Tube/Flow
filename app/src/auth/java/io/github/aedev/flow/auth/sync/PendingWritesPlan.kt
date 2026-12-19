package io.github.aedev.flow.auth.sync

import kotlinx.serialization.Serializable

/**
 * A change that could not reach the account because the network was down: a song or video put in or taken out of one
 * of the account's playlists ([playlistId]), a channel followed or dropped ([channelId]), or a history ping ([pingUrl]).
 */
@Serializable
internal data class PendingWrite(
    val videoId: String = "",
    val atMs: Long,
    val playlistId: String? = null,
    val saved: Boolean = true,
    val pingUrl: String? = null,
    val music: Boolean = false,
    val channelId: String? = null,
)

@Serializable
internal data class PendingWritesRecord(
    val writes: List<PendingWrite> = emptyList(),
)

/** Writes are dropped after this long unsent: by then the viewer's choice may be long stale. */
internal const val PENDING_WRITE_MAX_MS = 7 * 24 * 60 * 60_000L

/** At most this many writes wait, the oldest going first; a long offline session cannot grow the file without end. */
internal const val PENDING_WRITES_MAX = 500

/** [write] at the end; of the changes to one song in one playlist, or to one channel, only the latest stays. */
internal fun PendingWritesRecord?.queued(write: PendingWrite): PendingWritesRecord {
    val writes = this?.writes.orEmpty()
    val kept =
        if (write.pingUrl != null) {
            writes
        } else {
            writes.filterNot {
                it.pingUrl == null &&
                    it.playlistId == write.playlistId &&
                    it.videoId == write.videoId &&
                    it.channelId == write.channelId
            }
        }
    return PendingWritesRecord((kept + write).takeLast(PENDING_WRITES_MAX))
}

/** What a drain does with each write it tried: [sent] went (or YouTube refused it for good), [kept] waits for the network. */
internal fun PendingWritesRecord?.afterDrain(
    tried: Map<PendingWrite, Boolean?>,
    nowMs: Long,
): PendingWritesRecord =
    PendingWritesRecord(
        this?.writes.orEmpty().filter { write ->
            nowMs - write.atMs < PENDING_WRITE_MAX_MS && (write !in tried || tried[write] == null)
        },
    )
