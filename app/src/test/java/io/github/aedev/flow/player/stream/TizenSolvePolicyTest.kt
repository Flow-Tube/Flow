package io.github.aedev.flow.player.stream

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test

class TizenSolvePolicyTest {
    @Test
    fun `the remote timestamp is used without asking the local player`() =
        runTest {
            var localAsked = false

            val choice =
                TizenSolvePolicy.chooseTimestamp(
                    remote = { TimestampLookup.Found(20787) },
                    local = {
                        localAsked = true
                        TimestampLookup.Found(1)
                    },
                )

            assertThat(choice).isEqualTo(TimestampChoice.Chosen(20787, TimestampSource.REMOTE, remoteMiss = null))
            assertThat(localAsked).isFalse()
        }

    @Test
    fun `the local player stands in when the remote decoder has none, keeping why`() =
        runTest {
            val choice =
                TizenSolvePolicy.chooseTimestamp(
                    remote = { TimestampLookup.Missing("timeout") },
                    local = { TimestampLookup.Found(20787) },
                )

            assertThat(choice).isEqualTo(TimestampChoice.Chosen(20787, TimestampSource.LOCAL, remoteMiss = "timeout"))
        }

    @Test
    fun `with neither source the refusal names both reasons`() =
        runTest {
            val choice =
                TizenSolvePolicy.chooseTimestamp(
                    remote = { TimestampLookup.Missing("HTTP 503") },
                    local = { TimestampLookup.Missing("timeout") },
                )

            assertThat(choice)
                .isEqualTo(TimestampChoice.None("no signature timestamp: latest-player HTTP 503, local player timeout"))
        }

    @Test
    fun `a local timestamp solves locally first and points the remote decoder at the local player`() {
        val plan = TizenSolvePolicy.decodePlan(TimestampSource.LOCAL, remotePlayerId = null, localPlayerHash = "21c1f4b5")

        assertThat(plan).isEqualTo(TizenDecodePlan(listOf(Solver.LOCAL, Solver.REMOTE), "21c1f4b5"))
    }

    @Test
    fun `a local timestamp from an unknown player is solved locally only`() {
        val plan = TizenSolvePolicy.decodePlan(TimestampSource.LOCAL, remotePlayerId = "21c1f4b5", localPlayerHash = null)

        assertThat(plan).isEqualTo(TizenDecodePlan(listOf(Solver.LOCAL), null))
    }

    @Test
    fun `a remote timestamp from the same player as the local script solves locally first`() {
        val plan = TizenSolvePolicy.decodePlan(TimestampSource.REMOTE, remotePlayerId = "21c1f4b5", localPlayerHash = "21c1f4b5")

        assertThat(plan).isEqualTo(TizenDecodePlan(listOf(Solver.LOCAL, Solver.REMOTE), null))
    }

    @Test
    fun `a remote timestamp from a different player stays on the remote decoder`() {
        val plan = TizenSolvePolicy.decodePlan(TimestampSource.REMOTE, remotePlayerId = "21c1f4b5", localPlayerHash = "5203c085")

        assertThat(plan).isEqualTo(TizenDecodePlan(listOf(Solver.REMOTE), null))
    }

    @Test
    fun `an unknown local player keeps a remote timestamp on the remote decoder`() {
        val plan = TizenSolvePolicy.decodePlan(TimestampSource.REMOTE, remotePlayerId = "21c1f4b5", localPlayerHash = null)

        assertThat(plan.order).containsExactly(Solver.REMOTE)
    }

    @Test
    fun `local solving stops at its first failure and the remote decoder takes the rest in one batch`() =
        runTest {
            val localAsked = mutableListOf<String>()
            val remoteBatches = mutableListOf<Collection<String>>()

            val solved =
                TizenSolvePolicy.solveInOrder(
                    challenges = listOf("a", "b", "c"),
                    order = listOf(Solver.LOCAL, Solver.REMOTE),
                    local = { challenge ->
                        localAsked += challenge
                        if (challenge == "a") "A" else null
                    },
                    remote = { pending ->
                        remoteBatches += pending
                        pending.associateWith { it.uppercase() }
                    },
                )

            assertThat(solved).containsExactly("a", "A", "b", "B", "c", "C")
            assertThat(localAsked).containsExactly("a", "b").inOrder()
            assertThat(remoteBatches).containsExactly(listOf("b", "c"))
        }

    @Test
    fun `the remote decoder is not asked when the local script solves everything`() =
        runTest {
            var remoteAsked = false

            val solved =
                TizenSolvePolicy.solveInOrder(
                    challenges = listOf("a", "b"),
                    order = listOf(Solver.LOCAL, Solver.REMOTE),
                    local = { it.uppercase() },
                    remote = {
                        remoteAsked = true
                        emptyMap()
                    },
                )

            assertThat(solved).containsExactly("a", "A", "b", "B")
            assertThat(remoteAsked).isFalse()
        }

    @Test
    fun `answers the remote decoder was not asked for are dropped and unsolved challenges stay absent`() =
        runTest {
            val solved =
                TizenSolvePolicy.solveInOrder(
                    challenges = listOf("a", "b"),
                    order = listOf(Solver.REMOTE),
                    local = { error("local is not in the order") },
                    remote = { mapOf("a" to "A", "z" to "Z") },
                )

            assertThat(solved).containsExactly("a", "A")
        }
}
