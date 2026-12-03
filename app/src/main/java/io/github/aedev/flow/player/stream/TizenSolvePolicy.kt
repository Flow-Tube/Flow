package io.github.aedev.flow.player.stream

/** Which player supplied the signature timestamp a TV_TIZEN request carries. */
internal enum class TimestampSource { REMOTE, LOCAL }

internal enum class Solver { LOCAL, REMOTE }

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
 * @param order the solvers signatures and `n` go through, first to last.
 * @param remotePlayerId the player to hand the remote decoder; null means its latest.
 */
internal data class TizenDecodePlan(
    val order: List<Solver>,
    val remotePlayerId: String?,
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
                TizenDecodePlan(listOf(Solver.LOCAL, Solver.REMOTE), localPlayerHash)
            }

            source == TimestampSource.LOCAL -> {
                TizenDecodePlan(listOf(Solver.LOCAL), null)
            }

            remotePlayerId != null && remotePlayerId == localPlayerHash -> {
                TizenDecodePlan(listOf(Solver.LOCAL, Solver.REMOTE), null)
            }

            else -> {
                TizenDecodePlan(listOf(Solver.REMOTE), null)
            }
        }

    /**
     * Each of [challenges] solved by the first solver in [order] that can: the local script one at a
     * time, stopping at its first failure since that is a property of the script, then the remote
     * decoder in one batch for the rest. Unsolved challenges are absent.
     */
    suspend fun solveInOrder(
        challenges: Collection<String>,
        order: List<Solver>,
        local: suspend (String) -> String?,
        remote: suspend (Collection<String>) -> Map<String, String>,
    ): Map<String, String> {
        val solved = mutableMapOf<String, String>()
        for (solver in order) {
            val pending = challenges.filterNot { it in solved }
            if (pending.isEmpty()) break
            when (solver) {
                Solver.LOCAL -> {
                    for (challenge in pending) solved[challenge] = local(challenge) ?: break
                }

                Solver.REMOTE -> {
                    solved += remote(pending).filterKeys { it in pending }
                }
            }
        }
        return solved
    }
}
