package io.github.aedev.flow.data.account

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.VideoHistoryEntry
import io.github.aedev.flow.data.model.Video
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class AccountHistoryDaysTest {
    // A Sunday.
    private val today = LocalDate.of(2026, 12, 13)

    @Test
    fun `reads today, yesterday, weekdays and dates`() {
        assertThat(historyDay("Today", today)).isEqualTo(today)
        assertThat(historyDay("Yesterday", today)).isEqualTo(LocalDate.of(2026, 12, 12))
        assertThat(historyDay("Friday", today)).isEqualTo(LocalDate.of(2026, 12, 11))
        assertThat(historyDay("Monday", today)).isEqualTo(LocalDate.of(2026, 12, 7))
        assertThat(historyDay("Dec 6", today)).isEqualTo(LocalDate.of(2026, 12, 6))
        assertThat(historyDay("Dec 20", today)).isEqualTo(LocalDate.of(2025, 12, 20))
        assertThat(historyDay("Nov 3, 2024", today)).isEqualTo(LocalDate.of(2024, 11, 3))
        assertThat(historyDay("Aujourd'hui", today)).isNull()
    }

    private fun video(id: String) =
        Video(id = id, title = id, channelName = "", channelId = "", thumbnailUrl = "", duration = 60, viewCount = 0, uploadDate = "")

    private fun entry(
        id: String,
        at: Long,
    ) = VideoHistoryEntry(videoId = id, position = 0, duration = 0, timestamp = at, title = id, thumbnailUrl = "")

    private fun ms(day: LocalDate) = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    @Test
    fun `videos watched elsewhere today stay on today above an old Flow entry`() {
        val now = ms(today) + 20 * 3_600_000L
        val oldShared = entry("old", ms(LocalDate.of(2026, 11, 1)) + 1_000)
        val days = mapOf("new1" to today, "old" to LocalDate.of(2026, 11, 1))

        val merged = withAccountHistory(listOf(oldShared), listOf(video("new1"), video("new2"), video("old")), now, days, ZoneOffset.UTC)

        val byId = merged.associateBy { it.videoId }
        assertThat(byId.getValue("new1").timestamp).isIn(ms(today)..now)
        assertThat(byId.getValue("new2").timestamp).isIn(ms(today)..now)
        assertThat(byId.getValue("new1").timestamp).isGreaterThan(byId.getValue("new2").timestamp)
        assertThat(byId.getValue("old").timestamp).isEqualTo(oldShared.timestamp)
    }

    @Test
    fun `a video on an earlier day sits inside that day`() {
        val now = ms(today) + 3_600_000L
        val friday = LocalDate.of(2026, 12, 11)

        val merged =
            withAccountHistory(emptyList(), listOf(video("a"), video("b")), now, mapOf("a" to today, "b" to friday), ZoneOffset.UTC)

        val b = merged.single { it.videoId == "b" }.timestamp
        assertThat(b).isIn(ms(friday) until ms(friday.plusDays(1)))
    }
}
