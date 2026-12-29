package io.github.aedev.flow.player.stream

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.account.AccountAnswer
import io.github.aedev.flow.data.account.AccountAudio
import io.github.aedev.flow.innertube.models.response.PlayerResponse.StreamingData.Format
import io.github.aedev.flow.player.stream.InnerTubeVideoStreamExtractor.VideoExtractionResult
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class AccountStreamLaneTest {
    private var nowMs = 1_000_000L
    private var asked = 0
    private var lastDoubted = false
    private var signIn: Any? = "a"
    private var answer: suspend () -> AccountAnswer = { AccountAnswer.Streams(better) }

    private val account =
        object : AccountAudio {
            override fun isReady() = signIn != null

            override fun session() = signIn

            override suspend fun streams(
                videoId: String,
                doubted: Boolean,
            ): AccountAnswer {
                asked++
                lastDoubted = doubted
                return answer()
            }

            override val wantsFreshSongs = flowOf(false)

            override suspend fun onSongsRefreshed() = Unit
        }

    private val better = result("signed")
    private val normal = result("anonymous")

    private fun result(ei: String): VideoExtractionResult {
        val format = mockk<Format> { every { url } returns url(ei) }
        return mockk {
            every { audioFormats } returns listOf(format)
            every { videoFormats } returns emptyList()
        }
    }

    private fun url(
        ei: String,
        expire: Long = 9_999_999L,
    ) = "https://r1.googlevideo.com/videoplayback?expire=$expire&ei=$ei&c=WEB_REMIX&itag=141"

    private fun TestScope.lane(source: AccountAudio? = account) = AccountStreamLane(backgroundScope) { nowMs }.also { it.source = source }

    private fun waited() = CompletableDeferred(Unit)

    @Test
    fun `without an account only today's streams are asked for`() =
        runTest {
            assertThat(lane(source = null).resolve("v", waited()) { normal }).isSameInstanceAs(normal)
            signIn = null
            assertThat(lane().resolve("v", waited()) { normal }).isSameInstanceAs(normal)
            assertThat(asked).isEqualTo(0)
        }

    @Test
    fun `a waited-for song takes the account's streams when they come within the grace`() =
        runTest {
            answer = {
                delay(1_000)
                AccountAnswer.Streams(better)
            }
            val lane = lane()
            val streams =
                lane.resolve("v", waited()) {
                    delay(400)
                    normal
                }

            assertThat(streams).isSameInstanceAs(better)
            assertThat(currentTime).isEqualTo(1_000)
        }

    @Test
    fun `a slow account does not hold a waited-for song past the grace`() =
        runTest {
            answer = { awaitCancellation() }
            val streams =
                lane().resolve("v", waited()) {
                    delay(400)
                    normal
                }

            assertThat(streams).isSameInstanceAs(normal)
            assertThat(currentTime).isEqualTo(400 + AccountStreamLane.GRACE_MS)
        }

    @Test
    fun `an account with nothing better adds no wait`() =
        runTest {
            answer = { AccountAnswer.NothingBetter }
            val streams =
                lane().resolve("v", waited()) {
                    delay(400)
                    normal
                }

            assertThat(streams).isSameInstanceAs(normal)
            assertThat(currentTime).isEqualTo(400)
        }

    @Test
    fun `a song warmed ahead asks the account alone, until somebody waits for it`() =
        runTest {
            var today = 0
            val alone =
                lane().resolve("v", CompletableDeferred()) {
                    today++
                    normal
                }
            assertThat(alone).isSameInstanceAs(better)
            assertThat(today).isEqualTo(0)

            answer = { awaitCancellation() }
            val hurry = CompletableDeferred<Unit>()
            backgroundScope.launchAfter(300) { hurry.complete(Unit) }
            assertThat(lane().resolve("v", hurry) { normal }).isSameInstanceAs(normal)
            assertThat(currentTime).isEqualTo(300 + AccountStreamLane.GRACE_MS)
        }

    @Test
    fun `the account still plays a song today's path fails on, and its failure is told otherwise`() =
        runTest {
            answer = {
                delay(3_000)
                AccountAnswer.Streams(better)
            }
            assertThat(lane().resolve("v", waited()) { throw IOException("x") }).isSameInstanceAs(better)

            answer = { AccountAnswer.NothingBetter }
            val failure = runCatching { lane().resolve("v", waited()) { throw IOException("x") } }.exceptionOrNull()
            assertThat(failure).isInstanceOf(IOException::class.java)
        }

    @Test
    fun `a url is the account's only under the sign-in that got it`() =
        runTest {
            val lane = lane()
            lane.ask("v")

            assertThat(lane.owns(url("signed"))).isTrue()
            assertThat(lane.isUsable(url("signed"))).isTrue()
            assertThat(lane.owns(url("anonymous"))).isFalse()

            signIn = "b"
            assertThat(lane.isUsable(url("signed"))).isFalse()
            assertThat(lane.isUsable(url("anonymous"))).isTrue()
            signIn = null
            assertThat(lane.isUsable(url("signed"))).isFalse()
        }

    @Test
    fun `an answer that arrives after the sign-in changed is not used`() =
        runTest {
            answer = {
                signIn = "b"
                AccountAnswer.Streams(better)
            }
            assertThat(lane().ask("v")).isNull()
        }

    @Test
    fun `a song refused twice rests the lane, once does not`() =
        runTest {
            val lane = lane()
            lane.ask("v")

            assertThat(lane.onRefused(url("signed"))).isTrue()
            assertThat(lane.isReady()).isTrue()
            assertThat(lastDoubted).isFalse()
            lane.ask("v")
            assertThat(lastDoubted).isTrue()
            lane.onRefused(url("signed"))
            assertThat(lane.isReady()).isFalse()
            assertThat(lane.ask("v")).isNull()

            nowMs += AccountStreamLane.REFUSED_REST_MS
            assertThat(lane.isReady()).isTrue()
        }

    @Test
    fun `an expired url is no refusal and another path's refusal is not this lane's`() =
        runTest {
            val lane = lane()
            lane.ask("v")
            repeat(3) { lane.onRefused(url("signed", expire = 1)) }

            assertThat(lane.isReady()).isTrue()
            assertThat(lane.onRefused(url("anonymous"))).isFalse()
        }

    @Test
    fun `two failures in a row rest the lane, longer when the host refused`() =
        runTest {
            val lane = lane()
            answer = { AccountAnswer.Failed(refused = false) }
            lane.ask("a")
            answer = { AccountAnswer.NothingBetter }
            lane.ask("b")
            answer = { AccountAnswer.Failed(refused = false) }
            lane.ask("c")
            assertThat(lane.isReady()).isTrue()
            lane.ask("d")
            assertThat(lane.isReady()).isFalse()
            nowMs += AccountStreamLane.UNREACHABLE_REST_MS
            assertThat(lane.isReady()).isTrue()

            answer = { AccountAnswer.Failed(refused = true) }
            lane.ask("e")
            lane.ask("f")
            nowMs += AccountStreamLane.UNREACHABLE_REST_MS
            assertThat(lane.isReady()).isFalse()
        }

    @Test
    fun `the account's refusals leave the shared tracker alone`() =
        runTest {
            try {
                ClientGateTracker.clear()
                AccountStreams.source = account
                AccountStreams.ask("v")
                val refused = url("signed", expire = System.currentTimeMillis() / 1000 + 20_000)

                ClientGateTracker.reportDenied(refused)
                assertThat(ClientGateTracker.gatedClients()).isEmpty()

                ClientGateTracker.reportDenied(refused.replace("ei=signed", "ei=other"))
                assertThat(ClientGateTracker.gatedClients()).containsExactly("WEB_REMIX")
            } finally {
                AccountStreams.source = null
                ClientGateTracker.clear()
            }
        }

    private fun CoroutineScope.launchAfter(
        ms: Long,
        block: () -> Unit,
    ) = launch {
        delay(ms)
        block()
    }
}
