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
    fun `a local timestamp solves n locally first and points the remote decoder at the local player`() {
        val plan = TizenSolvePolicy.decodePlan(TimestampSource.LOCAL, remotePlayerId = null, localPlayerHash = "21c1f4b5")

        assertThat(plan).isEqualTo(TizenDecodePlan(listOf(NSolver.LOCAL, NSolver.REMOTE), "21c1f4b5", remoteSignatures = true))
    }

    @Test
    fun `a local timestamp from an unknown player never asks the remote decoder`() {
        val plan = TizenSolvePolicy.decodePlan(TimestampSource.LOCAL, remotePlayerId = "21c1f4b5", localPlayerHash = null)

        assertThat(plan).isEqualTo(TizenDecodePlan(listOf(NSolver.LOCAL), null, remoteSignatures = false))
    }

    @Test
    fun `a remote timestamp from the same player as the local script solves n locally first`() {
        val plan = TizenSolvePolicy.decodePlan(TimestampSource.REMOTE, remotePlayerId = "21c1f4b5", localPlayerHash = "21c1f4b5")

        assertThat(plan).isEqualTo(TizenDecodePlan(listOf(NSolver.LOCAL, NSolver.REMOTE), null, remoteSignatures = true))
    }

    @Test
    fun `a remote timestamp from a different player stays on the remote decoder`() {
        val plan = TizenSolvePolicy.decodePlan(TimestampSource.REMOTE, remotePlayerId = "21c1f4b5", localPlayerHash = "5203c085")

        assertThat(plan).isEqualTo(TizenDecodePlan(listOf(NSolver.REMOTE), null, remoteSignatures = true))
    }

    @Test
    fun `an unknown local player keeps a remote timestamp on the remote decoder`() {
        val plan = TizenSolvePolicy.decodePlan(TimestampSource.REMOTE, remotePlayerId = "21c1f4b5", localPlayerHash = null)

        assertThat(plan.nOrder).containsExactly(NSolver.REMOTE)
    }
}
