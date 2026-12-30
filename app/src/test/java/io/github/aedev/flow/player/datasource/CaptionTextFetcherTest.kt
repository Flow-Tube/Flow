package io.github.aedev.flow.player.datasource

import com.google.common.truth.Truth.assertThat
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test
import java.io.IOException

class CaptionTextFetcherTest {
    private var okHttpCalls = 0

    private fun client(
        code: Int = 200,
        body: String = "okhttp",
    ) = OkHttpClient
        .Builder()
        .addInterceptor { chain ->
            okHttpCalls++
            Response
                .Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("")
                .body(body.toResponseBody())
                .build()
        }.build()

    @Test
    fun `a caption the platform loads never reaches OkHttp`() {
        assertThat(CaptionTextFetcher({ "platform" }, client()).fetch(URL)).isEqualTo("platform")
        assertThat(okHttpCalls).isEqualTo(0)
    }

    @Test
    fun `OkHttp takes over when the platform is missing, fails, skips the url or returns nothing`() {
        val platforms = listOf<((String) -> String?)?>(null, { throw IOException("offline") }, { null }, { "" })

        platforms.forEach { assertThat(CaptionTextFetcher(it, client()).fetch(URL)).isEqualTo("okhttp") }
        assertThat(okHttpCalls).isEqualTo(platforms.size)
    }

    @Test
    fun `a refused caption is null`() {
        assertThat(CaptionTextFetcher(null, client(code = 429, body = "sorry")).fetch(URL)).isNull()
    }

    private companion object {
        const val URL = "https://www.youtube.com/api/timedtext?v=x&tlang=fr"
    }
}
