package io.github.aedev.flow.ui.screens.settings.playback

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.data.local.RamBufferPreferences
import io.github.aedev.flow.player.buffer.HeapBudget
import io.github.aedev.flow.player.buffer.RamBufferConfig
import io.github.aedev.flow.player.buffer.RamBufferIssue
import io.github.aedev.flow.player.buffer.RamBufferManager
import io.github.aedev.flow.player.buffer.RamBufferSnapshot
import io.github.aedev.flow.ui.screens.settings.SettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/**
 * The Buffering & RAM cache page. Edits are staged in a draft and reach the player only on [apply],
 * so a half-made change of several related values never runs. The live monitor samples the player
 * once a second, and only while the page is on screen.
 */
@OptIn(UnstableApi::class)
@HiltViewModel
class RamBufferSettingsViewModel
    @Inject
    constructor(
        private val preferences: RamBufferPreferences,
        private val manager: RamBufferManager,
    ) : SettingsViewModel() {
        private val draft = MutableStateFlow<RamBufferConfig?>(null)

        val heap: HeapBudget = manager.heap

        val saved: StateFlow<RamBufferConfig> = preferences.config.asState(RamBufferConfig.DEFAULT)

        /** What the page shows: the draft when there is one, the saved settings otherwise. */
        val edited: StateFlow<RamBufferConfig> =
            combine(
                saved,
                draft,
            ) { stored, pending -> pending ?: stored }.asState(RamBufferConfig.DEFAULT)

        val hasChanges: StateFlow<Boolean> =
            combine(
                saved,
                draft,
            ) { stored, pending -> pending != null && pending != stored }.asState(false)

        val issues: StateFlow<Set<RamBufferIssue>> = edited.map { it.issues(heap) }.asState(emptySet())

        // A snapshot changes every tick of a playing player; once a second is what the page can show.
        val monitor: StateFlow<RamBufferSnapshot?> =
            flow {
                while (true) {
                    emit(manager.snapshot())
                    delay(MONITOR_INTERVAL_MS)
                }
            }.flowOn(Dispatchers.Default).asState(null)

        /** Whether a video player is running in RAM buffering mode right now; flips rarely, unlike [monitor]. */
        val playerActive: StateFlow<Boolean> = monitor.map { it?.active == true }.asState(false)

        fun edit(change: RamBufferConfig.() -> RamBufferConfig) {
            draft.value = edited.value.change()
        }

        fun apply() =
            write {
                val pending = draft.value ?: return@write
                preferences.save(pending)
                draft.value = null
            }

        /** Stages the defaults, keeping RAM buffering itself as it is; [apply] saves them. */
        fun restoreDefaults() {
            draft.value = RamBufferConfig.DEFAULT.copy(enabled = edited.value.enabled)
        }

        private companion object {
            const val MONITOR_INTERVAL_MS = 1_000L
        }
    }
