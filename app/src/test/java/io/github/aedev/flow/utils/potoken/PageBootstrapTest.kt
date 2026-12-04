package io.github.aedev.flow.utils.potoken

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

/** The home page is synthetic: the shape of its `ytcfg.set` and `window.ytAtN` calls, with made-up values. */
class PageBootstrapTest {
    @Test
    fun `reads the challenge, visitor, version and event id`() {
        val boot = PageBootstrap.parse(page())

        assertThat(boot.program).isEqualTo("prog")
        assertThat(boot.globalName).isEqualTo("gn")
        assertThat(boot.interpreterUrl).isEqualTo("https://www.google.com/js/bg/abc.js")
        assertThat(boot.interpreterJavascript).isNull()
        assertThat(boot.visitorData).isEqualTo("CgtWaXNpdG9y=")
        assertThat(boot.clientVersion).isEqualTo("2.20261201.00.00")
        assertThat(boot.eventId).isEqualTo("evt-2")
    }

    @Test
    fun `content flag binds the token to the video`() {
        assertThat(PageBootstrap.parse(page(flags = "a=1&html5_generate_content_po_token=true")).binding)
            .isEqualTo(PageBootstrap.Binding.CONTENT)
    }

    @Test
    fun `session flag binds the token to the visitor`() {
        assertThat(PageBootstrap.parse(page(flags = "html5_generate_session_po_token=true")).binding)
            .isEqualTo(PageBootstrap.Binding.SESSION)
    }

    @Test
    fun `flags asking for neither bind nothing`() {
        assertThat(PageBootstrap.parse(page(flags = "a=1")).binding).isEqualTo(PageBootstrap.Binding.NONE)
    }

    @Test
    fun `an inline interpreter is read instead of a url`() {
        val challenge =
            """{\x22bgChallenge\x22:{\x22program\x22:\x22p\x22,\x22globalName\x22:\x22g\x22,""" +
                """\x22interpreterJavascript\x22:{\x22privateDoNotAccessOrElseSafeScriptWrappedValue\x22:\x22var a=1;\x22}}}"""

        val boot = PageBootstrap.parse(page(challenge = challenge))

        assertThat(boot.interpreterJavascript).isEqualTo("var a=1;")
        assertThat(boot.interpreterUrl).isNull()
    }

    @Test
    fun `the challenge json carries the interpreter in the wrapper BotGuard reads`() {
        val json = PageBootstrap.parse(page()).challengeJson("var b;")

        assertThat(json).contains("\"privateDoNotAccessOrElseSafeScriptWrappedValue\":\"var b;\"")
        assertThat(json).contains("\"program\":\"prog\"")
    }

    @Test
    fun `a page without the challenge is refused`() {
        assertThrows(IllegalStateException::class.java) { PageBootstrap.parse("<html>ytcfg.set({\"EVENT_ID\":\"x\"})</html>") }
    }

    @Test
    fun `the mobile page is read with its own client and watch config`() {
        val boot =
            PageBootstrap.parse(
                page(
                    clientName = "MWEB",
                    watchConfig = "WEB_PLAYER_CONTEXT_CONFIG_ID_MWEB_WATCH",
                    flags = "html5_generate_session_po_token=true",
                ),
                clientName = "MWEB",
                watchConfigId = "WEB_PLAYER_CONTEXT_CONFIG_ID_MWEB_WATCH",
            )

        assertThat(boot.binding).isEqualTo(PageBootstrap.Binding.SESSION)
        assertThat(boot.program).isEqualTo("prog")
    }

    @Test
    fun `a page served for another client is refused`() {
        assertThrows(IllegalArgumentException::class.java) { PageBootstrap.parse(page(clientName = "MWEB")) }
    }

    private fun page(
        flags: String = "html5_generate_content_po_token=true",
        clientName: String = "WEB",
        watchConfig: String = "WEB_PLAYER_CONTEXT_CONFIG_ID_KEVLAR_WATCH",
        challenge: String =
            """{\x22bgChallenge\x22:{\x22program\x22:\x22prog\x22,\x22globalName\x22:\x22gn\x22,""" +
                """\x22interpreterUrl\x22:{\x22privateDoNotAccessOrElseTrustedResourceUrlWrappedValue\x22:\x22//www.google.com/js/bg/abc.js\x22}}}""",
    ): String =
        """
        <html><script>ytcfg.set({"EVENT_ID":"evt-1"});</script>
        <script>ytcfg.set({"EVENT_ID":"evt-2","VISITOR_DATA":"CgtWaXNpdG9y%3D",
          "INNERTUBE_CONTEXT":{"client":{"clientName":"$clientName","clientVersion":"2.20261201.00.00"}},
          "WEB_PLAYER_CONTEXT_CONFIGS":{"$watchConfig":{"serializedExperimentFlags":"$flags"}}});</script>
        <script>window.ytAtN({'R': '$challenge', 'S': 1});</script></html>
        """.trimIndent()
}
