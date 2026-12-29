package io.github.aedev.flow.innertube

import com.google.common.truth.Truth.assertThat
import com.sun.net.httpserver.HttpServer
import io.github.aedev.flow.innertube.models.YouTubeClient
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress
import java.util.Collections

/** The player request stays anonymous unless the age-gate retry asks for the account, even with a signer installed. */
class PlayerSigningTest {
    private class Received(
        val authorization: String?,
        val visitorId: String?,
        val body: String,
    )

    private lateinit var server: HttpServer
    private val received = Collections.synchronizedList(mutableListOf<Received>())
    private val calls = Collections.synchronizedList(mutableListOf<SignableCall>())

    private val signer =
        object : RequestSigner {
            override fun sign(call: SignableCall): RequestCredentials {
                calls += call
                return RequestCredentials(
                    mapOf("Authorization" to "SAPISIDHASH x", "X-Goog-Visitor-Id" to "accountVisitor"),
                    "accountVisitor",
                    1L,
                )
            }

            override fun hasAccount() = true

            override fun onResponse(
                credentials: RequestCredentials,
                status: Int,
                setCookies: List<String>,
            ) = Unit
        }

    @Before
    fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            received +=
                Received(
                    exchange.requestHeaders.getFirst("Authorization"),
                    exchange.requestHeaders.getFirst("X-Goog-Visitor-Id"),
                    exchange.requestBody.readBytes().decodeToString(),
                )
            exchange.sendResponseHeaders(200, 0)
            exchange.close()
        }
        server.start()
    }

    @After
    fun stop() {
        server.stop(0)
    }

    private fun innerTube() =
        InnerTube().apply {
            visitorData = "anonymousVisitor"
            requestSigner = signer
        }

    @Test
    fun `a normal player request never asks the signer and carries no account`() {
        val url = "http://127.0.0.1:${server.address.port}/"

        runBlocking {
            innerTube().player(YouTubeClient.WEB, "id", null, null, apiUrl = url)
            innerTube().player(YouTubeClient.TV_TIZEN, "id", null, 20_000, apiUrl = url)
        }

        assertThat(calls).isEmpty()
        assertThat(received.map { it.authorization }).containsExactly(null, null)
        assertThat(received.map { it.visitorId }).containsExactly("anonymousVisitor", "anonymousVisitor")
        assertThat(received.none { "accountVisitor" in it.body }).isTrue()
    }

    @Test
    fun `the age-gate retry asks as the account with its visitor`() {
        val url = "http://127.0.0.1:${server.address.port}/"

        runBlocking { innerTube().player(YouTubeClient.TV_TIZEN, "id", null, 20_000, apiUrl = url, ageGate = true) }

        assertThat(calls.single().ageGate).isTrue()
        assertThat(calls.single().endpoint).isEqualTo("player")
        assertThat(received.single().authorization).isEqualTo("SAPISIDHASH x")
        assertThat(received.single().visitorId).isEqualTo("accountVisitor")
        assertThat(received.single().body).contains("accountVisitor")
        assertThat(received.single().body).doesNotContain("anonymousVisitor")
    }
}
