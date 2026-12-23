package io.github.aedev.flow.player.datasource

import android.net.Uri
import android.util.Log
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class ServerFallbackDataSourceTest {
    private val firstServer =
        "https://rr3---sn-gwpa-itqed.googlevideo.com/videoplayback?id=o-A&itag=137&mn=sn-gwpa-itqed%2Csn-gwpa-qxae&sig=abc"
    private val secondServer = firstServer.replace("rr3---sn-gwpa-itqed.", "rr3---sn-gwpa-qxae.")
    private var now = 1_000L
    private val state = ServerFallbackDataSource.State(StreamHostFallback(clock = { now }), clock = { now })
    private val opened = mutableListOf<String>()
    private val failures = mutableMapOf<String, IOException>()
    private val upstream =
        mockk<DataSource>(relaxed = true) {
            every { open(any()) } answers {
                val spec = firstArg<DataSpec>()
                val url = spec.uri.toString()
                opened += url
                failures[url]?.let { throw openFailure(it, spec) }
                BYTES
            }
        }
    private val source = ServerFallbackDataSource(upstream, state)

    @Before
    fun setUp() {
        mockkStatic(Uri::class, Log::class)
        every { Log.w(any(), any<String>()) } returns 0
        every { Uri.parse(any()) } answers { uri(firstArg()) }
    }

    @After
    fun tearDown() = unmockkAll()

    private fun uri(url: String) = mockk<Uri>(relaxed = true) { every { this@mockk.toString() } returns url }

    private fun spec(url: String = firstServer) = DataSpec.Builder().setUri(uri(url)).build()

    private fun openFailure(
        cause: IOException,
        spec: DataSpec,
    ) = HttpDataSource.HttpDataSourceException(
        IOException(cause),
        spec,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        HttpDataSource.HttpDataSourceException.TYPE_OPEN,
    )

    private fun openFails(url: String = firstServer) {
        assertThrows(HttpDataSource.HttpDataSourceException::class.java) { source.open(spec(url)) }
    }

    @Test
    fun `a server that never answers hands the stream to the next one`() {
        failures[firstServer] = SocketTimeoutException()

        assertThat(source.open(spec())).isEqualTo(BYTES)

        assertThat(opened).containsExactly(firstServer, secondServer).inOrder()
    }

    @Test
    fun `later requests go straight to the server that answered`() {
        failures[firstServer] = SocketTimeoutException()
        source.open(spec())
        opened.clear()

        source.open(spec())

        assertThat(opened).containsExactly(secondServer)
    }

    @Test
    fun `right after every server timed out a new stream fails without waiting again`() {
        failures[firstServer] = SocketTimeoutException()
        failures[secondServer] = SocketTimeoutException()
        openFails()
        opened.clear()
        now += 3_000L

        openFails()
        assertThat(opened).isEmpty()

        now += 1_000L
        openFails()
        assertThat(opened).isNotEmpty()
    }

    @Test
    fun `a timeout hidden behind a second address with no route counts too`() {
        val noRoute = ConnectException().apply { addSuppressed(SocketTimeoutException()) }
        failures[firstServer] = noRoute
        failures[secondServer] = noRoute
        openFails()
        opened.clear()

        openFails()

        assertThat(opened).isEmpty()
    }

    @Test
    fun `a stream that already played keeps its retries`() {
        source.open(spec())
        failures[firstServer] = SocketTimeoutException()
        failures[secondServer] = SocketTimeoutException()
        openFails()
        opened.clear()

        openFails()

        assertThat(opened).isNotEmpty()
    }

    @Test
    fun `a connection refused at once keeps its retries`() {
        failures[firstServer] = ConnectException()
        failures[secondServer] = ConnectException()
        openFails()
        opened.clear()

        openFails()

        assertThat(opened).isNotEmpty()
    }

    @Test
    fun `no host name means no network, so no other server is tried`() {
        failures[firstServer] = UnknownHostException()

        openFails()

        assertThat(opened).containsExactly(firstServer)
    }

    private companion object {
        const val BYTES = 2_048L
    }
}
