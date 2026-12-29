package io.github.aedev.flow.auth.account

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.auth.cookies.CookieJar
import io.github.aedev.flow.auth.session.AccountSession
import io.github.aedev.flow.auth.session.Identity
import org.junit.Test

class PingHeadersTest {
    private fun session(pageId: String?) =
        AccountSession(
            generation = 1,
            cookies = CookieJar.parse("SAPISID=abc; SID=x"),
            authUser = 2,
            visitorData = "visitor",
            identity = Identity("channel||user", pageId),
            createdAtEpochSeconds = 0,
        )

    @Test
    fun `a video's play names the account and the channel it was watched as`() {
        val headers = pingHeaders(session(pageId = "page"), "vid", music = false, epochSeconds = 1)

        assertThat(headers).containsEntry("X-Goog-AuthUser", "2")
        assertThat(headers).containsEntry("X-Goog-PageId", "page")
        assertThat(headers).containsEntry("Referer", "https://www.youtube.com/watch?v=vid")
        assertThat(headers["Authorization"]).startsWith("SAPISIDHASH 1_")
    }

    @Test
    fun `a song's play is signed for YouTube Music, and the main channel names no page`() {
        val headers = pingHeaders(session(pageId = null), "vid", music = true, epochSeconds = 1)

        assertThat(headers).containsEntry("Origin", "https://music.youtube.com")
        assertThat(headers).doesNotContainKey("X-Goog-PageId")
    }
}
