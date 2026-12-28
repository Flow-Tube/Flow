/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 *
 * This recommendation algorithm (FlowNeuroEngine) is the intellectual property
 * of the Flow project. Any use of this code in other projects must
 * explicitly credit "Flow Android Client" and link back to the original repository.
 */

package io.github.aedev.flow.data.recommendation

import io.github.aedev.flow.data.localmedia.LocalMediaIds

/**
 * Ids that stand for nothing on YouTube. History rows of earlier builds hold device files without
 * their local flag, and downloads filed under one made-up channel, so the engine judges by the id:
 * a file name is no interest, and a hundred unrelated videos are no channel.
 */
internal object NeuroPlaceholders {
    // RecoveredDownload.idFor: a file found on disk whose video is not known.
    private const val RECOVERED_FILE_PREFIX = "recovered_"
    private const val LOCAL_CHANNEL = "local"

    fun isDeviceFile(videoId: String): Boolean = LocalMediaIds.isLocal(videoId) || videoId.startsWith(RECOVERED_FILE_PREFIX)

    fun namesChannel(channelId: String): Boolean = channelId.isNotBlank() && !channelId.equals(LOCAL_CHANNEL, ignoreCase = true)

    /** [brain] without what was learned about a channel that is none; [brain] itself when it holds nothing of the kind. */
    fun withoutPlaceholderChannels(brain: UserBrain): UserBrain {
        val known = brain.channelScores.keys.any { !namesChannel(it) } || brain.channelTopicProfiles.keys.any { !namesChannel(it) }
        val witnessed = brain.topicEvidence.values.any { evidence -> evidence.channelIds.any { !namesChannel(it) } }
        if (!known && !witnessed) return brain
        return brain.copy(
            channelScores = brain.channelScores.filterKeys(::namesChannel),
            channelTopicProfiles = brain.channelTopicProfiles.filterKeys(::namesChannel),
            topicEvidence =
                if (witnessed) {
                    brain.topicEvidence.mapValues { (_, evidence) ->
                        evidence.copy(channelIds = evidence.channelIds.filterTo(LinkedHashSet(), ::namesChannel))
                    }
                } else {
                    brain.topicEvidence
                },
        )
    }
}
