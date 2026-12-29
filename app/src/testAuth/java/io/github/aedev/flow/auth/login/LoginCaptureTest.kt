package io.github.aedev.flow.auth.login

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LoginCaptureTest {
    private fun evaluated(json: String) = "\"" + json.replace("\"", "\\\"") + "\""

    @Test
    fun `reads the page identity evaluateJavascript returns`() {
        val identity = LoginCapture.parseIdentity(evaluated("""{"l":true,"v":"Cgt2aXNpdG9y","d":"page||117","s":"1"}"""))

        assertThat(
            identity,
        ).isEqualTo(PageIdentity(loggedIn = true, visitorData = "Cgt2aXNpdG9y", dataSyncId = "page||117", sessionIndex = 1))
    }

    @Test
    fun `a signed out or unreadable page gives nothing to capture`() {
        assertThat(LoginCapture.parseIdentity(evaluated("""{"l":false,"v":"x","d":null,"s":0}"""))?.loggedIn).isFalse()
        assertThat(LoginCapture.parseIdentity("null")).isNull()
        assertThat(LoginCapture.parseIdentity("\"not json\"")).isNull()
        assertThat(LoginCapture.parseIdentity(null)).isNull()
    }

    @Test
    fun `only https pages open, and only youtube pages are captured`() {
        assertThat(LoginCapture.mayOpen("https", "accounts.google.com")).isTrue()
        assertThat(LoginCapture.mayOpen("https", "sso.example.com")).isTrue()
        assertThat(LoginCapture.mayOpen("http", "accounts.google.com")).isFalse()
        assertThat(LoginCapture.mayOpen("intent", "x")).isFalse()
        assertThat(LoginCapture.isYouTubePage("www.youtube.com")).isTrue()
        assertThat(LoginCapture.isYouTubePage("accounts.youtube.com")).isFalse()
        assertThat(LoginCapture.isYouTubePage("music.youtube.com")).isFalse()
    }
}
