package io.github.aedev.flow.data.recommendation

import io.github.aedev.flow.data.contentfilter.aislist.AiListMatcher
import io.github.aedev.flow.data.contentfilter.isMembersOnly
import io.github.aedev.flow.data.model.Video

/**
 * What the viewer asked not to see, read from the brain in one snapshot for the surfaces that never
 * pass through [FlowNeuroEngine.rank]: Subscriptions, the subscription Shorts queue, search, the
 * player's related list and autoplay, and the Home feed restored from cache.
 *
 * Two strengths, because not every surface should hide the same things (owner decision D5):
 * [hides] is what the viewer said outright, a video marked not interested or a blocked channel, and
 * applies everywhere, Subscriptions included. [hidesFromRecommendations] adds what the engine
 * inferred, the channels a not-interested mark suppresses for a while and blocked topics, and applies
 * only where the app chose the video rather than the viewer.
 *
 * The AI channel list ([ai]) joins [hidesFromRecommendations], so it never reaches Subscriptions.
 * Search, which uses [hides], asks [hidesAsAi] on its own.
 *
 * [hideMembersOnly] is the viewer's own switch, so it joins [hides] (#2575).
 *
 * A blocked topic is a word, and a word also turns up in titles the viewer wants: after [sparing],
 * it no longer hides a video from a channel the viewer subscribes to or has taken to ([takenTo]).
 */
class FeedExclusions(
    val suppressedVideoIds: Set<String> = emptySet(),
    val blockedChannelIds: Set<String> = emptySet(),
    val suppressedChannelIds: Set<String> = emptySet(),
    private val blockedText: (title: String, channelName: String) -> Boolean = { _, _ -> false },
    val ai: AiListMatcher = AiListMatcher.NONE,
    val hideMembersOnly: Boolean = false,
    private val takenTo: (channelId: String) -> Boolean = { false },
    private val sparedSubscriptions: Set<String>? = null,
) {
    val isEmpty: Boolean
        get() =
            suppressedVideoIds.isEmpty() && blockedChannelIds.isEmpty() && suppressedChannelIds.isEmpty() && !ai.isActive &&
                !hideMembersOnly

    fun hides(video: Video): Boolean =
        video.id in suppressedVideoIds || video.featuresAnyChannel(blockedChannelIds) || (hideMembersOnly && video.isMembersOnly)

    fun hidesChannel(channelId: String): Boolean = channelId.isNotBlank() && channelId in blockedChannelIds

    fun hidesAsAi(video: Video): Boolean = ai.blocks(video)

    /** The blocked-words check alone, for cards that carry a name and a byline but no channel. */
    fun hidesText(
        title: String,
        byline: String,
    ): Boolean = blockedText(title, byline)

    fun hidesFromRecommendations(video: Video): Boolean =
        hides(video) ||
            (video.channelId.isNotBlank() && video.channelId in suppressedChannelIds) ||
            (blockedText(video.title, video.channelName) && !spares(video.channelId)) ||
            ai.blocks(video)

    /** True for a video on a blocked topic that is shown all the same, its channel being a spared one. */
    fun showsDespiteTopic(video: Video): Boolean = !hides(video) && blockedText(video.title, video.channelName) && spares(video.channelId)

    private fun spares(channelId: String): Boolean =
        sparedSubscriptions != null && channelId.isNotBlank() && (channelId in sparedSubscriptions || takenTo(channelId))

    /** The same exclusions, with blocked topics no longer hiding the videos of [subscribed] channels and of the ones the viewer has taken to. */
    fun sparing(subscribed: Set<String>): FeedExclusions =
        FeedExclusions(suppressedVideoIds, blockedChannelIds, suppressedChannelIds, blockedText, ai, hideMembersOnly, takenTo, subscribed)

    /** The same exclusions, also hiding every video from [channelIds]. */
    fun hidingChannels(channelIds: Set<String>): FeedExclusions =
        if (channelIds.isEmpty()) {
            this
        } else {
            FeedExclusions(
                suppressedVideoIds,
                blockedChannelIds + channelIds,
                suppressedChannelIds,
                blockedText,
                ai,
                hideMembersOnly,
                takenTo,
                sparedSubscriptions,
            )
        }

    companion object {
        val NONE = FeedExclusions()
    }
}

/** Records a "not interested" mark. Marks never expire; past [max] the oldest are dropped. */
internal fun suppressVideo(
    suppressed: Map<String, Long>,
    videoId: String,
    now: Long,
    max: Int = FlowNeuroEngine.MAX_SUPPRESSED_VIDEOS,
): Map<String, Long> {
    val updated = suppressed + (videoId to now)
    if (updated.size <= max) return updated
    return updated.entries
        .sortedByDescending { it.value }
        .take(max)
        .associate { it.key to it.value }
}

/** A fresh brain that still carries every block and "not interested" mark of this one. */
internal fun UserBrain.keepingHiddenContent(): UserBrain =
    UserBrain(
        blockedChannels = blockedChannels,
        blockedTopics = blockedTopics,
        suppressedVideoIds = suppressedVideoIds,
        suppressedChannels = suppressedChannels,
    )
