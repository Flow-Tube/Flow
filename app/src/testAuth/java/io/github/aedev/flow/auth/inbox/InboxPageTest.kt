package io.github.aedev.flow.auth.inbox

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test

class InboxPageTest {
    private val body =
        Json.parseToJsonElement(
            """{"items":[
              {"notificationRenderer":{"notificationId":"1","shortMessage":{"simpleText":"For you: Someone"},
                "sentTimeText":{"simpleText":"2 days ago"},
                "videoThumbnail":{"thumbnails":[{"url":"https://i.ytimg.com/a.jpg"}]},
                "navigationEndpoint":{"commandMetadata":{"webCommandMetadata":{"url":"/watch?v=vid"}},"watchEndpoint":{"videoId":"vid"}},
                "recordClickEndpoint":{"recordNotificationInteractionsEndpoint":{"serializedInteractionsRequest":"READ"}},
                "contextualMenu":{"menuRenderer":{"items":[
                  {"menuServiceItemRenderer":{"serviceEndpoint":{"recordNotificationInteractionsEndpoint":
                    {"serializedInteractionsRequest":"HIDE","actions":[{"hideEnclosingAction":{"notificationId":"1"}}]}}}},
                  {"menuServiceItemRenderer":{"serviceEndpoint":{"notificationOptOutEndpoint":{"serializedOptOut":"OFF"}}}}]}}}},
              {"notificationRenderer":{"notificationId":"2","shortMessage":{"runs":[{"text":"A "},{"text":"post"}]},
                "sentTimeText":{"simpleText":"2 days ago"},
                "navigationEndpoint":{"commandMetadata":{"webCommandMetadata":{"url":"/post/xyz"}}}}},
              {"continuationItemRenderer":{"continuationEndpoint":{"getNotificationMenuEndpoint":{"ctoken":"NEXT"}}}}]}""",
        )

    @Test
    fun `rows carry their video, their requests and the next page`() {
        val page = parseInboxPage(body)

        assertThat(page.next).isEqualTo("NEXT")
        assertThat(page.items.map { it.message }).containsExactly("For you: Someone", "A post").inOrder()
        with(page.items.first()) {
            assertThat(videoId).isEqualTo("vid")
            assertThat(readRequest).isEqualTo("READ")
            assertThat(hideRequest).isEqualTo("HIDE")
        }
        assertThat(page.items.last().videoId).isNull()
        assertThat(page.items.last().path).isEqualTo("/post/xyz")
    }

    @Test
    fun `rows of the same age keep YouTube's order and never meet a stored id`() {
        val now = 1_700_000_000_000L
        val rows = parseInboxPage(body).items.toNotifications("en", now)

        assertThat(rows[0].timestamp).isEqualTo(now - 2 * 86_400_000L)
        assertThat(rows[1].timestamp).isLessThan(rows[0].timestamp)
        assertThat(rows.all { it.id < 0 }).isTrue()
    }

    @Test
    fun `the unseen count is read`() {
        assertThat(
            parseUnseenCount(Json.parseToJsonElement("""{"actions":[{"updateNotificationsUnseenCountAction":{"unseenCount":12}}]}""")),
        ).isEqualTo(12)
    }
}
