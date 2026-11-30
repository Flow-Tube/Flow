package io.github.aedev.flow.data.video.downloader.collection

/** What joined a downloaded playlist since its download last saw the list. Pure, so it is unit tested. */
internal object PlaylistAdditions {
    /**
     * The [listed] ids the collection has no member row for, in list order and once each. A member in any state
     * counts as seen: one left out stays out, and one removed upstream that comes back is the next download's call.
     */
    fun newIds(
        listed: List<String>,
        members: Set<String>,
    ): List<String> = listed.distinct().filterNot { it in members }
}
