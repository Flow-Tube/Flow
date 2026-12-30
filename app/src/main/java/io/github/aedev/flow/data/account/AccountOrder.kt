package io.github.aedev.flow.data.account

import io.github.aedev.flow.data.model.Video

/**
 * Flow's own items and the [account]'s others as one list, newest first, each where it was added. Both lists are newest
 * first already, so the items they share place the rest: Flow's own keep their order, and one only the account has goes
 * right before the next item below it on YouTube that Flow has too. Where neither side's shared items tell, dates do:
 * [addedAt] of Flow's own, and [seenAt], when Flow first saw one come in on the account. One without a date goes below.
 */
internal fun <T> List<T>.mixedWithAccount(
    account: List<T>,
    seenAt: Map<String, Long>,
    addedAt: (T) -> Long?,
    id: (T) -> String,
): List<T> {
    if (account.isEmpty()) return this
    val own = mapTo(HashSet(), id)
    if (account.all { id(it) in own }) return this
    val before = HashMap<String, MutableList<T>>()
    var group = mutableListOf<T>()
    var lastShared: String? = null
    for (item in account) {
        val itemId = id(item)
        if (itemId in own) {
            if (group.isNotEmpty()) before[itemId] = group
            group = mutableListOf()
            lastShared = itemId
        } else {
            group += item
        }
    }
    val trailing = group
    val result = ArrayList<T>(size + account.size)
    var gap = mutableListOf<T>()
    var openGroup = if (lastShared == null) trailing else mutableListOf()
    val shared = account.mapTo(HashSet(), id).apply { retainAll(own) }
    for (item in this) {
        val itemId = id(item)
        if (itemId !in shared) {
            gap += item
            continue
        }
        result += newestFirst(gap, openGroup + before[itemId].orEmpty(), seenAt, addedAt, id)
        result += item
        gap = mutableListOf()
        openGroup = if (itemId == lastShared) trailing else mutableListOf()
    }
    result += newestFirst(gap, openGroup, seenAt, addedAt, id)
    return result
}

/** Merges two newest-first lists by date, keeping each one's own order. */
private fun <T> newestFirst(
    own: List<T>,
    account: List<T>,
    seenAt: Map<String, Long>,
    addedAt: (T) -> Long?,
    id: (T) -> String,
): List<T> {
    if (own.isEmpty()) return account
    if (account.isEmpty()) return own
    val ownDates = own.map { addedAt(it) ?: 0L }.newestBelow()
    val accountDates = account.map { seenAt[id(it)] ?: 0L }.newestBelow()
    val merged = ArrayList<T>(own.size + account.size)
    var next = 0
    own.forEachIndexed { index, item ->
        while (next < account.size && accountDates[next] > ownDates[index]) merged += account[next++]
        merged += item
    }
    for (index in next until account.size) merged += account[index]
    return merged
}

/** An item above another in a newest-first list was added no earlier than it. */
private fun List<Long>.newestBelow(): List<Long> = asReversed().runningReduce(::maxOf).asReversed()

/** Flow's own videos of a newest-first list mixed with the [account]'s, as [mixedWithAccount] places them. */
fun List<Video>.mixedWithAccount(account: AccountListRead): List<Video> =
    mixedWithAccount(account.videos, account.seenAt, Video::addedAtInPlaylist, Video::id)

/**
 * When each video of a [mixedWithAccount] list that has no date of its own was added, as near as its place tells: when
 * Flow [seenAt] it come in, or else just after the video below it.
 */
fun List<Video>.datesByPlace(seenAt: Map<String, Long>): Map<String, Long> {
    val dates = HashMap<String, Long>()
    var below = 0L
    for (video in asReversed()) {
        val own = video.addedAtInPlaylist
        if (own == null) dates[video.id] = seenAt[video.id] ?: (below + 1)
        below = own ?: dates.getValue(video.id)
    }
    return dates
}
