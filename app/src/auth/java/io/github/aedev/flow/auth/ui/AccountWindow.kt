package io.github.aedev.flow.auth.ui

import android.app.Activity
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/** Draws under both system bars with transparent scrims, as MainActivity does, so the page's own ground shows through. */
internal fun ComponentActivity.edgeToEdgeLikeMain() {
    val transparent = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
    enableEdgeToEdge(statusBarStyle = transparent, navigationBarStyle = transparent)
}

/**
 * The theme's background behind the whole window, system bars included, with bar icons that read on it. A standalone
 * activity has no FlowApp scaffold to paint the strip under the status bar, so without this the window's own light
 * background shows there whatever the theme.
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
    Surface(color = background, modifier = Modifier.fillMaxSize(), content = content)
}

private const val LIGHT_GROUND = 0.5f
