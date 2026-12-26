package io.github.aedev.flow.network

import com.google.common.truth.Truth.assertThat
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Test
import java.io.DataInputStream
import java.io.OutputStream
import java.net.Authenticator
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * The JVM asks for a SOCKS5 proxy's sign-in as a SERVER request (#2651). These run real requests
 * through a SOCKS5 server on a loopback port, which only lets the configured user through.
 */
class SocksProxyAuthTest {
    @After
    fun reset() = AppProxyManager.update(AppProxyConfig())

    @Test
    fun `a live client signs in to a socks5 proxy`() {
        SocksServer().use { server ->
            AppProxyManager.update(server.config())

            val body = fetch(AppProxyManager.buildLive(OkHttpClient.Builder().timeouts()))

            assertThat(server.signIns).containsExactly("flow:s3cret")
            assertThat(body).isEqualTo("ok")
        }
    }

    @Test
    fun `a client rebuilt per proxy setting signs in too`() {
        SocksServer().use { server ->
            AppProxyManager.update(server.config())

            val body = fetch(ProxyAwareClient { timeouts() }.get())

            assertThat(server.signIns).containsExactly("flow:s3cret")
            assertThat(body).isEqualTo("ok")
        }
    }

    @Test
    fun `only the configured socks5 proxy gets the credentials`() {
        val config =
            AppProxyConfig(enabled = true, type = AppProxyType.SOCKS5, host = "proxy.test", port = 1080, username = "flow", password = "pw")

        assertThat(config.socksCredentialsFor("SOCKS5", "proxy.test", 1080)!!.userName).isEqualTo("flow")
        assertThat(config.socksCredentialsFor("SOCKS5", "PROXY.TEST", 1080)).isNotNull()
        assertThat(config.socksCredentialsFor("SOCKS5", "other.test", 1080)).isNull()
        assertThat(config.socksCredentialsFor("SOCKS5", "proxy.test", 1081)).isNull()
        assertThat(config.socksCredentialsFor("SOCKS5", "proxy.test", -1)).isNull()
        assertThat(config.socksCredentialsFor("http", "proxy.test", 1080)).isNull()
        assertThat(config.socksCredentialsFor(null, "proxy.test", 1080)).isNull()
        assertThat(config.copy(username = " ").socksCredentialsFor("SOCKS5", "proxy.test", 1080)).isNull()
        assertThat(config.copy(type = AppProxyType.HTTP).socksCredentialsFor("SOCKS5", "proxy.test", 1080)).isNull()
        assertThat(config.copy(enabled = false).socksCredentialsFor("SOCKS5", "proxy.test", 1080)).isNull()
    }

    @Test
    fun `turning the proxy off takes the sign-in away`() {
        AppProxyManager.update(
            AppProxyConfig(enabled = true, type = AppProxyType.SOCKS5, host = "127.0.0.1", port = 1080, username = "flow"),
        )
        assertThat(askForSocksSignIn(1080)).isNotNull()

        AppProxyManager.update(AppProxyConfig())

        assertThat(askForSocksSignIn(1080)).isNull()
    }

    private fun askForSocksSignIn(port: Int) =
        Authenticator.requestPasswordAuthentication("127.0.0.1", null, port, "SOCKS5", "SOCKS authentication", null)

    private fun OkHttpClient.Builder.timeouts() = connectTimeout(5, TimeUnit.SECONDS).readTimeout(5, TimeUnit.SECONDS)

    private fun fetch(client: OkHttpClient): String =
        client
            .newCall(Request.Builder().url("http://video.flow.test/").build())
            .execute()
            .use { it.body.string() }

    /** A SOCKS5 server that requires `flow`/`s3cret`, then answers one plain HTTP request itself. */
    private class SocksServer : AutoCloseable {
        private val socket = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val signIns: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf())

        private val worker =
            thread(isDaemon = true) {
                runCatching { socket.accept().use(::serve) }
            }

        fun config() =
            AppProxyConfig(
                enabled = true,
                type = AppProxyType.SOCKS5,
                host = "127.0.0.1",
                port = socket.localPort,
                username = "flow",
                password = "s3cret",
            )

        private fun serve(client: Socket) {
            client.soTimeout = 5_000
            val input = DataInputStream(client.getInputStream())
            val output = client.getOutputStream()
            check(input.read() == 5)
            input.readFully(ByteArray(input.read()))
            output.reply(5, 2)
            check(input.read() == 1)
            val user = String(ByteArray(input.read()).also(input::readFully))
            val pass = String(ByteArray(input.read()).also(input::readFully))
            signIns += "$user:$pass"
            if (user != "flow" || pass != "s3cret") {
                output.reply(1, 1)
                return
            }
            output.reply(1, 0)
            input.readFully(ByteArray(3))
            when (input.read()) {
                1 -> input.readFully(ByteArray(4 + 2))
                3 -> input.readFully(ByteArray(input.read() + 2))
                4 -> input.readFully(ByteArray(16 + 2))
            }
            output.reply(5, 0, 0, 1, 0, 0, 0, 0, 0, 0)
            val reader = client.getInputStream().bufferedReader()
            while (reader.readLine().orEmpty().isNotEmpty()) Unit
            output.write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nok".toByteArray())
            output.flush()
        }

        private fun OutputStream.reply(vararg bytes: Int) {
            write(ByteArray(bytes.size) { bytes[it].toByte() })
            flush()
        }

        override fun close() {
            socket.close()
            worker.join(1_000)
        }
    }
}
