package io.github.aedev.flow.data.recommendation

import io.github.aedev.flow.data.model.Video

/**
 * Whether any of [channelIds] made this video, as its channel or as one of its collaborators, so a
 * blocked channel also leaves the collaborations it joins. Only rows that carry the collaborator
 * list can match a guest; RSS rows name the lead channel alone.
 */
fun Video.featuresAnyChannel(channelIds: Set<String>): Boolean =
    channelIds.isNotEmpty() &&
        (
            (channelId.isNotBlank() && channelId in channelIds) ||
                collaborators.any { it.channelId.isNotBlank() && it.channelId in channelIds }
        )
