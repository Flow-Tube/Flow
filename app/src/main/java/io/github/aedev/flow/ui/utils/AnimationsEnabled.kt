package io.github.aedev.flow.ui.utils

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.MotionDurationScale

/**
 * False when this composition's animations run at zero scale, so continuous motion should hold
 * still: the system's animations are off and Keep animations is not on (see [AppMotionScale]).
 */
@Composable
fun rememberAnimationsEnabled(): Boolean {
    val scope = rememberCoroutineScope()
    return (scope.coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f) != 0f
}
