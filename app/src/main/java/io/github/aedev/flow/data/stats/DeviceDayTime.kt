package io.github.aedev.flow.data.stats

import io.github.aedev.flow.data.recommendation.music.MusicStatsStorage
import kotlinx.serialization.Serializable
import java.time.LocalDate

/**
 * One device's watching and listening time on one of its local days, as linked devices share it
 * (spec/protocol.md, `watch_time`). [ledger] names the device's recap ledger, not the device: it
 * travels in backups, so a device that links again doesn't count its days twice (#2675).
 */
@Serializable
data class DeviceDayTime(
    val ledger: String,
    val date: String,
    val device: String,
    val videoMs: Long,
    val musicMs: Long,
    val hlc: String,
) {
    val id: String get() = dayId(ledger, date)

    fun dateOrNull(): LocalDate? = runCatching { LocalDate.parse(date) }.getOrNull()
}

internal fun dayId(
    ledger: String,
    date: String,
): String = "$ledger:$date"

/**
 * [remote] merged into [local] by id: each time field keeps the larger value, and the device name comes with
 * the later [DeviceDayTime.hlc], so applying a day again changes nothing. Days of [ownLedger] are left out:
 * this device's own ledger already holds them.
 */
internal fun mergeDeviceDays(
    local: Map<String, DeviceDayTime>,
    remote: List<DeviceDayTime>,
    ownLedger: String?,
): Map<String, DeviceDayTime> {
    val merged = HashMap(local)
    remote.forEach { day ->
        if (day.ledger == ownLedger || day.dateOrNull() == null) return@forEach
        val held = merged[day.id]
        merged[day.id] = if (held == null) day.sanitized() else held.mergedWith(day)
    }
    return merged
}

private fun DeviceDayTime.sanitized() = copy(videoMs = videoMs.coerceAtLeast(0L), musicMs = musicMs.coerceAtLeast(0L))

private fun DeviceDayTime.mergedWith(other: DeviceDayTime): DeviceDayTime {
    val later = compareValuesBy(this, other, { it.hlc }, { it.device }).let { if (it >= 0) this else other }
    return later.copy(videoMs = maxOf(videoMs, other.videoMs, 0L), musicMs = maxOf(musicMs, other.musicMs, 0L))
}

/** This device's own days from its two recap ledgers, one per local day with any time, stamped [hlc]. */
internal fun ownDeviceDays(
    ledger: String,
    device: String,
    hlc: String,
    video: VideoStatsSnapshot,
    music: MusicStatsStorage.SerializableStats,
): List<DeviceDayTime> {
    val videoDays = RecapAggregates.dailyTime(video, MusicStatsStorage.SerializableStats(), LocalDate.MIN, LocalDate.MAX)
    val musicDays = RecapAggregates.dailyTime(VideoStatsSnapshot(), music, LocalDate.MIN, LocalDate.MAX)
    return (videoDays.keys + musicDays.keys)
        .sorted()
        .map { date -> DeviceDayTime(ledger, date.toString(), device, videoDays[date] ?: 0L, musicDays[date] ?: 0L, hlc) }
        .filter { it.videoMs > 0L || it.musicMs > 0L }
}

/** What a recap counts of a day: [videoMs], [musicMs], or both. */
enum class DayTimeSource { ALL, VIDEO, MUSIC }

/** Other devices' time per day, the way [source] counts it. */
internal fun List<DeviceDayTime>.timePerDay(source: DayTimeSource = DayTimeSource.ALL): Map<LocalDate, Long> {
    val days = HashMap<LocalDate, Long>()
    forEach { day ->
        val date = day.dateOrNull() ?: return@forEach
        val ms =
            when (source) {
                DayTimeSource.ALL -> day.videoMs + day.musicMs
                DayTimeSource.VIDEO -> day.videoMs
                DayTimeSource.MUSIC -> day.musicMs
            }
        if (ms > 0L) days[date] = (days[date] ?: 0L) + ms
    }
    return days
}

/** One other device: its latest name and its time per day. */
data class OtherDevice(
    val ledger: String,
    val name: String,
    val dayMs: Map<LocalDate, Long>,
)

/** [this] grouped by device, the one with the most time first; each named as on its latest day. */
internal fun List<DeviceDayTime>.byDevice(): List<OtherDevice> =
    groupBy { it.ledger }
        .map { (ledger, days) ->
            OtherDevice(ledger, days.maxBy { it.date }.device, days.timePerDay())
        }.filter { it.dayMs.isNotEmpty() }
        .sortedByDescending { it.dayMs.values.sum() }
