package io.github.aedev.flow.ui.components.layout.navigation

import androidx.activity.compose.LocalActivity
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import io.github.aedev.flow.data.local.MusicPlainControlColors
import io.github.aedev.flow.data.local.MusicPlayerBackgroundStyle
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.ui.components.musicplayer.common.musicPlayerTurnsLight
import io.github.aedev.flow.ui.components.musicplayer.common.rememberMusicControlColorScheme
import io.github.aedev.flow.ui.components.musicplayer.common.rememberMusicPlayerColorScheme
import io.github.aedev.flow.ui.components.shared.rememberMediaPalette
import io.github.aedev.flow.ui.theme.MusicPlayerTrueBlack

/**
 * The music player's colours for the song with [cover], as the mini player above the bar draws with them. A new
 * song's colours ease in with the mini player's while the bar is [inSight], and are simply set while it is not.
 */
@Composable
internal fun rememberMusicNavigationBarScheme(
    cover: String,
    inSight: Boolean,
): ColorScheme {
    val context = LocalContext.current
    val preferences = remember(context) { PlayerPreferences(context) }
    val style by preferences.musicPlayerBackgroundStyle.collectAsState(initial = MusicPlayerBackgroundStyle.BLUR_GRADIENT)
    val followLightTheme by preferences.musicPlayerFollowLightTheme.collectAsState(initial = false)
    val artworkColors by preferences.musicArtworkControlColors.collectAsState(initial = true)
    val plainColors by preferences.musicPlainControlColors.collectAsState(initial = MusicPlainControlColors.MONOCHROME)
    val appScheme = MaterialTheme.colorScheme
    val light = musicPlayerTurnsLight(style, followLightTheme, appScheme.surface)
    val playerScheme = rememberMusicPlayerColorScheme(rememberMediaPalette(cover, animated = inSight), style, light)
    val scheme = rememberMusicControlColorScheme(playerScheme, appScheme, artworkColors, plainColors)
    return remember(scheme, style) { scheme.forNavigationBar(style) }
}

/** The Black background paints black over the player's surface, so the bar's own containers turn black with it. */
internal fun ColorScheme.forNavigationBar(style: MusicPlayerBackgroundStyle): ColorScheme =
    if (style == MusicPlayerBackgroundStyle.BLACK) {
        copy(surface = MusicPlayerTrueBlack, surfaceContainer = MusicPlayerTrueBlack)
    } else {
        this
    }

/** Keeps the system's back and home buttons readable on [container] while a bar of that colour is under them. */
@Composable
internal fun SystemButtonsOver(container: Color) {
    val window = LocalActivity.current?.window ?: return
    val light = container.luminance() > 0.5f
    DisposableEffect(window, light) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        val before = controller.isAppearanceLightNavigationBars
        controller.isAppearanceLightNavigationBars = light
        onDispose { controller.isAppearanceLightNavigationBars = before }
    }
}
