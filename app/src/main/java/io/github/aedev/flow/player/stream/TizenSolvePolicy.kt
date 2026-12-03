package io.github.aedev.flow.player.stream

/** Which player supplied the signature timestamp a TV_TIZEN request carries. */
internal enum class TimestampSource { REMOTE, LOCAL }

internal enum class NSolver { LOCAL, REMOTE }

/** One source's signature timestamp, or why it has none. */
internal sealed interface TimestampLookup {
    data class Found(
        val value: Int,
    ) : TimestampLookup

    data class Missing(
        val reason: String,
    ) : TimestampLookup
}

internal sealed interface TimestampChoice {
    /** @param remoteMiss why the remote decoder had none, when the local player stood in. */
    data class Chosen(
        val value: Int,
        val source: TimestampSource,
        val remoteMiss: String?,
    ) : TimestampChoice

    data class None(
        val reason: String,
    ) : TimestampChoice
}

/**
 * @param remotePlayerId the player to hand the remote decoder; null means its latest.
 * @param remoteSignatures whether ciphered formats can be solved at all.
 */
internal data class TizenDecodePlan(
    val nOrder: List<NSolver>,
    val remotePlayerId: String?,
    val remoteSignatures: Boolean,
)

internal object TizenSolvePolicy {
    /** The remote decoder's timestamp, else the local player's; [local] is only asked when needed. */
    suspend fun chooseTimestamp(
        remote: suspend () -> TimestampLookup,
        local: suspend () -> TimestampLookup,
    ): TimestampChoice {
        val remoteMiss =
            when (val found = remote()) {
                is TimestampLookup.Found -> return TimestampChoice.Chosen(found.value, TimestampSource.REMOTE, null)
                is TimestampLookup.Missing -> found.reason
            }
        return when (val found = local()) {
            is TimestampLookup.Found -> {
                TimestampChoice.Chosen(found.value, TimestampSource.LOCAL, remoteMiss)
            }

            is TimestampLookup.Missing -> {
                TimestampChoice.None("no signature timestamp: latest-player $remoteMiss, local player ${found.reason}")
            }
        }
    }

    /**
     * Signatures and `n` only verify against the player whose timestamp the request carried. The
     * local script therefore goes first only when it is that player, and the remote decoder is
     * pointed at the local player when the local timestamp was sent.
     */
    fun decodePlan(
        source: TimestampSource,
        remotePlayerId: String?,
        localPlayerHash: String?,
    ): TizenDecodePlan =
        when {
            source == TimestampSource.LOCAL && localPlayerHash != null -> {
                TizenDecodePlan(listOf(NSolver.LOCAL, NSolver.REMOTE), localPlayerHash, remoteSignatures = true)
            }

            source == TimestampSource.LOCAL -> {
                TizenDecodePlan(listOf(NSolver.LOCAL), null, remoteSignatures = false)
            }

            remotePlayerId != null && remotePlayerId == localPlayerHash -> {
                TizenDecodePlan(listOf(NSolver.LOCAL, NSolver.REMOTE), null, remoteSignatures = true)
            }

            else -> {
                TizenDecodePlan(listOf(NSolver.REMOTE), null, remoteSignatures = true)
            }
        }
}
