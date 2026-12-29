package io.github.aedev.flow.data.local

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject

internal const val MAX_VIDEO_DELAY_MS = 5_000

internal data class VideoDelaySettings(
    val milliseconds: Int = 0,
    val bluetoothOnly: Boolean = true,
)

class VideoDelayPreferences
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) {
        private val store = context.playerPreferencesDataStore

        private fun Preferences.delayMs() = (this[DELAY_MS] ?: 0).coerceIn(-MAX_VIDEO_DELAY_MS, MAX_VIDEO_DELAY_MS)

        internal val timing =
            store.data
                .map {
                    VideoDelaySettings(
                        milliseconds = it.delayMs(),
                        bluetoothOnly = it[BLUETOOTH_ONLY] ?: true,
                    )
                }.distinctUntilChanged()

        val showInMenu = store.data.map { it[SHOW_IN_MENU] ?: false }.distinctUntilChanged()
        val showButton = store.data.map { it[SHOW_BUTTON] ?: false }.distinctUntilChanged()
        val menuDelayMs = store.data.map { if (it[SHOW_IN_MENU] == true) it.delayMs() else null }.distinctUntilChanged()

        suspend fun setDelayMs(value: Int) {
            store.edit { it[DELAY_MS] = value.coerceIn(-MAX_VIDEO_DELAY_MS, MAX_VIDEO_DELAY_MS) }
        }

        suspend fun setBluetoothOnly(value: Boolean) {
            store.edit { it[BLUETOOTH_ONLY] = value }
        }

        suspend fun setShowInMenu(value: Boolean) {
            store.edit { it[SHOW_IN_MENU] = value }
        }

        suspend fun setShowButton(value: Boolean) {
            store.edit { it[SHOW_BUTTON] = value }
        }

        private companion object {
            val DELAY_MS = intPreferencesKey("video_delay_ms")
            val BLUETOOTH_ONLY = booleanPreferencesKey("video_delay_bluetooth_only")
            val SHOW_IN_MENU = booleanPreferencesKey("video_delay_in_player_menu")
            val SHOW_BUTTON = booleanPreferencesKey("video_delay_overlay_button")
        }
    }
