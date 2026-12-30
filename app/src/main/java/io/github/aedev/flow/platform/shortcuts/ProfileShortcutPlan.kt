package io.github.aedev.flow.platform.shortcuts

import io.github.aedev.flow.data.profile.Profile
import io.github.aedev.flow.data.profile.ProfileRegistryState

/** One profile as the launcher shows it. [look] changes with anything drawn, so an unchanged shortcut is left alone. */
internal data class ProfileShortcut(
    val profile: Profile,
    val label: String,
) {
    val id: String get() = idOf(profile.id)

    val look: String
        get() = listOf(label, profile.colorKey, profile.avatar.kind, profile.avatar.emoji, profile.avatar.photoVersion).joinToString("|")

    companion object {
        private const val PREFIX = "profile:"

        fun idOf(profileId: String): String = PREFIX + profileId

        fun profileIdOf(shortcutId: String): String? = shortcutId.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)
    }
}

/** A pinned shortcut as the launcher holds it now. */
internal data class PinnedShortcut(
    val id: String,
    val look: String?,
    val isEnabled: Boolean,
    val opensCurrentEntry: Boolean,
)

/** What has to change for the launcher to match the profiles on this install. */
internal data class ProfileShortcutChanges(
    /** The long-press menu: every profile but the running one, as there is nothing to switch to with only one. */
    val menu: List<ProfileShortcut>,
    val update: List<ProfileShortcut>,
    val enable: List<ProfileShortcut>,
    val disable: List<String>,
)

internal fun planProfileShortcuts(
    state: ProfileRegistryState,
    runningId: String,
    limit: Int,
    pinned: List<PinnedShortcut>,
    label: (Profile) -> String,
): ProfileShortcutChanges {
    val all = state.profiles.map { ProfileShortcut(it, label(it)) }.associateBy { it.id }
    val ours = pinned.filter { ProfileShortcut.profileIdOf(it.id) != null }
    val (kept, gone) = ours.partition { it.id in all }
    return ProfileShortcutChanges(
        menu = all.values.filter { it.profile.id != runningId }.take(limit.coerceAtLeast(0)),
        update = kept.filter { it.look != all.getValue(it.id).look || !it.opensCurrentEntry }.map { all.getValue(it.id) },
        enable = kept.filterNot { it.isEnabled }.map { all.getValue(it.id) },
        disable = gone.filter { it.isEnabled }.map { it.id },
    )
}
