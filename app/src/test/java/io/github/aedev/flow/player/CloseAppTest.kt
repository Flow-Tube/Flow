package io.github.aedev.flow.player

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.Test

class CloseAppTest {
    private class RecordingSteps(
        private val keepsProcess: Boolean = false,
        private val writesNeverFinish: Boolean = false,
        private val stopFails: Boolean = false,
    ) : CloseAppSteps {
        val calls = mutableListOf<String>()

        override fun finishOpenSessions() {
            calls += "finishOpenSessions"
        }

        override suspend fun saveQueue() {
            calls += "saveQueue"
        }

        override suspend fun stopPlayback() {
            calls += "stopPlayback"
            if (stopFails) error("player failed to stop")
        }

        override suspend fun awaitWrites() {
            calls += "awaitWrites"
            if (writesNeverFinish) awaitCancellation()
        }

        override suspend fun endDiscord() {
            calls += "endDiscord"
        }

        override fun removeTasks() {
            calls += "removeTasks"
        }

        override suspend fun keepsProcess() = keepsProcess.also { calls += "keepsProcess" }

        override fun endProcess() {
            calls += "endProcess"
        }
    }

    @Test
    fun `close app saves, stops and releases playback, waits for the writes, then ends the process`() =
        runTest {
            val steps = RecordingSteps()

            CloseApp(steps, writeTimeoutMs = 1_000).run()

            assertThat(steps.calls)
                .containsExactly(
                    "finishOpenSessions",
                    "saveQueue",
                    "stopPlayback",
                    "removeTasks",
                    "awaitWrites",
                    "endDiscord",
                    "keepsProcess",
                    "endProcess",
                ).inOrder()
        }

    @Test
    fun `a running download, sync or backup keeps the process with playback stopped`() =
        runTest {
            val steps = RecordingSteps(keepsProcess = true)

            CloseApp(steps, writeTimeoutMs = 1_000).run()

            assertThat(steps.calls).contains("stopPlayback")
            assertThat(steps.calls).contains("removeTasks")
            assertThat(steps.calls).doesNotContain("endProcess")
        }

    @Test
    fun `writes that never finish do not keep the app open`() =
        runTest {
            val steps = RecordingSteps(writesNeverFinish = true)

            CloseApp(steps, writeTimeoutMs = 1_000).run()

            assertThat(steps.calls).containsAtLeast("removeTasks", "endDiscord", "endProcess").inOrder()
        }

    @Test
    fun `a player that fails to stop still closes the app`() =
        runTest {
            val steps = RecordingSteps(stopFails = true)

            val failure = runCatching { CloseApp(steps, writeTimeoutMs = 1_000).run() }.exceptionOrNull()

            assertThat(failure).isInstanceOf(IllegalStateException::class.java)

            assertThat(steps.calls).containsAtLeast("stopPlayback", "removeTasks", "endProcess").inOrder()
            assertThat(steps.calls).doesNotContain("awaitWrites")
        }
}
