package io.github.aedev.flow.ui.screens.notifications

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.account.ACCOUNT_NOTIFICATION
import io.github.aedev.flow.data.local.entity.NotificationEntity
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class NotificationSourcesTest {
    private fun row(
        id: Int,
        videoId: String,
        at: Long,
        type: String = "NEW_VIDEO",
    ) = NotificationEntity(id = id, videoId = videoId, title = "", channelName = "", thumbnailUrl = null, timestamp = at, type = type)

    @Test
    fun `both lists join by time and an upload both tell about shows once`() {
        val own = listOf(row(1, "a", 30), row(2, "b", 10))
        val account =
            listOf(
                row(-1, "a", 31, ACCOUNT_NOTIFICATION),
                row(-2, "", 20, ACCOUNT_NOTIFICATION),
                row(-3, "", 15, ACCOUNT_NOTIFICATION),
            )

        assertThat(mergeInbox(own, account, InboxOrigin.ALL).map { it.id }).containsExactly(1, -2, -3, 2).inOrder()
        assertThat(mergeInbox(own, account, InboxOrigin.FLOW)).isEqualTo(own)
        assertThat(mergeInbox(own, account, InboxOrigin.YOUTUBE)).isEqualTo(account)
    }

    @Test
    fun `the account's rows show their age and never a clock time`() {
        val yesterday = Instant.parse("2026-01-01T10:00:00Z").toEpochMilli()
        val today = LocalDate.of(2026, 1, 2)

        assertThat(
            row(-1, "a", yesterday, ACCOUNT_NOTIFICATION).time(today, ZoneOffset.UTC),
        ).isEqualTo(NotificationTime.Relative(yesterday))
        assertThat(row(1, "a", yesterday).time(today, ZoneOffset.UTC)).isInstanceOf(NotificationTime.TimeOfDay::class.java)
    }
}
