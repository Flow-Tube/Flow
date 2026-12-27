package io.github.aedev.flow.data.repository

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.DeArrowContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class DeArrowRepositoryTest {
    private val requests = AtomicInteger()
    private var nowMs = 1_000L
    private var askedVideoId: String? = null

    private fun repository(
        gate: CountDownLatch? = null,
        answer: () -> Pair<Int, String>,
    ): DeArrowRepository {
        val client =
            OkHttpClient
                .Builder()
                .addInterceptor { chain ->
                    requests.incrementAndGet()
                    askedVideoId = chain.request().url.queryParameter("videoID")
                    gate?.await(5, TimeUnit.SECONDS)
                    val (code, body) = answer()
                    if (code < 0) throw IOException("offline")
                    Response
                        .Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(code)
                        .message("")
                        .body(body.toResponseBody("application/json".toMediaType()))
                        .build()
                }.build()
        return DeArrowRepository(client, Dispatchers.IO) { nowMs }
    }

    @Test
    fun `a 404 for no submissions is an answer with the random time`() =
        runBlocking {
            val deArrow = repository { 404 to """{"titles":[],"thumbnails":[],"casualVotes":[],"randomTime":0.4,"videoDuration":250.5}""" }

            val content = deArrow.branding("abc123def45")

            assertThat(content?.randomTime).isEqualTo(0.4)
            assertThat(content?.videoDuration).isEqualTo(250.5)
            assertThat(askedVideoId).isEqualTo("abc123def45")
        }

    @Test
    fun `a 404 is cached like any answer`() =
        runBlocking {
            val deArrow = repository { 404 to """{"titles":[],"thumbnails":[],"randomTime":0.4,"videoDuration":null}""" }

            repeat(3) { deArrow.branding("abc123def45") }

            assertThat(requests.get()).isEqualTo(1)
            assertThat(deArrow.cached("abc123def45")?.randomTime).isEqualTo(0.4)
        }

    @Test
    fun `cards asking at the same time share one request`() =
        runBlocking {
            val gate = CountDownLatch(1)
            val deArrow =
                repository(gate) {
                    200 to
                        """{"titles":[{"title":"t","votes":1,"locked":false,"original":false}],"thumbnails":[]}"""
                }

            val asks = (1..5).map { async(Dispatchers.IO) { deArrow.branding("abc123def45") } }
            Thread.sleep(200)
            gate.countDown()

            assertThat(asks.awaitAll().map { it?.titles?.single()?.title }).containsExactly("t", "t", "t", "t", "t")
            assertThat(requests.get()).isEqualTo(1)
        }

    @Test
    fun `a card flung away before the answer still gets it cached`() =
        runBlocking {
            val gate = CountDownLatch(1)
            val deArrow = repository(gate) { 404 to """{"titles":[],"thumbnails":[],"randomTime":0.4}""" }

            val card = launch(Dispatchers.IO) { deArrow.branding("abc123def45") }
            while (requests.get() == 0) Thread.sleep(5)
            card.cancelAndJoin()
            gate.countDown()
            while (!deArrow.isCached("abc123def45")) Thread.sleep(5)
            deArrow.branding("abc123def45")

            assertThat(requests.get()).isEqualTo(1)
        }

    @Test
    fun `a card that leaves while queued for a slot sends nothing`() =
        runBlocking {
            val gate = CountDownLatch(1)
            val deArrow = repository(gate) { 404 to """{"titles":[],"thumbnails":[],"randomTime":0.4}""" }

            val busy = (1..DeArrowRepository.MAX_PARALLEL).map { async(Dispatchers.IO) { deArrow.branding("busy${it}abcdefg") } }
            while (requests.get() < DeArrowRepository.MAX_PARALLEL) Thread.sleep(5)
            val queued = launch(Dispatchers.IO) { deArrow.branding("queued12345") }
            Thread.sleep(100)
            queued.cancelAndJoin()
            gate.countDown()
            busy.awaitAll()
            Thread.sleep(100)

            assertThat(requests.get()).isEqualTo(DeArrowRepository.MAX_PARALLEL)
            assertThat(deArrow.isCached("queued12345")).isFalse()
        }

    @Test
    fun `a network failure is asked again next time`() =
        runBlocking {
            val deArrow = repository { -1 to "" }

            assertThat(deArrow.branding("abc123def45")).isNull()
            assertThat(deArrow.branding("abc123def45")).isNull()
            assertThat(requests.get()).isEqualTo(2)
        }

    @Test
    fun `a server error is not cached`() =
        runBlocking {
            val deArrow = repository { 503 to "" }

            deArrow.branding("abc123def45")
            deArrow.branding("abc123def45")

            assertThat(requests.get()).isEqualTo(2)
        }

    @Test
    fun `an answer inside the ttl is not asked again`() =
        runBlocking {
            val deArrow = repository { 200 to titled("t") }

            deArrow.branding("abc123def45")
            nowMs += DeArrowRepository.TTL_MS - 60_000
            deArrow.branding("abc123def45")

            assertThat(deArrow.isStale("abc123def45")).isFalse()
            assertThat(requests.get()).isEqualTo(1)
        }

    @Test
    fun `a stale answer shows at once and is asked again once`() =
        runBlocking {
            var title = "old"
            val deArrow = repository { 200 to titled(title) }

            deArrow.branding("abc123def45")
            nowMs += DeArrowRepository.TTL_MS + 60_000
            title = "new"

            assertThat(titleOf(deArrow.cached("abc123def45"))).isEqualTo("old")
            assertThat(deArrow.isStale("abc123def45")).isTrue()
            assertThat(titleOf(deArrow.branding("abc123def45"))).isEqualTo("new")
            assertThat(deArrow.isStale("abc123def45")).isFalse()
            deArrow.branding("abc123def45")
            assertThat(requests.get()).isEqualTo(2)
        }

    @Test
    fun `a stale answer is kept when asking again fails`() =
        runBlocking {
            var offline = false
            val deArrow = repository { if (offline) -1 to "" else 200 to titled("old") }

            deArrow.branding("abc123def45")
            nowMs += DeArrowRepository.TTL_MS + 60_000
            offline = true

            assertThat(titleOf(deArrow.branding("abc123def45"))).isEqualTo("old")
            assertThat(titleOf(deArrow.cached("abc123def45"))).isEqualTo("old")
        }

    @Test
    fun `an answer is dropped after a day`() =
        runBlocking {
            val deArrow = repository { 200 to titled("t") }

            deArrow.branding("abc123def45")
            nowMs += DeArrowRepository.STALE_MS
            assertThat(deArrow.isCached("abc123def45")).isFalse()
            assertThat(deArrow.isStale("abc123def45")).isFalse()
            deArrow.branding("abc123def45")

            assertThat(requests.get()).isEqualTo(2)
        }

    private fun titleOf(content: DeArrowContent?) = content?.titles?.single()?.title

    private fun titled(title: String) = """{"titles":[{"title":"$title","votes":1,"locked":false,"original":false}],"thumbnails":[]}"""

    @Test
    fun `unknown fields are ignored and broken bodies parse to nothing`() {
        assertThat(DeArrowRepository.parse("""{"titles":[],"thumbnails":[],"extra":{"a":1}}""")).isNotNull()
        assertThat(DeArrowRepository.parse("<html>")).isNull()
    }
}
