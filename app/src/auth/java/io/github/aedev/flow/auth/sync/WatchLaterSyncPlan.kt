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
    /** When each video of Flow's list was last asked about. */
    val askedAt: Map<String, Long> = emptyMap(),
)

internal fun WatchLaterSyncRecord?.orEmpty(): WatchLaterSyncRecord = this ?: WatchLaterSyncRecord()

internal class WatchLaterSyncPlan(
    val remove: Set<String>,
    val seen: Set<String>,
)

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
 * The videos of [own] to ask about in one run, at most [budget]: YouTube answers for one video at a time, so the list is
 * gone through over several runs, those asked about longest ago (or never) first, then the newest saves.
 */
internal fun watchLaterToAsk(
    own: Map<String, Long>,
    record: WatchLaterSyncRecord?,
    budget: Int,
): List<String> {
    val askedAt = record?.askedAt.orEmpty()
    return own.entries
        .sortedWith(compareBy<Map.Entry<String, Long>> { askedAt[it.key] ?: 0L }.thenByDescending { it.value })
        .take(budget)
        .map { it.key }
}

/** Whether the account's Watch later holds the video a `playlist/get_add_to_playlist` body is for; null when it does not say. */
internal fun watchLaterHeld(body: JsonObject): Boolean? =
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
        ?.let { option ->
            when (option["containsSelectedVideos"].stringOrNull()) {
                "ALL" -> true
                "NONE" -> false
                else -> null
            }
        }
