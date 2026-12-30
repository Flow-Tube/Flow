package io.github.aedev.flow.player.stream.instance

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.VideoInstance
import io.github.aedev.flow.data.local.VideoInstanceKind
import io.github.aedev.flow.player.error.StreamDenialClassifier
import io.github.aedev.flow.player.error.StreamDenialKind
import io.github.aedev.flow.player.stream.CaptionFormat
import io.github.aedev.flow.player.stream.CaptionTrackResolver
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test
import java.io.IOException

class InstanceApiTest {
    private val requested = mutableListOf<String>()
    private var code = 200
    private var body: () -> String = { "" }
    private val now = 1_000_000L

    private val client =
        OkHttpClient
            .Builder()
            .addInterceptor(
                Interceptor { chain ->
                    requested += chain.request().url.toString()
                    Response
                        .Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(code)
                        .message("")
                        .body(body().toResponseBody("application/json".toMediaType()))
                        .build()
                },
            ).build()
    private val api = InstanceApi(client = { client }, nowSeconds = { now })

    private val invidious = VideoInstance("https://inv.example.com", VideoInstanceKind.INVIDIOUS)
    private val piped = VideoInstance("https://api.piped.example.com", VideoInstanceKind.PIPED)

    private suspend fun streams(instance: VideoInstance) = (api.ask(instance, "abc") as InstanceAnswer.Streams).result

    private val invidiousVideo =
        """
        {"type":"video","title":"A title","author":"Someone","authorId":"UC1","lengthSeconds":213,"liveNow":false,
         "adaptiveFormats":[
          {"init":"0-740","index":"741-1244","bitrate":"4500000","itag":"137","type":"video/mp4; codecs=\"avc1.640028\"",
           "url":"http://localhost:3000/videoplayback?expire=1003600&c=WEB&itag=137&host=rr1.googlevideo.com",
           "clen":"98765","lmt":"1700000000000000","projectionType":"RECTANGULAR","fps":30,"size":"1920x1080","qualityLabel":"1080p"},
          {"init":"0-258","index":"259-600","bitrate":"130000","itag":"251","type":"audio/webm; codecs=\"opus\"",
           "url":"https://rr1.googlevideo.com/videoplayback?expire=1003600&itag=251&xtags=acont%3Doriginal%3Alang%3Den-US",
           "clen":"-1","lmt":"1700000000000000","audioQuality":"AUDIO_QUALITY_MEDIUM","audioSampleRate":48000,"audioChannels":2},
          {"bitrate":"130000","itag":"251","type":"audio/webm; codecs=\"opus\"",
           "url":"/videoplayback?expire=1003600&itag=251&host=rr1.googlevideo.com&xtags=acont%3Ddubbed-auto%3Alang%3Des"},
          {"itag":"999","type":"text/mp4","url":"/videoplayback?itag=999"}],
         "formatStreams":[],
         "captions":[{"label":"English (auto-generated)","language_code":"en","url":"/api/v1/captions/abc?label=English+(auto-generated)"},
                     {"label":"Spanish","language_code":"es","url":"/api/v1/captions/abc?label=Spanish"}]}
        """.trimIndent()

    @Test
    fun `invidious is asked to relay, and every stream leads to the address the user typed`() =
        runTest {
            body = { invidiousVideo }

            val result = streams(invidious)

            assertThat(requested.single()).isEqualTo("https://inv.example.com/api/v1/videos/abc?local=true")
            assertThat((result.videoFormats + result.audioFormats).map { it.url!!.substringBefore('?') }.toSet())
                .containsExactly("https://inv.example.com/videoplayback")
            assertThat(StreamDenialClassifier.queryParam(result.audioFormats[0].url, "host")).isEqualTo("rr1.googlevideo.com")
        }

    @Test
    fun `invidious formats keep what the player needs`() =
        runTest {
            body = { invidiousVideo }

            val result = streams(invidious)

            val video = result.videoFormats.single()
            assertThat(video.itag).isEqualTo(137)
            assertThat(video.width to video.height).isEqualTo(1920 to 1080)
            assertThat(video.initRange?.end).isEqualTo("740")
            assertThat(video.indexRange?.start).isEqualTo("741")
            assertThat(video.contentLength).isEqualTo(98_765L)
            assertThat(result.audioFormats.first().contentLength).isNull()
            assertThat(result.playerResponse.videoDetails?.lengthSeconds).isEqualTo("213")
            assertThat(result.playerResponse.streamingData?.expiresInSeconds).isEqualTo(3_600)
        }

    @Test
    fun `invidious audio tracks are told apart by the stream url`() =
        runTest {
            body = { invidiousVideo }

            val (original, dubbed) = streams(invidious).audioFormats

            assertThat(original.isOriginal).isTrue()
            assertThat(original.audioLanguageTag).isEqualTo("en-US")
            assertThat(dubbed.isOriginal).isFalse()
            assertThat(dubbed.audioLanguageTag).isEqualTo("es")
        }

