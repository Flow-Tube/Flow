package io.github.aedev.flow.data.local

import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What Deep Flow and paused watch history allow to be recorded. Writers ask here instead of reading
 * the preferences themselves, so every one of them follows the same rules.
 */
@Singleton
class PrivacyGate internal constructor(
    private val deepFlowActive: suspend () -> Boolean,
    private val watchHistoryPaused: suspend () -> Boolean,
    private val scrobbleDuringDeepFlow: suspend () -> Boolean,
) {
    @Inject
    constructor(preferences: PlayerPreferences) : this(
        deepFlowActive = preferences::isDeepFlowCurrentlyActive,
        watchHistoryPaused = { preferences.watchHistoryPaused.first() },
        scrobbleDuringDeepFlow = { preferences.deepFlowScrobble.first() },
    )

    /** Deep Flow is on and its timer has not run out. */
    suspend fun isDeepFlowActive(): Boolean = deepFlowActive()

    suspend fun isWatchHistoryPaused(): Boolean = watchHistoryPaused()

    /** Listens go to scrobbling services unless Deep Flow is on and the user kept them private. */
    suspend fun allowsScrobbling(): Boolean = !deepFlowActive() || scrobbleDuringDeepFlow()

    /**
     * Songs go into the recently played list that music recommendations read only while Deep Flow is
     * off and watch history runs. "Save to watch history" in Deep Flow keeps history without teaching
     * recommendations, so it does not open this list.
     */
    suspend fun allowsListeningHistory(): Boolean = !deepFlowActive() && !watchHistoryPaused()

    /** Searches stay out of history during Deep Flow, whatever the watch history switch says. */
    suspend fun allowsSearchHistory(): Boolean = !deepFlowActive()
}
