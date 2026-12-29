package io.github.aedev.flow.ui.components.profiles

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Shape

/** A row another build adds to the profile sheet, above Add profile. Builds without one show the sheet unchanged. */
interface ProfileSheetEntry {
    /** [closeSheet] dismisses the sheet; call it before opening anything on top. */
    @Composable
    fun Row(
        shape: Shape,
        closeSheet: () -> Unit,
    )

    /** The signed-in account's picture, shown on the top bar in place of the profile's; null keeps the profile's. */
    @Composable
    fun avatarUrl(): String? = null
}
