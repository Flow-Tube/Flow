package io.github.aedev.flow.player

import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/** What both a profile switch and Close app run before the process goes, so nothing is lost with it. */
interface ShutdownSteps {
    fun finishOpenSessions()

    suspend fun saveQueue()

    suspend fun stopPlayback()

    suspend fun awaitWrites()
}

/** What the sleep timer's Close app does, in the order [CloseApp] runs it; the app's implementation is [AppShutdownSteps]. */
interface CloseAppSteps : ShutdownSteps {
    suspend fun endDiscord()

    fun removeTasks()

    /** A download, a sync or a backup still runs in this process and would be cut off halfway. */
    suspend fun keepsProcess(): Boolean

    fun endProcess()
}

/**
 * The sleep timer's Close app. Stopping the music service is not enough to end Flow: a process with a bound
 * controller or a running service stays listed as running, so it shuts down like a profile switch and then ends
 * the process.
 */
class CloseApp internal constructor(
    private val steps: CloseAppSteps,
    private val writeTimeoutMs: Long,
) {
    @Inject
    constructor(steps: AppShutdownSteps) : this(steps, WRITE_TIMEOUT_MS)

    suspend fun run() {
        try {
            try {
                steps.finishOpenSessions()
                steps.saveQueue()
                steps.stopPlayback()
            } finally {
                steps.removeTasks()
            }
            withTimeoutOrNull(writeTimeoutMs) { steps.awaitWrites() }
            steps.endDiscord()
        } finally {
            if (!steps.keepsProcess()) steps.endProcess()
        }
    }

    private companion object {
        const val WRITE_TIMEOUT_MS = 5_000L
    }
}
