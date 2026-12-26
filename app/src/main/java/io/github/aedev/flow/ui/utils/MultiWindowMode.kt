package io.github.aedev.flow.ui.utils

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.app.MultiWindowModeChangedInfo
import androidx.core.util.Consumer

/**
 * Whether the activity shares the screen in split-screen or a freeform window, where the app does not
 * own the screen's rotation or its system bars. PiP is a multi-window mode too but is not counted:
 * Android sends the PiP callback before this one, so the activity's PiP flag is current here.
 */
@Composable
fun rememberIsInSplitOrFreeformWindow(): Boolean {
    val activity = LocalActivity.current as? ComponentActivity ?: return false
    var shared by remember(activity) {
        mutableStateOf(activity.isInMultiWindowMode && !activity.isInPictureInPictureMode)
    }
    DisposableEffect(activity) {
        val listener =
            Consumer<MultiWindowModeChangedInfo> {
                shared = it.isInMultiWindowMode && !activity.isInPictureInPictureMode
            }
        activity.addOnMultiWindowModeChangedListener(listener)
        onDispose { activity.removeOnMultiWindowModeChangedListener(listener) }
    }
    return shared
}
