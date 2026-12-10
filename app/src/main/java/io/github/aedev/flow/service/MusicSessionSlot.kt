package io.github.aedev.flow.service

import android.util.Log
import io.github.aedev.flow.utils.FlowCrashHandler
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The music session alive in this process. Media3 keeps a session's id taken until it is released, so a
 * service instance that never reached its own release would stop the next one from building a session.
 */
@Singleton
class MusicSessionSlot internal constructor(
    private val record: (phase: String, detail: String) -> Unit,
) {
    @Inject
    constructor() : this(::recordLeftover)

    private var held: Any? = null
    private var release: (() -> Unit)? = null

    /** Releases a session an earlier service instance left behind; true when there was one. */
    @Synchronized
    fun takeOver(): Boolean {
        val leftover = release ?: return false
        held = null
        release = null
        record(PHASE, "released a leftover session")
        runCatching(leftover).onFailure { Log.w(TAG, "Leftover session release failed", it) }
        return true
    }

    @Synchronized
    fun hold(
        session: Any,
        release: () -> Unit,
    ) {
        held = session
        this.release = release
    }

    /** Lets go of [session] once its service released it; a newer session stays held. */
    @Synchronized
    fun clear(session: Any) {
        if (held !== session) return
        held = null
        release = null
    }

    companion object {
        const val SESSION_ID = "flow_music_session"
        private const val TAG = "MusicSessionSlot"
        private const val PHASE = "music-service"

        private fun recordLeftover(
            phase: String,
            detail: String,
        ) {
            Log.w(TAG, detail)
            FlowCrashHandler.recordPhase(phase, detail)
        }
    }
}
