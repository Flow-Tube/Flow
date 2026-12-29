package io.github.aedev.flow.ui.components.musicplayer.lyrics

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Lyrics are posed from the song's time alone, so a seek lands on the right pose. Compose's own
 * springs only run forward from where they are, which is why their motion is worked out here.
 */

internal fun mix(
    from: Float,
    to: Float,
    share: Float,
): Float = from + (to - from) * share

internal fun smoothStep(
    from: Float,
    to: Float,
    x: Float,
): Float {
    val share = ((x - from) / (to - from)).coerceIn(0f, 1f)
    return share * share * (3f - 2f * share)
}

/** Rises from 0 to 1 with no corner at either end, about 90 % there after four times [tauMs]. */
internal fun easeOn(
    ms: Float,
    tauMs: Float,
): Float {
    if (ms <= 0f) return 0f
    val x = ms / tauMs
    return 1f - exp(-x) * (1f + x)
}

internal fun easeOff(
    ms: Float,
    tauMs: Float,
): Float = 1f - easeOn(ms, tauMs)

/** An underdamped spring of mass 1, as Compose defines its damping ratio and stiffness. */
internal data class SpringFeel(
    val damping: Float,
    val stiffness: Float,
) {
    private val omega = sqrt(stiffness)
    private val damped = omega * sqrt(1f - damping * damping)

    /** Where a spring from rest is after [ms]: 0 to 1, and past 1 as it overshoots. */
    fun at(ms: Float): Float = if (ms <= 0f) 0f else valueAt(0f, 0f, 1f, ms)

    /** Where a spring at [from], moving at [speed] a second towards [target], is after [ms]. */
    fun valueAt(
        from: Float,
        speed: Float,
        target: Float,
        ms: Float,
    ): Float {
        val t = ms.coerceAtLeast(0f) / 1_000f
        val a = from - target
        val b = (speed + damping * omega * a) / damped
        return target + exp(-damping * omega * t) * (a * cos(damped * t) + b * sin(damped * t))
    }

    /** How fast that spring moves after [ms]. */
    fun speedAt(
        from: Float,
        speed: Float,
        target: Float,
        ms: Float,
    ): Float {
        val t = ms.coerceAtLeast(0f) / 1_000f
        val pull = damping * omega
        val a = from - target
        val b = (speed + pull * a) / damped
        return exp(-pull * t) * ((b * damped - pull * a) * cos(damped * t) - (a * damped + pull * b) * sin(damped * t))
    }
}

/** The feel of a theme's spring, kept just short of critical damping, which [SpringFeel] can't express. */
internal fun FiniteAnimationSpec<Float>.springFeel(fallback: SpringFeel): SpringFeel =
    (this as? SpringSpec<Float>)?.let { SpringFeel(it.dampingRatio.coerceIn(0.1f, 0.99f), it.stiffness) } ?: fallback

/** The theme's springs the edges of Vibrato's line and Marcato's mark move on. */
internal data class EdgeFeels(
    val fast: SpringFeel = SpringFeel(damping = 0.6f, stiffness = 800f),
    val normal: SpringFeel = SpringFeel(damping = 0.8f, stiffness = 380f),
)

/** An edge that springs from target to target, setting off for each at its time with the speed it already has. */
internal class SpringEdge(
    private val beginsMs: FloatArray,
    private val targets: FloatArray,
    startAt: Float,
    private val feel: SpringFeel,
) {
    private val from = FloatArray(targets.size)
    private val speed = FloatArray(targets.size)

    init {
        from[0] = startAt
        for (i in 1 until targets.size) {
            val ms = beginsMs[i] - beginsMs[i - 1]
            from[i] = feel.valueAt(from[i - 1], speed[i - 1], targets[i - 1], ms)
            speed[i] = feel.speedAt(from[i - 1], speed[i - 1], targets[i - 1], ms)
        }
    }

    /** The target the edge is after at [nowMs]. */
    fun stepAt(nowMs: Float): Int {
        var step = targets.lastIndex
        while (step > 0 && nowMs < beginsMs[step]) step--
        return step
    }

    fun beginMs(step: Int): Float = beginsMs[step]

    fun at(nowMs: Float): Float {
        val step = stepAt(nowMs)
        return feel.valueAt(from[step], speed[step], targets[step], nowMs - beginsMs[step])
    }
}
