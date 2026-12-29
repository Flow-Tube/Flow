package io.github.aedev.flow.data.local

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadWatchedTitlesDefaultTest {
    private val key = booleanPreferencesKey("home_title_phrases")

    @Test
    fun `title reading is on for a viewer who never chose`() {
        assertTrue(PlayerPreferences.readsWatchedTitles(emptyPreferences()))
    }

    @Test
    fun `a viewer who chose keeps their choice`() {
        assertFalse(PlayerPreferences.readsWatchedTitles(preferencesOf(key to false)))
        assertTrue(PlayerPreferences.readsWatchedTitles(preferencesOf(key to true)))
    }
}
