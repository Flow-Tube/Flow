package io.github.aedev.flow.notification

import kotlinx.serialization.Serializable

/**
 * A premiere reminder as the profile keeps it, so it can be queued again after a switch cancelled it.
 * [bellChannelId] is set on the ones the bell queued by itself: they only alert while that bell is still on,
 * and for a stream ([isStream]) while it still covers streams.
 */
@Serializable
data class UpcomingReminder(
    val videoId: String,
    val releaseTimeMs: Long,
    val title: String,
    val channelName: String,
    val thumbnailUrl: String? = null,
    val bellChannelId: String? = null,
    val isStream: Boolean = false,
)
