package io.github.aedev.flow.auth.sync

import io.github.aedev.flow.innertube.pages.arrayOrNull
import io.github.aedev.flow.innertube.pages.objectOrNull
import io.github.aedev.flow.innertube.pages.stringOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** The videos of Flow's own Watch later that the account's has held too. */
@Serializable
internal data class WatchLaterSyncRecord(
    val seen: Set<String> = emptySet(),
)

internal class WatchLaterSyncPlan(
    val remove: Set<String>,
    val seen: Set<String>,
)

/** How many of the videos asked about are in the account's Watch later. */
internal enum class Held { ALL, SOME, NONE }

/** A save this recent may not show on every YouTube server yet, so its absence says nothing. */
internal const val WATCH_LATER_SETTLE_MS = 10 * 60_000L

/**
 * What leaves Flow's own Watch later: a video the account held before and holds no longer was taken out in YouTube's
 * apps. [own] is Flow's list with when each was saved, [held] what YouTube answered for each video asked about; one it
 * did not answer for stays as it was. A video the account never held is Flow's alone and is never taken out.
 */
internal fun planWatchLaterSync(
    own: Map<String, Long>,
    held: Map<String, Boolean>,
    record: WatchLaterSyncRecord?,
    nowMs: Long,
): WatchLaterSyncPlan {
    val before = record?.seen.orEmpty()
    val remove =
        own
            .filter { (id, savedAt) -> held[id] == false && id in before && nowMs - savedAt >= WATCH_LATER_SETTLE_MS }
            .keys
    val seen = own.keys.filterTo(HashSet()) { id -> id !in remove && (held[id] == true || id in before) }
    return WatchLaterSyncPlan(remove, seen)
}

/**
 * Which of [ids] the account holds, from as few questions as it takes: [ask] answers for a whole group, and only a
 * mixed group is split. Stops after [budget] questions or the first without an answer; the rest are left out.
 */
internal suspend fun heldEach(
    ids: List<String>,
    budget: Int,
    ask: suspend (List<String>) -> Held?,
): Map<String, Boolean> {
    val found = HashMap<String, Boolean>()
    val groups = ArrayDeque(ids.chunked(HELD_GROUP))
    var left = budget
    while (groups.isNotEmpty() && left-- > 0) {
        val group = groups.removeFirst()
        when (ask(group) ?: return found) {
            Held.ALL -> group.forEach { found[it] = true }
            Held.NONE -> group.forEach { found[it] = false }
            Held.SOME -> if (group.size > 1) group.chunked((group.size + 1) / 2).forEach(groups::addLast)
        }
    }
    return found
}

/** Watch later's own answer in a `playlist/get_add_to_playlist` body, null when it is not there. */
internal fun watchLaterHeld(body: JsonObject): Held? =
    body["contents"]
        .arrayOrNull()
        .orEmpty()
        .flatMap {
            it
                .objectOrNull()
                ?.get("addToPlaylistRenderer")
                .objectOrNull()
                ?.get("playlists")
                .arrayOrNull()
                .orEmpty()
        }.mapNotNull { it.objectOrNull()?.get("playlistAddToOptionRenderer").objectOrNull() }
        .firstOrNull { it["playlistId"].stringOrNull() == "WL" }
        ?.let { option -> Held.entries.firstOrNull { it.name == option["containsSelectedVideos"].stringOrNull() } }

private const val HELD_GROUP = 50
