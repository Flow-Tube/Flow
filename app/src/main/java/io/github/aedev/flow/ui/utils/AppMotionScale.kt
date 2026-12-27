package io.github.aedev.flow.ui.utils

import android.animation.ValueAnimator
import androidx.activity.ComponentActivity
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.compositionContext
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import androidx.lifecycle.lifecycleScope
import io.github.aedev.flow.data.local.PlayerPreferences
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** The animation scale Flow runs at: the system's, or 1 when it is 0 and the user asked to [keep] animations (#2643). */
internal fun appScaleFactor(
    system: Float,
    keep: Boolean,
): Float = if (keep && system == 0f) 1f else system

/**
 * The scale every Compose animation in Flow reads from its coroutine context. Compose would build its
 * own from the system setting; [install] hands the window's recomposer this one instead, so Keep
 * animations reaches every screen, sheet and dialog from one place. The system value comes from
 * [ValueAnimator.getDurationScale], which the window manager keeps current while the app runs.
 */
@Singleton
class AppMotionScale
    @Inject
    constructor(
        private val preferences: PlayerPreferences,
    ) : MotionDurationScale {
        @Volatile private var keepAnimations = false

        override val scaleFactor: Float
            get() = appScaleFactor(ValueAnimator.getDurationScale(), keepAnimations)

        /** Runs [activity]'s Compose content under this scale. Call before `setContent`. */
        fun install(activity: ComponentActivity) {
            val decorView = activity.window.decorView
            decorView.compositionContext = decorView.createLifecycleAwareWindowRecomposer(this, activity.lifecycle)
            activity.lifecycleScope.launch {
                preferences.animationsIgnoreSystem.collect { keepAnimations = it }
            }
        }
    }
