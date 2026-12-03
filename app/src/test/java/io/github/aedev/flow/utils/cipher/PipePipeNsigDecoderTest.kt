package io.github.aedev.flow.utils.cipher

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class PipePipeNsigDecoderTest {
    private val streamUrl =
        "https://rr3---sn-abc.googlevideo.com/videoplayback?expire=1754600000&ei=xyz" +
            "&n=Q7dK2mLpR9vTs&itag=137&mime=video%2Fmp4&ratebypass=yes"

    @Test
    fun `reads the n parameter out of a stream url`() {
        assertThat(PipePipeNsigDecoder.rawN(streamUrl)).isEqualTo("Q7dK2mLpR9vTs")
    }

    @Test
    fun `a url with no n parameter reports none`() {
        val noThrottleParam = "https://rr3---sn-abc.googlevideo.com/videoplayback?itag=140&mime=audio%2Fmp4"

        assertThat(PipePipeNsigDecoder.rawN(noThrottleParam)).isNull()
    }

    @Test
    fun `percent-encoded n parameters are decoded`() {
        val encoded = "https://host/videoplayback?n=a%2Bb%3Dc&itag=137"

        assertThat(PipePipeNsigDecoder.rawN(encoded)).isEqualTo("a+b=c")
    }

    @Test
    fun `replacing n leaves every other query parameter untouched`() {
        val replaced = PipePipeNsigDecoder.replaceNParam(streamUrl, "DECODED")

        assertThat(replaced).isEqualTo(
            "https://rr3---sn-abc.googlevideo.com/videoplayback?expire=1754600000&ei=xyz" +
                "&n=DECODED&itag=137&mime=video%2Fmp4&ratebypass=yes",
        )
    }

    @Test
    fun `a replacement n is re-encoded so the query stays parseable`() {
        val replaced = PipePipeNsigDecoder.replaceNParam("https://host/videoplayback?n=old&itag=137", "a+b=c")

        assertThat(replaced).isEqualTo("https://host/videoplayback?n=a%2Bb%3Dc&itag=137")
    }

    @Test
    fun `replacement survives n being the first parameter`() {
        val replaced = PipePipeNsigDecoder.replaceNParam("https://host/videoplayback?n=old&itag=137", "new")

        assertThat(replaced).isEqualTo("https://host/videoplayback?n=new&itag=137")
    }

    @Test
    fun `signatures are solved for the player the request names, in one batch`() {
        val url = PipePipeNsigDecoder.signatureRequestUrl("5203c085", listOf("AOq0=", "BPr1/x"))

        assertThat(url).isEqualTo("https://api.pipepipe.dev/decoder/decode?player=5203c085&sig=AOq0%3D,BPr1%2Fx")
    }

    @Test
    fun `a round trip through read and replace is stable`() {
        val replaced = PipePipeNsigDecoder.replaceNParam(streamUrl, "NEWVALUE")

        assertThat(PipePipeNsigDecoder.rawN(replaced)).isEqualTo("NEWVALUE")
    }

    @Test
    fun `latest-player failures are named by status, timeout or exception`() {
        assertThat(PipePipeNsigDecoder.describeFailure(PipePipeNsigDecoder.HttpStatusException(503))).isEqualTo("HTTP 503")
        assertThat(PipePipeNsigDecoder.describeFailure(SocketTimeoutException("read timed out"))).isEqualTo("timeout")
        assertThat(PipePipeNsigDecoder.describeFailure(UnknownHostException("api.pipepipe.dev"))).isEqualTo("UnknownHostException")
        assertThat(PipePipeNsigDecoder.describeFailure(IOException("reset"))).isEqualTo("IOException")
    }

    @Test
    fun `a fresh cached player is reused`() {
        assertThat(usable(sts = 20787, requireTimestamp = true)).isTrue()
    }

    @Test
    fun `a cached player without a timestamp is refetched for a caller that needs one`() {
        assertThat(usable(sts = null, requireTimestamp = true)).isFalse()
    }

    @Test
    fun `a cached player without a timestamp still serves n and signature decoding`() {
        assertThat(usable(sts = null, requireTimestamp = false)).isTrue()
    }

    @Test
    fun `an expired or missing player is refetched`() {
        assertThat(usable(sts = 20787, requireTimestamp = false, expiryMs = NOW_MS)).isFalse()
        assertThat(usable(sts = 20787, requireTimestamp = false, id = null)).isFalse()
    }

    private fun usable(
        sts: Int?,
        requireTimestamp: Boolean,
        id: String? = "21c1f4b5",
        expiryMs: Long = NOW_MS + 1,
    ) = PipePipeNsigDecoder.cachedPlayerUsable(id, expiryMs, sts, NOW_MS, requireTimestamp)

    private companion object {
        const val NOW_MS = 1_800_000_000_000L
    }
}
