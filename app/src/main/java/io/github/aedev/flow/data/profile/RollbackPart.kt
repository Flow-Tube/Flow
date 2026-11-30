package io.github.aedev.flow.data.profile

/** A part of a profile a sync merge writes outside the profile database, which a failed merge restores. */
enum class RollbackPart {
    LIKES,
    SUBSCRIBED_CHANNELS,
    SETTINGS,
    VIDEO_BRAIN,
    MUSIC_BRAIN,
}
