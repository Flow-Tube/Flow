package io.github.aedev.flow.player.renderer

/**
 * The speed a held boost started from, for as long as the hold lasts. The video renderer gives the
 * decoder that speed's operating rate instead of the boosted one, because re-setting the rate on press
 * and on lift makes some hardware decoders hold their output for a moment (#2546).
 */
class SpeedHold {
    @Volatile
    private var baseSpeed: Float? = null

    fun begin(speed: Float) {
        baseSpeed = speed
    }

    fun end() {
        baseSpeed = null
    }

    val isHeld: Boolean
        get() = baseSpeed != null

    /** The speed the decoder's operating rate follows while the player plays at [targetSpeed]. */
    fun rateSpeed(targetSpeed: Float): Float = baseSpeed ?: targetSpeed
}
