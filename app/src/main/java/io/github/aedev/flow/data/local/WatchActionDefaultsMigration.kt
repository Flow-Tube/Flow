package io.github.aedev.flow.data.local

import androidx.datastore.core.DataMigration
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import io.github.aedev.flow.ui.components.videoplayer.info.WatchActionOrder

/**
 * Keeps the button order a profile already had when the default order changed, so an update never moves
 * the row under someone's thumb. A profile past onboarding with no saved order gets the old default written
 * out; a new profile keeps reading the new one. [UPGRADED] records which of the two this profile was.
 */
internal class WatchActionDefaultsMigration(
    private val onboardingDone: Preferences.Key<Boolean>,
    private val order: Preferences.Key<String>,
) : DataMigration<Preferences> {
    override suspend fun shouldMigrate(currentData: Preferences): Boolean = currentData[UPGRADED] == null

    override suspend fun migrate(currentData: Preferences): Preferences {
        val upgraded = currentData[onboardingDone] == true
        val migrated = currentData.toMutablePreferences()
        if (upgraded && migrated[order] == null) migrated[order] = WatchActionOrder.serialize(WatchActionOrder.LEGACY_DEFAULT)
        migrated[UPGRADED] = upgraded
        return migrated.toPreferences()
    }

    override suspend fun cleanUp() = Unit

    companion object {
        val UPGRADED = booleanPreferencesKey("watch_actions_predate_new_defaults")
    }
}
