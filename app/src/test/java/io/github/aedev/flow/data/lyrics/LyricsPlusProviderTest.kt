package io.github.aedev.flow.data.lyrics

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test

class LyricsPlusProviderTest {
    private fun provider(metadata: String) =
        LyricsPlusProvider(
            OkHttpClient
                .Builder()
                .addInterceptor { chain ->
                    val body = """{"type":"Line","metadata":$metadata,"lyrics":[{"time":1000,"duration":900,"text":"A line"}]}"""
                    Response
                        .Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("test")
                        .body(body.toResponseBody("application/json".toMediaType()))
                        .build()
                }.build(),
        )

    private suspend fun ask(
        title: String,
        seconds: Int,
        metadata: String,
    ) = provider(metadata).getLyrics("video", title, "Artist", seconds, null)

    private fun named(
        title: String,
        duration: String,
    ) = """{"source":"Apple","title":"$title","totalDuration":"$duration"}"""

    @Test
    fun `an answer naming the song is used`() =
        runTest {
            assertThat(ask("Golmaal", 247, named("Golmaal", "3:42.100")).getOrThrow().single().text).isEqualTo("A line")
        }

    @Test
    fun `a longer recording of the song is a miss`() =
        runTest {
            val encore = ask("Kabira", 223, named("Kabira (Encore)", "4:29.500")).exceptionOrNull()
            val other = ask("Janam Janam", 238, named("Janam Janam", "5:02")).exceptionOrNull()

            assertThat(encore).isInstanceOf(LyricsNotFoundException::class.java)
            assertThat(other).isInstanceOf(LyricsNotFoundException::class.java)
        }

    @Test
    fun `another version or title is a miss`() =
        runTest {
            assertThat(ask("Song", 200, named("Song (Live)", "3:20")).isFailure).isTrue()
            assertThat(ask("Song (Remix)", 200, named("Song", "3:20")).isFailure).isTrue()
            assertThat(ask("Song", 200, named("Something Else", "3:20")).isFailure).isTrue()
        }

    @Test
    fun `an answer that names nothing is used as before`() =
        runTest {
            assertThat(ask("Song", 200, """{"source":"QQ"}""").isSuccess).isTrue()
            assertThat(ask("Song", 200, "null").isSuccess).isTrue()
        }

    @Test
    fun `an unknown length is no reason to refuse`() =
        runTest {
            assertThat(ask("Song", 0, named("Song", "5:00")).isSuccess).isTrue()
            assertThat(ask("Song", 200, """{"title":"Song"}""").isSuccess).isTrue()
            assertThat(ask("Song", 200, named("Song", "unknown")).isSuccess).isTrue()
        }
}
