package io.github.aedev.flow.ui.screens.settings

import io.github.aedev.flow.ui.components.settings.SettingsTarget

internal enum class SettingsBackAction {
    POP,

    /** Back to the settings list, or out of Settings when the list is already beside the page. */
    SHOW_LIST,

    EXIT,
}

/**
 * Where Back goes in Settings. A page opened from elsewhere in the app returns there, until the person
 * opens something from the settings list and is browsing Settings on their own.
 */
internal object SettingsBackPolicy {
    fun onBack(
        stackSize: Int,
        enteredFromOutside: Boolean,
        leftEntry: Boolean,
    ): SettingsBackAction =
        when {
            stackSize > 1 -> SettingsBackAction.POP
            returnsToCaller(enteredFromOutside, leftEntry) -> SettingsBackAction.EXIT
            else -> SettingsBackAction.SHOW_LIST
        }

    fun returnsToCaller(
        enteredFromOutside: Boolean,
        leftEntry: Boolean,
    ): Boolean = enteredFromOutside && !leftEntry

    /**
     * The pages opening [target] stacks, outermost first: its parents and then the page. A page opened from
     * elsewhere is stacked alone, so Back from it goes straight back there.
     */
    fun entryStack(
        target: SettingsTarget,
        enteredFromOutside: Boolean,
    ): List<SettingsTarget> =
        if (enteredFromOutside) {
            listOf(target)
        } else {
            target.destination.path
                .dropLast(1)
                .map { SettingsTarget(it) } + target
        }
}
