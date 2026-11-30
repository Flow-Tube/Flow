package io.github.aedev.flow.ui.screens.settings

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.ui.components.settings.SettingsDestination
import io.github.aedev.flow.ui.components.settings.SettingsTarget
import org.junit.Test

class SettingsBackPolicyTest {
    @Test
    fun `a page opened from elsewhere goes back there from its top level`() {
        assertThat(
            SettingsBackPolicy.onBack(stackSize = 1, enteredFromOutside = true, leftEntry = false),
        ).isEqualTo(SettingsBackAction.EXIT)
    }

    @Test
    fun `once the settings list opened something, Back shows the list again`() {
        assertThat(
            SettingsBackPolicy.onBack(stackSize = 1, enteredFromOutside = true, leftEntry = true),
        ).isEqualTo(SettingsBackAction.SHOW_LIST)
    }

    @Test
    fun `a page opened from the settings list goes back to the list`() {
        assertThat(
            SettingsBackPolicy.onBack(stackSize = 1, enteredFromOutside = false, leftEntry = false),
        ).isEqualTo(SettingsBackAction.SHOW_LIST)
    }

    @Test
    fun `a sub-page goes back to the page under it, however Settings was opened`() {
        listOf(true, false).forEach { outside ->
            listOf(true, false).forEach { left ->
                assertThat(
                    SettingsBackPolicy.onBack(stackSize = 2, enteredFromOutside = outside, leftEntry = left),
                ).isEqualTo(SettingsBackAction.POP)
            }
        }
    }

    @Test
    fun `a page opened from elsewhere is stacked alone, so Back returns straight there`() {
        val newProfile = SettingsTarget(SettingsDestination.PROFILE_EDIT)
        val localMedia = SettingsTarget(SettingsDestination.LOCAL_MEDIA)

        assertThat(SettingsBackPolicy.entryStack(newProfile, enteredFromOutside = true)).containsExactly(newProfile)
        assertThat(SettingsBackPolicy.entryStack(localMedia, enteredFromOutside = true)).containsExactly(localMedia)
    }

    @Test
    fun `a page opened from the settings list stacks under its parents`() {
        val existing = SettingsTarget(SettingsDestination.PROFILE_EDIT, tab = "study")

        assertThat(SettingsBackPolicy.entryStack(existing, enteredFromOutside = false))
            .containsExactly(SettingsTarget(SettingsDestination.PROFILES), existing)
            .inOrder()
        assertThat(SettingsBackPolicy.entryStack(SettingsTarget(SettingsDestination.PROFILES), enteredFromOutside = false))
            .containsExactly(SettingsTarget(SettingsDestination.PROFILES))
    }
}
