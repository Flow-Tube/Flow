package io.github.aedev.flow.platform.shortcuts

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.profile.Profile
import io.github.aedev.flow.data.profile.ProfileAvatar
import io.github.aedev.flow.data.profile.ProfileRegistryState
import org.junit.Test

class ProfileShortcutPlanTest {
    private val main = Profile(id = "main")
    private val anna = Profile(id = "anna", name = "Anna", colorKey = "teal")
    private val kids = Profile(id = "kids", name = "Kids", colorKey = "pink")

    private fun plan(
        vararg profiles: Profile,
        running: String = "main",
        limit: Int = 15,
        pinned: List<PinnedShortcut> = emptyList(),
    ) = planProfileShortcuts(
        ProfileRegistryState(profiles.toList(), "main", running),
        running,
        limit,
        pinned,
    ) { it.name.ifBlank { "Default" } }

    private fun pinned(
        profile: Profile,
        isEnabled: Boolean = true,
        opensCurrentEntry: Boolean = true,
    ) = PinnedShortcut(
        ProfileShortcut.idOf(profile.id),
        ProfileShortcut(profile, profile.name.ifBlank { "Default" }).look,
        isEnabled,
        opensCurrentEntry,
    )

    @Test
    fun `one profile has nothing to switch to`() {
        assertThat(plan(main).menu).isEmpty()
    }

    @Test
    fun `the menu lists the other profiles, up to what the launcher takes`() {
        assertThat(plan(main, anna, kids, running = "anna").menu.map { it.label }).containsExactly("Default", "Kids").inOrder()
        assertThat(plan(main, anna, kids, limit = 1).menu.map { it.label }).containsExactly("Anna")
    }

    @Test
    fun `a pinned shortcut that is still right is left alone`() {
        val changes = plan(main, anna, pinned = listOf(pinned(anna), pinned(main)))

        assertThat(changes.update + changes.enable).isEmpty()
        assertThat(changes.disable).isEmpty()
    }

    @Test
    fun `a rename, a colour and a new photo each update the pinned shortcut`() {
        listOf(
            anna.copy(name = "Ann"),
            anna.copy(colorKey = "red"),
            anna.copy(avatar = ProfileAvatar(kind = ProfileAvatar.PHOTO, photoVersion = 2)),
        ).forEach { changed ->
            assertThat(plan(main, changed, pinned = listOf(pinned(anna))).update.map { it.profile }).containsExactly(changed)
        }
    }

    @Test
    fun `a new app icon moves pinned shortcuts to it and turns them back on`() {
        val changes = plan(main, anna, pinned = listOf(pinned(anna, isEnabled = false, opensCurrentEntry = false)))

        assertThat(changes.update.map { it.profile }).containsExactly(anna)
        assertThat(changes.enable.map { it.profile }).containsExactly(anna)
    }

    @Test
    fun `a deleted profile's shortcut is turned off once, and other shortcuts are not touched`() {
        val other = PinnedShortcut("something_else", null, isEnabled = true, opensCurrentEntry = true)

        assertThat(plan(main, pinned = listOf(pinned(anna), other)).disable).containsExactly("profile:anna")
        assertThat(plan(main, pinned = listOf(pinned(anna, isEnabled = false))).disable).isEmpty()
    }
}
