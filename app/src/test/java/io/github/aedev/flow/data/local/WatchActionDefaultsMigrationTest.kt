package io.github.aedev.flow.data.local

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.ui.components.videoplayer.info.WatchActionOrder
import kotlinx.coroutines.runBlocking
import org.junit.Test

class WatchActionDefaultsMigrationTest {
    private val onboardingDone = booleanPreferencesKey("onboarding_done")
    private val order = stringPreferencesKey("watch_action_order")
    private val migration = WatchActionDefaultsMigration(onboardingDone, order)
    private val upgraded = WatchActionDefaultsMigration.UPGRADED

    @Test
    fun `a profile past onboarding keeps the order it had`() =
        runBlocking {
            val migrated = migration.migrate(mutablePreferencesOf(onboardingDone to true))

            assertThat(migrated[order]).isEqualTo(WatchActionOrder.serialize(WatchActionOrder.LEGACY_DEFAULT))
            assertThat(migrated[upgraded]).isTrue()
        }

    @Test
    fun `a saved order is left alone`() =
        runBlocking {
            val migrated = migration.migrate(mutablePreferencesOf(onboardingDone to true, order to "SHARE,LIKE_DISLIKE"))

            assertThat(migrated[order]).isEqualTo("SHARE,LIKE_DISLIKE")
            assertThat(migrated[upgraded]).isTrue()
        }

    @Test
    fun `a new profile reads the new default`() =
        runBlocking {
            val migrated = migration.migrate(emptyPreferences())

            assertThat(migrated[order]).isNull()
            assertThat(migrated[upgraded]).isFalse()
        }

    @Test
    fun `a profile still in onboarding counts as new`() =
        runBlocking {
            val migrated = migration.migrate(mutablePreferencesOf(onboardingDone to false))

            assertThat(migrated[order]).isNull()
            assertThat(migrated[upgraded]).isFalse()
        }

    @Test
    fun `it runs once per profile`() =
        runBlocking {
            assertThat(migration.shouldMigrate(emptyPreferences())).isTrue()
            assertThat(migration.shouldMigrate(mutablePreferencesOf(upgraded to false))).isFalse()
            assertThat(migration.shouldMigrate(mutablePreferencesOf(upgraded to true))).isFalse()
        }

    @Test
    fun `finishing onboarding later does not rewrite the order`() =
        runBlocking {
            val first = migration.migrate(emptyPreferences()).toMutablePreferences()
            first[onboardingDone] = true

            assertThat(migration.shouldMigrate(first)).isFalse()
        }
}
