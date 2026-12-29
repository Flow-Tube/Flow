package io.github.aedev.flow.auth.history

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test

class WatchProgressPlanTest {
    private val firstRead = WatchProgressRecord(scanAtMs = 1_000L, marks = mapOf("v" to WatchMark(60, 1_000L, 0L)))

    @Test
    fun `a video Flow never played goes on from the account's place`() {
        assertThat(WatchMark(60, 1_000L, 0L).resumeOver(ownPositionMs = 0L, ownAtMs = null)).isEqualTo(60_000L)
    }

    @Test
    fun `a place already there at the first read never replaces Flow's own`() {
        assertThat(WatchMark(600, 1_000L, 0L).resumeOver(ownPositionMs = 10_000L, ownAtMs = 2_000L)).isNull()
    }

    @Test
    fun `a watch made elsewhere after Flow's wins, even one further back`() {
        val mark = firstRead.after(mapOf("v" to WatchedTo.Seconds(30)), nowMs = 9_000L).marks.getValue("v")

        assertThat(mark).isEqualTo(WatchMark(30, seenAtMs = 9_000L, notBeforeMs = 1_000L))
        assertThat(mark.resumeOver(ownPositionMs = 60_000L, ownAtMs = 900L)).isEqualTo(30_000L)
    }

    @Test
    fun `started in Flow and watched on elsewhere before the next read goes on from the later place`() {
        val mark = WatchMark(900, seenAtMs = 9_000L, notBeforeMs = 1_000L)

        assertThat(mark.resumeOver(ownPositionMs = 600_000L, ownAtMs = 5_000L)).isEqualTo(900_000L)
        assertThat(mark.copy(seconds = null).resumeOver(ownPositionMs = 600_000L, ownAtMs = 5_000L)).isEqualTo(0L)
    }

    @Test
    fun `the place Flow itself reported, a little behind, leaves Flow's own`() {
        assertThat(WatchMark(590, 9_000L, 1_000L).resumeOver(ownPositionMs = 600_000L, ownAtMs = 5_000L)).isNull()
    }

    @Test
    fun `a place seen before Flow went back in the video leaves Flow's own`() {
        assertThat(WatchMark(900, 9_000L, 1_000L).resumeOver(ownPositionMs = 100_000L, ownAtMs = 20_000L)).isNull()
    }

    @Test
    fun `an unchanged place keeps its date, and one off the page is kept`() {
        val record = firstRead.after(mapOf("v" to WatchedTo.Seconds(60)), 5_000L).after(mapOf("w" to WatchedTo.End), 9_000L)

        assertThat(record.marks.getValue("v")).isEqualTo(WatchMark(60, 1_000L, 0L))
        assertThat(record.marks.getValue("w")).isEqualTo(WatchMark(null, 9_000L, 5_000L))
        assertThat(record.marks.keys).containsExactly("w", "v").inOrder()
    }

    @Test
    fun `places are read from the link or the bar, and a bare tenth says nothing`() {
        fun row(
            id: String,
            percent: Int,
            start: Int?,
            length: String = "10:35",
        ) = """{"lockupViewModel":{"contentId":"$id","contentImage":{"overlays":[{"badges":[{"thumbnailBadgeViewModel":""" +
            """{"text":"$length"}}],"bar":{"startPercent":$percent}}]},""" +
            """"tap":{"watchEndpoint":{"videoId":"$id"${start?.let { ",\"startTimeSeconds\":$it" }.orEmpty()}}}}}"""

        val page =
            Json.parseToJsonElement(
                "[${row("half", 53, 1326)},${row("done", 100, null)},${row("begun", 10, null)}," +
                    "${row("bar", 32, null)},${row("long", 50, null, "1:02:03")},${row("live", 40, null, "LIVE")}]",
            )

        assertThat(parseWatchProgress(page))
            .containsExactly(
                "half",
                WatchedTo.Seconds(1326),
                "done",
                WatchedTo.End,
                "bar",
                WatchedTo.Seconds(203),
                "long",
                WatchedTo.Seconds(1861),
            ).inOrder()
    }
}
