package io.github.aedev.flow.auth.ui

import android.app.Activity
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import io.github.aedev.flow.data.local.AppUiModePreferences
import io.github.aedev.flow.platform.AppUiMode
import io.github.aedev.flow.platform.AppUiRoot
import io.github.aedev.flow.platform.DeviceFormFactorDetector
import io.github.aedev.flow.ui.tv.theme.FlowTvTheme
import io.github.aedev.flow.ui.tv.theme.LocalTvDimens

/** Draws under both system bars with transparent scrims, as MainActivity does, so the page's own ground shows through. */
internal fun ComponentActivity.edgeToEdgeLikeMain() {
    val transparent = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
    enableEdgeToEdge(statusBarStyle = transparent, navigationBarStyle = transparent)
}

/**
 * The theme's background behind the whole window, system bars included, with bar icons that read on it. A standalone
 * activity has no FlowApp scaffold to paint the strip under the status bar, so without this the window's own light
 * background shows there whatever the theme. On a TV the content also gets the TV's focus and safe area.
 */
@Composable
internal fun AccountWindow(content: @Composable () -> Unit) {
    val background = MaterialTheme.colorScheme.background
    val lightBars = background.luminance() > LIGHT_GROUND
    val window = (LocalContext.current as? Activity)?.window
    val view = LocalView.current
    SideEffect {
        if (window != null) {
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = lightBars
                isAppearanceLightNavigationBars = lightBars
            }
        }
    }
    val context = LocalContext.current
    val mode by remember(context) { AppUiModePreferences(context.applicationContext).mode }.collectAsState(initial = AppUiMode.AUTOMATIC)
    val onTv = remember(mode, context) { mode.resolve(DeviceFormFactorDetector.detect(context)) == AppUiRoot.TV }
    Surface(color = background, modifier = Modifier.fillMaxSize()) {
        if (onTv) {
            FlowTvTheme {
                val dimens = LocalTvDimens.current
                Box(Modifier.padding(horizontal = dimens.overscanHorizontal, vertical = dimens.overscanVertical)) { content() }
            }
        } else {
            content()
        }
    }
}

private const val LIGHT_GROUND = 0.5f
