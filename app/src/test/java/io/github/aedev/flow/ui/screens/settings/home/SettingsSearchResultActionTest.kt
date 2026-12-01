package io.github.aedev.flow.ui.screens.settings.home

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.ui.components.settings.SettingEntry
import io.github.aedev.flow.ui.components.settings.SettingsDestination
import io.github.aedev.flow.ui.screens.settings.index.DestinationIndex
import io.github.aedev.flow.ui.screens.settings.index.HomeIndex
import org.junit.Test

class SettingsSearchResultActionTest {
    @Test
    fun `a result that opens a page keeps the query`() {
        val action = SettingsSearchResultAction.of(DestinationIndex.entry(SettingsDestination.PLAYBACK))
        assertThat(action).isEqualTo(SettingsSearchResultAction.OpenPage(SettingsDestination.PLAYBACK))
        assertThat(action.keepsQuery).isTrue()
    }

    @Test
    fun `a setting on another page keeps the query`() {
        val entry = SettingEntry(key = "playback.speed", title = 0, destination = SettingsDestination.PLAYBACK)
        val action = SettingsSearchResultAction.of(entry)
        assertThat(action).isEqualTo(SettingsSearchResultAction.OpenTarget(entry.target))
        assertThat(action.keepsQuery).isTrue()
    }

    @Test
    fun `a row on the settings list clears the query so it can be highlighted`() {
        val action = SettingsSearchResultAction.of(HomeIndex.deepFlow)
        assertThat(action).isEqualTo(SettingsSearchResultAction.Highlight(HomeIndex.deepFlow.key))
        assertThat(action.keepsQuery).isFalse()
    }

    @Test
    fun `support and the update check clear the query`() {
        assertThat(SettingsSearchResultAction.of(HomeIndex.support)).isEqualTo(SettingsSearchResultAction.OpenDonations)
        assertThat(SettingsSearchResultAction.of(HomeIndex.checkForUpdates)).isEqualTo(SettingsSearchResultAction.CheckForUpdates)
        assertThat(SettingsSearchResultAction.OpenDonations.keepsQuery).isFalse()
        assertThat(SettingsSearchResultAction.CheckForUpdates.keepsQuery).isFalse()
    }
}
