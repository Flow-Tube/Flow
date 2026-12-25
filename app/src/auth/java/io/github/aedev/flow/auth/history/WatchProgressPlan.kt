package io.github.aedev.flow.auth.history

import io.github.aedev.flow.innertube.pages.objectOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/** How far into a video the account's history says the viewer is. */
internal sealed interface WatchedTo {
    data class Seconds(
        val value: Int,
    ) : WatchedTo

    data object End : WatchedTo
}

/**
 * Where the account left a video. YouTube gives no time of watching, so a place is dated by the reads around it: it was
 * first there at [seenAtMs], and not yet at the read before, [notBeforeMs] (0 when there was none).
 */
@Serializable
internal data class WatchMark(
    /** Null for a video watched to its end. */
    val seconds: Int?,
    val seenAtMs: Long,
    val notBeforeMs: Long,
)

@Serializable
internal data class WatchProgressRecord(
    val scanAtMs: Long = 0L,
    /** Newest first. */
    val marks: Map<String, WatchMark> = emptyMap(),
)

/** [read], the account's newest history, put over this record: an unchanged place keeps the time it was first seen. */
internal fun WatchProgressRecord?.after(
    read: Map<String, WatchedTo>,
    nowMs: Long,
): WatchProgressRecord {
    val before = this?.marks.orEmpty()
    val marks = LinkedHashMap<String, WatchMark>()
    read.forEach { (id, to) ->
        val seconds = (to as? WatchedTo.Seconds)?.value
        val known = before[id]
        marks[id] = if (known != null && known.seconds == seconds) known else WatchMark(seconds, nowMs, this?.scanAtMs ?: 0L)
    }
    before.forEach { (id, mark) -> if (marks.size < MARKS_KEPT) marks.putIfAbsent(id, mark) }
    return WatchProgressRecord(nowMs, marks)
}

/**
 * Where to resume when the account's place is the later watch, null when Flow's own is ([ownPositionMs], written at
 * [ownAtMs]; null when Flow has none). It is later when it appeared after Flow last played the video. When both
 * happened between the same two reads, a place further on than Flow's, or the end, can only come from another app,
 * since Flow reports no further than it played.
 */
internal fun WatchMark.resumeOver(
    ownPositionMs: Long,
    ownAtMs: Long?,
): Long? {
    val positionMs = (seconds ?: 0) * 1_000L
    val later =
        ownAtMs == null ||
            ownAtMs <= notBeforeMs ||
            (ownAtMs < seenAtMs && (seconds == null || positionMs > ownPositionMs + AHEAD_MS))
    return positionMs.takeIf { later }
}

/**
 * The place of each video on a page of the account's history, newest first. A row gives either a start time or only
 * its bar, a whole percent rounded down; the bar never shows under a tenth, so a bare tenth says nothing, while a
 * longer bar on a video of known length gives a place at most a hundredth early.
 */
internal fun parseWatchProgress(body: JsonElement): Map<String, WatchedTo> {
    val found = LinkedHashMap<String, WatchedTo>()

    fun visit(node: JsonElement) {
        when (node) {
            is JsonObject -> {
                val video = node["lockupViewModel"].objectOrNull()
                if (video == null) {
                    node.values.forEach(::visit)
                    return
                }
                val id = (video["contentId"] as? JsonPrimitive)?.contentOrNull ?: return
                val start = video.firstInt("startTimeSeconds")
                val image = video["contentImage"]
                val percent = image?.firstInt("startPercent") ?: 0
                val length = image?.lengthSeconds()
                val to =
                    when {
                        start != null && start > 0 -> WatchedTo.Seconds(start)
                        percent >= 100 -> WatchedTo.End
                        percent > BAR_FLOOR_PERCENT && length != null -> WatchedTo.Seconds(length * percent / 100)
                        else -> null
                    }
                if (to != null) found.putIfAbsent(id, to)
            }

            is JsonArray -> {
                node.forEach(::visit)
            }

            else -> {}
        }
    }
    visit(body)
    return found
}

private fun JsonElement.firstInt(key: String): Int? =
    when (this) {
        is JsonObject -> (this[key] as? JsonPrimitive)?.intOrNull ?: values.firstNotNullOfOrNull { it.firstInt(key) }
        is JsonArray -> firstNotNullOfOrNull { it.firstInt(key) }
        else -> null
    }

/** The length on a thumbnail's badge, such as 10:35 or 1:02:03. */
private fun JsonElement.lengthSeconds(): Int? =
    when (this) {
        is JsonObject -> {
            val badge = (this["thumbnailBadgeViewModel"] as? JsonObject)?.get("text") as? JsonPrimitive
            badge?.contentOrNull?.let(::clockSeconds) ?: values.firstNotNullOfOrNull { it.lengthSeconds() }
        }

        is JsonArray -> {
            firstNotNullOfOrNull { it.lengthSeconds() }
        }

        else -> {
            null
        }
    }

private fun clockSeconds(text: String): Int? {
    if (!ClockPattern.matches(text)) return null
    return text.split(':').fold(0) { total, part -> total * 60 + part.toInt() }
}

private val ClockPattern = Regex("""(\d+:)?\d{1,2}:\d{2}""")

private const val BAR_FLOOR_PERCENT = 10

private const val MARKS_KEPT = 300

/** More than a seek or a rounded second apart. */
private const val AHEAD_MS = 5_000L
