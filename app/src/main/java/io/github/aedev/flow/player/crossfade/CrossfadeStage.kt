package io.github.aedev.flow.player.crossfade

internal enum class CrossfadeStage {
    IDLE,
    PREPARED,
    WAITING_FOR_TAIL,
    ALIGNING,
    SKIP_STARTING,
    WAITING_FOR_NEXT_SONG,
    FADING,

    /** No tail: the session fades its own song out. */
    THROUGH,

    /** No tail: the next song comes in quickly. */
    THROUGH_IN,
}

internal const val CROSSFADE_TAG = "MusicCrossfader"
internal const val FADE_STEP_MS = 20L
