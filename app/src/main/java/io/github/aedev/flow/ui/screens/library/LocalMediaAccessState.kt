package io.github.aedev.flow.ui.screens.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.aedev.flow.ui.components.shared.MediaKind

/** What the local library may read now, and the prompt that asks for the rest. */
@Stable
internal class LocalMediaAccessState(
    val video: MediaAccess,
    val music: MediaAccess,
    val askedOnce: Boolean,
    val ask: () -> Unit,
) {
    fun of(kind: MediaKind): MediaAccess = if (kind == MediaKind.Videos) video else music
}

/**
 * Asks once, on the first visit, for the kinds the library reads ([readsVideos], [readsMusic]) when it
 * may read none of them, and only after [settled], when the settings that name those kinds are known.
 * A grant made in system settings is seen on return. [onChanged] runs whenever access may have changed.
 */
@Composable
internal fun rememberLocalMediaAccess(
    readsVideos: Boolean,
    readsMusic: Boolean,
    settled: Boolean,
    onChanged: () -> Unit,
): LocalMediaAccessState {
    val context = LocalContext.current
    var accessCheck by remember { mutableIntStateOf(0) }
    var askedOnce by rememberSaveable { mutableStateOf(false) }
    val videoAccess = remember(accessCheck) { context.videoAccess() }
    val musicAccess = remember(accessCheck) { context.musicAccess() }
    val changed by rememberUpdatedState(onChanged)
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            askedOnce = true
            accessCheck++
            changed()
        }
    val ask = { launcher.launch(localMediaPermissions(videos = readsVideos, music = readsMusic)) }
    LaunchedEffect(settled) {
        val noneReadable = (!readsVideos || videoAccess == MediaAccess.NONE) && (!readsMusic || musicAccess == MediaAccess.NONE)
        if (settled && noneReadable && !askedOnce) ask()
    }
    // Access granted in app settings arrives while this screen is paused; look again on return.
    LifecycleResumeEffect(videoAccess, musicAccess) {
        if ((context.videoAccess() to context.musicAccess()) != (videoAccess to musicAccess)) {
            accessCheck++
            changed()
        }
        onPauseOrDispose {}
    }
    return LocalMediaAccessState(videoAccess, musicAccess, askedOnce, ask)
}
