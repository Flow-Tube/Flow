package io.github.aedev.flow.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color

/** Laid over the blurred page behind a top bar, so its title and actions stay readable. YouTube's frosted header uses 75 %. */
val ColorScheme.topBarBlurTint: Color
    get() = background.copy(alpha = TOP_BAR_TINT_ALPHA)

/** Laid over the blurred page behind a bottom bar whose solid colour is [container]. YouTube's frosted bar uses 81 %. */
fun bottomBarBlurTint(container: Color): Color = container.copy(alpha = BOTTOM_BAR_TINT_ALPHA)

private const val TOP_BAR_TINT_ALPHA = 0.75f
private const val BOTTOM_BAR_TINT_ALPHA = 0.81f
