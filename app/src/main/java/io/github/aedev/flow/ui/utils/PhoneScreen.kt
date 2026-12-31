package io.github.aedev.flow.ui.utils

import android.content.res.Configuration
import android.view.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.window.core.layout.WindowSizeClass

/** Whether Flow has a phone's whole screen to itself, whatever display size the user picked. */
@Composable
fun rememberIsPhoneScreen(): Boolean {
    val configuration = LocalConfiguration.current
    return isPhoneScreen(
        smallestWidthDp = configuration.smallestScreenWidthDp,
        isPortrait = configuration.orientation == Configuration.ORIENTATION_PORTRAIT,
        rotation = LocalView.current.display?.rotation ?: Surface.ROTATION_0,
        windowShared = rememberIsInSplitOrFreeformWindow(),
    )
}

/**
 * A small display size gives a large phone as many dp as a small tablet has across (#3133), so width
 * alone cannot tell them apart. Small screens built sideways, such as a car's or a TV box's, are not phones.
 */
internal fun isPhoneScreen(
    smallestWidthDp: Int,
    isPortrait: Boolean,
    rotation: Int,
    windowShared: Boolean,
): Boolean {
    val isTurned = rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270
    return !windowShared && smallestWidthDp < WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND && isPortrait != isTurned
}
