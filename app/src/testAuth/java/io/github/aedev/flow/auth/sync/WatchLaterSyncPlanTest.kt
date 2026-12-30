package io.github.aedev.flow.auth.sync

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Test

class WatchLaterSyncPlanTest {
    private val now = 10 * WATCH_LATER_SETTLE_MS

    @Test
    fun `a video taken out in YouTube's apps leaves Flow's list`() {
        val plan =
            planWatchLaterSync(
                own = mapOf("gone" to 0L, "there" to 0L),
                held = mapOf("gone" to false, "there" to true),
                record = WatchLaterSyncRecord(setOf("gone", "there")),
                nowMs = now,
            )

        assertThat(plan.remove).containsExactly("gone")
        assertThat(plan.seen).containsExactly("there")
    }

    @Test
    fun `a video the account never held stays in Flow`() {
        val plan = planWatchLaterSync(mapOf("flow only" to 0L), mapOf("flow only" to false), WatchLaterSyncRecord(), now)

        assertThat(plan.remove).isEmpty()
        assertThat(plan.seen).isEmpty()
    }

    @Test
    fun `a video just saved, or one YouTube gave no answer for, stays and is remembered`() {
        val plan =
            planWatchLaterSync(
                own = mapOf("saved again" to now - 1_000L, "unanswered" to 0L),
                held = mapOf("saved again" to false),
                record = WatchLaterSyncRecord(setOf("saved again", "unanswered")),
                nowMs = now,
            )

        assertThat(plan.remove).isEmpty()
        assertThat(plan.seen).containsExactly("saved again", "unanswered")
    }

    @Test
    fun `the list is gone through a few videos a run, longest unasked first`() {
        val own = mapOf("old" to 1L, "new" to 5L, "asked" to 9L, "never" to 3L)
        val record = WatchLaterSyncRecord(askedAt = mapOf("asked" to 100L, "old" to 50L))

        assertThat(watchLaterToAsk(own, record, budget = 3)).containsExactly("new", "never", "old").inOrder()
        assertThat(watchLaterToAsk(own, null, budget = 9)).containsExactly("asked", "new", "never", "old").inOrder()
    }

    @Test
    fun `the answer is read from Watch later's own row`() {
        fun body(rows: String) = Json.parseToJsonElement("""{"contents":[{"addToPlaylistRenderer":{"playlists":[$rows]}}]}""").jsonObject

        fun row(
            id: String,
            held: String,
        ) = """{"playlistAddToOptionRenderer":{"playlistId":"$id","containsSelectedVideos":"$held"}}"""

        assertThat(watchLaterHeld(body(row("PL1", "NONE") + "," + row("WL", "ALL")))).isTrue()
        assertThat(watchLaterHeld(body(row("PL1", "ALL") + "," + row("WL", "NONE")))).isFalse()
        assertThat(watchLaterHeld(body(row("PL1", "ALL")))).isNull()
    }

    @Test
    fun `videos new at the top of the account's list are dated, and ones that only moved up are not`() {
        val first = WatchLaterSyncRecord().withArrivals(listOf("a", "b"), nowMs = 1)
        assertThat(first.arrivedAt).isEmpty()

        val second = first.withArrivals(listOf("new", "a", "from the next page"), nowMs = 2)
        assertThat(second.arrivedAt).containsExactly("new", 2L)
        assertThat(second.withArrivals(second.listed.orEmpty(), nowMs = 3)).isEqualTo(second)
    }

    @Test
    fun `a video gone from the newest of the account's list is asked about first`() {
        val own = mapOf("gone" to 90L, "listed" to 80L, "flow only" to 85L, "older" to 10L)
        val record = WatchLaterSyncRecord(seen = setOf("gone", "listed", "older"))

        val missing = missingFromTop(own, record, listed = setOf("listed"), isWholeList = false)

        assertThat(missing).containsExactly("gone")
        assertThat(missingFromTop(own, record, setOf("listed"), isWholeList = true)).containsExactly("gone", "older").inOrder()
        assertThat(watchLaterToAsk(own - "listed", record, budget = 1, first = missing)).containsExactly("gone")
    }
}
