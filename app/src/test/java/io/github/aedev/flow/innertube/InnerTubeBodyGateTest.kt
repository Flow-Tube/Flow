package io.github.aedev.flow.innertube

import com.google.common.truth.Truth.assertThat
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondOk
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.writeStringUtf8
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class InnerTubeBodyGateTest {
    /** Ktor's mock engine on the test scheduler: a handler's delay stands for time on the wire. */
    private fun TestScope.client() =
        HttpClient(
            MockEngine(
                MockEngineConfig().apply {
                    dispatcher = StandardTestDispatcher(testScheduler)
                    addHandler { request ->
                        when (request.url.encodedPath) {
                            "/slow" -> {
                                delay(30_000)
                                respondOk("""{"page":"slow"}""")
                            }

                            "/trickle" -> {
                                val body = ByteChannel()
                                launch {
                                    body.writeStringUtf8("""{"page":""")
                                    delay(5_000)
                                    body.writeStringUtf8(""""trickle"}""")
                                    body.flushAndClose()
                                }
                                respond(body, HttpStatusCode.OK)
                            }

                            else -> {
                                respondOk("""{"page":"fast"}""")
                            }
                        }
                    }
                },
            ),
        )

    private suspend fun InnerTubeBodyGate.peakOf(requests: Int): Int {
        var running = 0
        var peak = 0
        coroutineScope {
            (1..requests)
                .map {
                    async {
                        withPermit {
                            running++
                            peak = maxOf(peak, running)
                            delay(100)
                            running--
                        }
                    }
                }.awaitAll()
        }
        return peak
    }

    @Test
    fun `never more bodies in flight than permits`() =
        runTest {
            val gate = InnerTubeBodyGate(permits = 2)

            assertThat(gate.peakOf(requests = 10)).isEqualTo(2)
            assertThat(gate.inFlight).isEqualTo(0)
        }

    @Test
    fun `a full tier runs four at once`() =
        runTest {
            assertThat(InnerTubeBodyGate().peakOf(requests = 12)).isEqualTo(InnerTubeBodyGate.PERMITS)
        }

    @Test
    fun `inFlight counts the blocks holding a permit`() =
        runTest {
            val gate = InnerTubeBodyGate(permits = 2)
            val release = CompletableDeferred<Unit>()
            val jobs = List(3) { launch { gate.withPermit { release.await() } } }
            runCurrent()

            assertThat(gate.inFlight).isEqualTo(2)
            release.complete(Unit)
            jobs.forEach { it.join() }
            assertThat(gate.inFlight).isEqualTo(0)
        }

    @Test
    fun `cancelling a holder releases its permit`() =
        runTest {
            val gate = InnerTubeBodyGate(permits = 1)
            val holder = launch { gate.withPermit { awaitCancellation() } }
            runCurrent()
            val waiter = async { gate.withPermit { "parsed" } }
            runCurrent()
            assertThat(waiter.isCompleted).isFalse()

            holder.cancel()
            advanceUntilIdle()

            assertThat(waiter.await()).isEqualTo("parsed")
            assertThat(gate.inFlight).isEqualTo(0)
        }

    @Test
    fun `cancelling a waiter takes no permit`() =
        runTest {
            val gate = InnerTubeBodyGate(permits = 1)
            val release = CompletableDeferred<Unit>()
            val holder = launch { gate.withPermit { release.await() } }
            runCurrent()
            val waiter = launch { gate.withPermit { error("never runs") } }
            runCurrent()

            waiter.cancel()
            release.complete(Unit)
            holder.join()

            assertThat(gate.peakOf(requests = 3)).isEqualTo(1)
        }

    @Test
    fun `a failed parse releases its permit`() =
        runTest {
            val gate = InnerTubeBodyGate(permits = 1)

            val failure = runCatching { gate.withPermit { error("bad body") } }

            assertThat(failure.isFailure).isTrue()
            assertThat(gate.inFlight).isEqualTo(0)
            assertThat(gate.withPermit { 7 }).isEqualTo(7)
        }

    @Test
    fun `a new limit applies to later requests`() =
        runTest {
            val gate = InnerTubeBodyGate()

            gate.limit(InnerTubeBodyGate.permitsFor(isSmallHeap = true))

            assertThat(gate.peakOf(requests = 8)).isEqualTo(InnerTubeBodyGate.SMALL_HEAP_PERMITS)
        }

    @Test
    fun `a request still on the wire holds no permit`() =
        runTest {
            val gate = InnerTubeBodyGate(permits = 1)
            val client = client()
            val slow = async { client.get("https://www.youtube.com/slow").parsedJson(gate) }
            advanceTimeBy(1_000)

            assertThat(gate.inFlight).isEqualTo(0)
            val fast = client.get("https://www.youtube.com/fast").parsedJson(gate)

            assertThat(fast.jsonObject["page"].toString()).isEqualTo("\"fast\"")
            assertThat(slow.isCompleted).isFalse()
            assertThat(slow.await().jsonObject["page"].toString()).isEqualTo("\"slow\"")
        }

    @Test
    fun `a response comes back with its body already read off the wire`() =
        runTest {
            val gate = InnerTubeBodyGate(permits = 1)

            val response = client().get("https://www.youtube.com/trickle")

            assertThat(currentTime).isAtLeast(5_000)
            assertThat(response.parsedBody<String>(gate)).isEqualTo("""{"page":"trickle"}""")
            assertThat(gate.inFlight).isEqualTo(0)
        }

    @Test
    fun `small heaps get two permits and others four`() {
        assertThat(InnerTubeBodyGate.permitsFor(isSmallHeap = true)).isEqualTo(2)
        assertThat(InnerTubeBodyGate.permitsFor(isSmallHeap = false)).isEqualTo(4)
    }
}
