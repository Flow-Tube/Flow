package io.github.aedev.flow.data.update

import com.google.common.truth.Truth.assertThat
import com.sun.net.httpserver.HttpServer
import okhttp3.Cache
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.InetSocketAddress
import java.util.Collections

/**
 * The update check used to bypass the HTTP cache, so every check downloaded the whole release JSON.
 * It still has to ask the server every single time; these pin that it does, and that an unchanged
 * release now costs a 304 instead of the body.
 */
class ReleaseRequestTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var server: HttpServer
    private val validators = Collections.synchronizedList(mutableListOf<String?>())
    private val bodiesSent = Collections.synchronizedList(mutableListOf<String>())

    @Volatile private var release = "v1"

    @Volatile private var sendsEtag = true

    @Volatile private var status = 200

    private val url get() = "http://127.0.0.1:${server.address.port}/releases/latest"

    @Before
    fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val validator = exchange.requestHeaders.getFirst("If-None-Match")
            validators += validator
            val etag = "\"$release\""
            when {
                status != 200 -> {
                    exchange.sendResponseHeaders(status, -1)
                }

                sendsEtag && validator == etag -> {
                    exchange.responseHeaders.add("ETag", etag)
                    exchange.sendResponseHeaders(304, -1)
                }

                else -> {
                    val body = """{"tag_name":"$release"}"""
                    bodiesSent += body
                    if (sendsEtag) exchange.responseHeaders.add("ETag", etag)
                    // GitHub lets a release be reused for a minute; the check must not take that offer.
                    exchange.responseHeaders.add("Cache-Control", "public, max-age=60")
                    val bytes = body.toByteArray()
                    exchange.sendResponseHeaders(200, bytes.size.toLong())
                    exchange.responseBody.use { it.write(bytes) }
                }
            }
            exchange.close()
        }
        server.start()
    }

    @After
    fun stop() {
        server.stop(0)
    }

    private fun client(cached: Boolean = true): OkHttpClient =
        OkHttpClient
            .Builder()
            .apply { if (cached) cache(Cache(folder.newFolder(), 1_000_000L)) }
            .build()

    private fun OkHttpClient.check(): Pair<Int, String> = newCall(releaseRequest(url)).execute().use { it.code to it.body.string() }

    @Test
    fun `it asks for GitHub's release JSON`() {
        assertThat(releaseRequest(url).header("Accept")).isEqualTo("application/vnd.github+json")
    }

    @Test
    fun `every check reaches the server, even inside the minute the server allows reuse`() {
        val client = client()

        repeat(3) { client.check() }

        assertThat(validators).hasSize(3)
    }

    @Test
    fun `an unchanged release is confirmed, not downloaded again`() {
        val client = client()

        val first = client.check()
        val second = client.check()

        assertThat(validators).containsExactly(null, "\"v1\"").inOrder()
        assertThat(bodiesSent).hasSize(1)
        assertThat(second).isEqualTo(first)
        assertThat(second.second).isEqualTo("""{"tag_name":"v1"}""")
    }

    @Test
    fun `a new release is seen on the very next check`() {
        val client = client()
        client.check()

        release = "v2"

        assertThat(client.check()).isEqualTo(200 to """{"tag_name":"v2"}""")
        assertThat(client.check().second).isEqualTo("""{"tag_name":"v2"}""")
        assertThat(bodiesSent).hasSize(2)
    }

    @Test
    fun `a server with nothing to compare against sends the release each time, as before`() {
        sendsEtag = false
        val client = client()

        client.check()
        release = "v2"

        assertThat(client.check().second).isEqualTo("""{"tag_name":"v2"}""")
        assertThat(validators).containsExactly(null, null)
    }

    @Test
    fun `a failing server is reported as failing, never papered over with the stored copy`() {
        val client = client()
        client.check()

        status = 503

        assertThat(client.check().first).isEqualTo(503)
    }

    @Test
    fun `a client with no cache still gets the release`() {
        val client = client(cached = false)

        assertThat(client.check().second).isEqualTo("""{"tag_name":"v1"}""")
        assertThat(client.check().second).isEqualTo("""{"tag_name":"v1"}""")
        assertThat(validators).containsExactly(null, null)
    }
}
