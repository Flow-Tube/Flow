package io.github.aedev.flow.data.stats

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.recommendation.music.MusicStatsStorage
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class DeviceDayTimeTest {
    private fun day(
        ledger: String = "pc",
        date: String = "2026-12-14",
        device: String = "Desktop",
        videoMs: Long = 0L,
        musicMs: Long = 0L,
        hlc: String = "0000000000001-0000-node",
    ) = DeviceDayTime(ledger, date, device, videoMs, musicMs, hlc)

    @Test
    fun `merging keeps the larger time of each kind, and merging again changes nothing`() {
        val first = mergeDeviceDays(emptyMap(), listOf(day(videoMs = 4_000L, musicMs = 900L)), ownLedger = "phone")
        val second = mergeDeviceDays(first, listOf(day(videoMs = 3_000L, musicMs = 1_200L)), ownLedger = "phone")

        assertThat(second.values.single().videoMs).isEqualTo(4_000L)
        assertThat(second.values.single().musicMs).isEqualTo(1_200L)
        assertThat(mergeDeviceDays(second, listOf(day(videoMs = 3_000L, musicMs = 1_200L)), "phone")).isEqualTo(second)
    }

    @Test
    fun `the later stamp names the device`() {
        val held = mapOf(day().id to day(device = "Old name", hlc = "0000000000001-0000-node"))
        val merged = mergeDeviceDays(held, listOf(day(device = "New name", hlc = "0000000000002-0000-node")), "phone")

        assertThat(merged.values.single().device).isEqualTo("New name")
        assertThat(mergeDeviceDays(merged, listOf(day(device = "Old name")), "phone").values.single().device).isEqualTo("New name")
    }

    @Test
    fun `this device's own days and unreadable dates are never kept`() {
        val merged =
            mergeDeviceDays(emptyMap(), listOf(day(ledger = "phone", videoMs = 1L), day(date = "yesterday", videoMs = 1L)), "phone")

        assertThat(merged).isEmpty()
    }

    @Test
    fun `this device's days come from both ledgers, one per day with any time`() {
        val december = LedgerTime.monthKey(YearMonth.of(2026, 12))
        val video =
            VideoStatsSnapshot(
                months =
                    mapOf(december to VideoMonthRecord(watchedMs = 7_000L, dayMs = mapOf(13 to 5_000L, 14 to 2_000L))),
            )
        val music =
            MusicStatsStorage.SerializableStats(
                months = mapOf(december to MusicStatsStorage.SerializableMonth(listenedMs = 3_000L, dayMs = mapOf(14 to 3_000L))),
            )

        val days = ownDeviceDays("phone", "Pixel", "hlc", video, music)

        assertThat(days)
            .containsExactly(
                DeviceDayTime("phone", "2026-12-13", "Pixel", 5_000L, 0L, "hlc"),
                DeviceDayTime("phone", "2026-12-14", "Pixel", 2_000L, 3_000L, "hlc"),
            ).inOrder()
        assertThat(days.last().id).isEqualTo("phone:2026-12-14")
    }

    @Test
    fun `days add up per date, counting only the kind a recap shows`() {
        val days = listOf(day(videoMs = 4_000L, musicMs = 1_000L), day(ledger = "tv", videoMs = 2_000L))
        val date = LocalDate.of(2026, 12, 14)

        assertThat(days.timePerDay()[date]).isEqualTo(7_000L)
        assertThat(days.timePerDay(DayTimeSource.VIDEO)[date]).isEqualTo(6_000L)
        assertThat(days.timePerDay(DayTimeSource.MUSIC)[date]).isEqualTo(1_000L)
    }

    @Test
    fun `devices come with their latest name, the busiest first`() {
        val devices =
            listOf(
                day(ledger = "tv", device = "TV", videoMs = 1_000L),
                day(device = "Old desktop", date = "2026-12-13", videoMs = 4_000L),
                day(device = "Desktop", videoMs = 1_000L),
            ).byDevice()

        assertThat(devices.map { it.name }).containsExactly("Desktop", "TV").inOrder()
        assertThat(devices.first().dayMs).hasSize(2)
    }
}
