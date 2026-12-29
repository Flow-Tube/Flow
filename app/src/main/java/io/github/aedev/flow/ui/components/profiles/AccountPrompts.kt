package io.github.aedev.flow.ui.components.profiles

import androidx.compose.runtime.Composable

/** Dialogs another build shows over the app, such as an offer made after signing in. Builds without one show nothing. */
interface AccountPrompts {
    @Composable
    fun Content()
}
