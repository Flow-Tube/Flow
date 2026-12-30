package io.github.aedev.flow.player.stream.instance

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.VideoInstance
import io.github.aedev.flow.data.local.VideoInstanceKind
import io.github.aedev.flow.data.local.VideoInstanceUse
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class InstanceFallbackTest {
    private val instance = VideoInstance("https://inv.example.com", VideoInstanceKind.INVIDIOUS)
    private val asked = mutableListOf<String>()
    private var now = 0L
    private val fallback = InstanceFallback<String>(clockMs = { now })

    private suspend fun play(
        videoId: String = "a",
        instance: VideoInstance? = this.instance,
        hedged: Boolean = true,
        failure: YouTubeFailure = YouTubeFailure.NETWORK,
        fromInstance: suspend () -> String? = { "instance" },
        fromYouTube: suspend () -> String? = { null },
    ): String? {
        asked.clear()
        return fallback.resolve(
            videoId = videoId,
            instance = instance,
            hedged = hedged,
            failure = { failure },
            askInstance = {
                asked += "instance"
                fromInstance()
            },
            askYouTube = {
                asked += "youtube"
                fromYouTube()
            },
        )
    }

    @Test
    fun `without an instance only YouTube is asked`() =
        runTest {
            assertThat(play(instance = null)).isNull()
            assertThat(asked).containsExactly("youtube")
        }

    @Test
    fun `a video YouTube serves never reaches the instance`() =
        runTest {
            assertThat(play(fromYouTube = { "youtube" })).isEqualTo("youtube")
            assertThat(asked).containsExactly("youtube")
        }

    @Test
    fun `a refused network goes to the instance, and straight there for the next videos`() =
        runTest {
            assertThat(play()).isEqualTo("instance")
            assertThat(asked).containsExactly("youtube", "instance").inOrder()

            play("b")
            assertThat(asked).containsExactly("instance")

            now = InstanceFallback.PREFER_MS
            play("c", fromYouTube = { "youtube" })
            assertThat(asked).containsExactly("youtube")
        }

    @Test
    fun `one refused video does not send the next one to the instance`() =
        runTest {
            assertThat(play(failure = YouTubeFailure.VIDEO)).isEqualTo("instance")

            play("b", fromYouTube = { "youtube" })

            assertThat(asked).containsExactly("youtube")
        }

    @Test
    fun `a video that is gone is not asked for elsewhere`() =
        runTest {
            assertThat(play(failure = YouTubeFailure.FINAL)).isNull()
            assertThat(asked).containsExactly("youtube")
        }

    @Test
    fun `an instance that fails hands back to YouTube`() =
        runTest {
            play()

            assertThat(play("b", fromInstance = { null }, fromYouTube = { "youtube" })).isEqualTo("youtube")
            assertThat(asked).containsExactly("instance", "youtube").inOrder()

            play("c", fromYouTube = { "youtube" })
            assertThat(asked).containsExactly("youtube")
        }

    @Test
    fun `always first asks the instance before YouTube`() =
        runTest {
            val first = instance.copy(use = VideoInstanceUse.FIRST)

            assertThat(play(instance = first, fromYouTube = { "youtube" })).isEqualTo("instance")
            assertThat(asked).containsExactly("instance")
        }

    @Test
    fun `a silent YouTube is given eight seconds`() =
        runTest {
            assertThat(play(fromYouTube = { awaitCancellation() })).isEqualTo("instance")
            assertThat(waited()).isEqualTo(InstanceFallback.HEDGE_MS)
        }

    @Test
    fun `a network that stays silent stops costing the wait`() =
        runTest {
            repeat(InstanceFallback.SLOW_BEFORE_PREFERRED) { play("v$it", fromYouTube = { awaitCancellation() }) }

            play("next", fromYouTube = { awaitCancellation() })

            assertThat(asked).containsExactly("instance")
        }

    @Test
    fun `a slow YouTube still wins when the instance has nothing`() =
        runTest {
            val slow: suspend () -> String? = {
                delay(12_000)
                "youtube"
            }

            assertThat(play(fromInstance = { null }, fromYouTube = slow)).isEqualTo("youtube")
        }

    @Test
    fun `an attested session is not raced`() =
        runTest {
            val slow: suspend () -> String? = {
                delay(60_000)
                "youtube"
            }

            assertThat(play(hedged = false, fromYouTube = slow)).isEqualTo("youtube")
            assertThat(asked).containsExactly("youtube")
        }

    @Test
    fun `streams refused twice while playing send that video to the instance`() =
        runTest {
            fallback.onStreamsRefused("a")
            assertThat(play("a", fromYouTube = { "youtube" })).isEqualTo("youtube")

            fallback.onStreamsRefused("a")
            assertThat(play("a", fromYouTube = { "youtube" })).isEqualTo("instance")
            assertThat(play("b", fromYouTube = { "youtube" })).isEqualTo("youtube")
        }

    @Test
    fun `an error from YouTube is passed on when the instance has nothing either`() =
        runTest {
            val thrown = runCatching { play(fromInstance = { null }, fromYouTube = { throw IOException("offline") }) }.exceptionOrNull()

            assertThat(thrown).isInstanceOf(IOException::class.java)
        }

    private fun TestScope.waited() = currentTime
}
