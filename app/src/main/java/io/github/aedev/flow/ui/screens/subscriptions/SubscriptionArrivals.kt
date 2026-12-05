package io.github.aedev.flow.ui.screens.subscriptions

import io.github.aedev.flow.data.model.Video

/** What a stored feed list shows now, and the whole list held back while it brings uploads the screen does not have. */
internal data class SubscriptionArrivals(
    val shown: List<Video>,
    val held: List<Video>?,
)

/**
 * With refresh-when-opened off, uploads that land while the feed shows wait behind New videos (#2574): rows the
 * screen already has take their updates and removals at once, rows it does not have are held. Nothing is held
 * while the screen has no rows.
 */
internal fun holdNewArrivals(
    shown: List<Video>,
    incoming: List<Video>,
): SubscriptionArrivals {
    if (shown.isEmpty()) return SubscriptionArrivals(incoming, held = null)
    val shownIds = shown.mapTo(HashSet(shown.size)) { it.id }
    if (incoming.all { it.id in shownIds }) return SubscriptionArrivals(incoming, held = null)
    return SubscriptionArrivals(incoming.filter { it.id in shownIds }, held = incoming)
}