    @Test
    fun `invidious captions stay vtt at the instance's own address`() =
        runTest {
            body = { invidiousVideo }

            val captions = CaptionTrackResolver.resolve(streams(invidious).playerResponse)

            assertThat(captions.map { it.format }.toSet()).containsExactly(CaptionFormat.VTT)
            assertThat(captions.map { it.isAutoGenerated }).containsExactly(true, false).inOrder()
            assertThat(captions[1].url).isEqualTo("https://inv.example.com/api/v1/captions/abc?label=Spanish")
        }

    @Test
    fun `an invidious live stream plays its relayed playlist`() =
        runTest {
            body = { """{"title":"Live","liveNow":true,"hlsUrl":"http://localhost:3000/api/manifest/hls_variant/x/index.m3u8"}""" }

            val result = streams(invidious)

            assertThat(result.isLive).isTrue()
            assertThat(result.liveHlsUrl).isEqualTo("https://inv.example.com/api/manifest/hls_variant/x/index.m3u8?local=true")
        }

    @Test
    fun `invidious without its companion has no streams`() =
        runTest {
            body = { """{"title":"A title","lengthSeconds":213,"adaptiveFormats":[],"formatStreams":[]}""" }

            assertThat(api.ask(invidious, "abc")).isEqualTo(InstanceAnswer.NoStreams)
        }

    @Test
    fun `piped streams keep their own relay, and one that leaves it is dropped`() =
        runTest {
            body = {
                """
                {"title":"A title","uploader":"Someone","uploaderUrl":"/channel/UC1","duration":213,"livestream":false,"hls":null,
                 "videoStreams":[
                  {"url":"https://proxy.piped.example.com/videoplayback?itag=248&host=rr1.googlevideo.com","format":"WEBM","quality":"1080p",
                   "mimeType":"video/webm","codec":"vp9","videoOnly":true,"itag":248,"bitrate":2000000,"initStart":0,"initEnd":219,
                   "indexStart":220,"indexEnd":900,"width":1920,"height":1080,"fps":30,"contentLength":5000},
                  {"url":"https://proxy.piped.example.com/videoplayback?itag=18","quality":"360p","mimeType":"video/mp4","videoOnly":false,
                   "itag":18,"width":640,"height":360},
                  {"url":"https://rr1.googlevideo.com/videoplayback?itag=137","quality":"1080p","mimeType":"video/mp4","codec":"avc1",
                   "videoOnly":true,"itag":137,"width":1920,"height":1080}],
                 "audioStreams":[
                  {"url":"https://proxy.piped.example.com/videoplayback?itag=251&host=rr1.googlevideo.com","format":"WEBMA_OPUS",
                   "quality":"130 kbps","mimeType":"audio/webm","codec":"opus","videoOnly":false,"itag":251,"bitrate":130000,
                   "audioTrackId":"en.4","audioTrackName":"English original","audioTrackType":"ORIGINAL"}],
                 "subtitles":[]}
                """.trimIndent()
            }

            val result = streams(piped)

            assertThat(requested.single()).isEqualTo("https://api.piped.example.com/streams/abc")
            assertThat(result.videoFormats.map { it.itag }).containsExactly(248)
            assertThat(result.videoFormats.single().mimeType).isEqualTo("video/webm; codecs=\"vp9\"")
            assertThat(result.audioFormats.single().isAudio).isTrue()
            assertThat(result.audioFormats.single().isOriginal).isTrue()
            assertThat(result.playerResponse.videoDetails?.channelId).isEqualTo("UC1")
        }

    @Test
    fun `each way an address can be wrong is told apart`() =
        runTest {
            body = { "<html>Checking your browser</html>" }
            assertThat(api.ask(invidious, "abc")).isEqualTo(InstanceAnswer.NotAnInstance)

            code = 404
            assertThat(api.ask(invidious, "abc")).isEqualTo(InstanceAnswer.NotAnInstance)

            code = 403
            assertThat(api.ask(invidious, "abc")).isEqualTo(InstanceAnswer.Refused(403, null))

            code = 500
            body = { """{"error":"Video unavailable"}""" }
            assertThat(api.ask(invidious, "abc")).isEqualTo(InstanceAnswer.Refused(500, "Video unavailable"))

            body = { throw IOException("no route") }
            assertThat(api.ask(invidious, "abc")).isEqualTo(InstanceAnswer.Unreachable)
        }

    @Test
    fun `a refusal by the relay never blames the YouTube client in the url`() {
        val url = "https://inv.example.com/videoplayback?expire=${now + 3_600}&c=VISIONOS&host=rr1.googlevideo.com"

        assertThat(StreamDenialClassifier.classify(url, now)).isEqualTo(StreamDenialKind.UNKNOWN)
        assertThat(StreamDenialClassifier.classify(url.replace("&host=rr1.googlevideo.com", ""), now))
            .isEqualTo(StreamDenialKind.ATTESTATION_GATED)
        assertThat(StreamDenialClassifier.classify(url, now + 7_200)).isEqualTo(StreamDenialKind.URL_EXPIRED)
    }
}
