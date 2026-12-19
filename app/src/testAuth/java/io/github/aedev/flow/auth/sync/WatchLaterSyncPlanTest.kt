package io.github.aedev.flow.auth.sync

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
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
    fun `only a mixed group is asked about in parts`() =
        runTest {
            val ids = (1..8).map { "v$it" }
            var questions = 0
            val held =
                heldEach(ids, budget = 20) { group ->
                    questions++
                    when (group.count { it != "v3" }) {
                        group.size -> Held.ALL
                        0 -> Held.NONE
                        else -> Held.SOME
                    }
                }

            assertThat(held).isEqualTo(ids.associateWith { it != "v3" })
            assertThat(questions).isEqualTo(7)
            assertThat(heldEach(ids, budget = 20) { Held.ALL }).hasSize(8)
            assertThat(heldEach(ids, budget = 20) { null }).isEmpty()
            assertThat(heldEach(ids, budget = 1) { Held.SOME }).isEmpty()
        }

    @Test
    fun `the answer is read from Watch later's own row`() {
        fun body(rows: String) = Json.parseToJsonElement("""{"contents":[{"addToPlaylistRenderer":{"playlists":[$rows]}}]}""").jsonObject

        fun row(
            id: String,
            held: String,
        ) = """{"playlistAddToOptionRenderer":{"playlistId":"$id","containsSelectedVideos":"$held"}}"""

        assertThat(watchLaterHeld(body(row("PL1", "ALL") + "," + row("WL", "SOME")))).isEqualTo(Held.SOME)
        assertThat(watchLaterHeld(body(row("PL1", "ALL")))).isNull()
    }
}
