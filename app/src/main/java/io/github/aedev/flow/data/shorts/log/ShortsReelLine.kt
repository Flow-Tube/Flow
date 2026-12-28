package io.github.aedev.flow.data.shorts.log

import kotlinx.serialization.Serializable

/** What a line of the Shorts log is about: a reel that was on screen, or something the viewer did with one. */
internal enum class ShortsReelEvent {
    VIEW,
    LIKED,
    UNLIKED,
    SAVED,
    UNSAVED,
    WANT_MORE,
    NOT_INTERESTED,
    CHANNEL_BLOCKED,
}

/** One line of the Shorts log. Null fields are left out of the file. */
@Serializable
internal data class ShortsReelLine(
    val at: Long,
    val event: ShortsReelEvent,
    val id: String,
    val title: String? = null,
    val channelId: String? = null,
    val channel: String? = null,
    /** Null when no lane served the reel: another queue, or the reel the viewer opened the feed on. */
    val lane: String? = null,
    val page: Int? = null,
    val slot: Int? = null,
    val seed: String? = null,
    val seedKind: String? = null,
    val seedPercent: Int? = null,
    val query: String? = null,
    val even: Boolean? = null,
    val place: Int? = null,
    val lengthMs: Long? = null,
    val positionMs: Long? = null,
    val loops: Int? = null,
    /** Played to the end at least once since it was opened, this time or an earlier one. */
    val finished: Boolean? = null,
    /** The player moved on by itself; the viewer did not swipe. */
    val auto: Boolean? = null,
    /** The playback speed set for Shorts when the reel was left. Holding to go faster is not counted. */
    val speed: Float? = null,
)
