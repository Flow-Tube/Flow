package io.github.aedev.flow.innertube.pages.reel

import io.github.aedev.flow.innertube.YouTubeSearchParams
import io.github.aedev.flow.player.sabr.proto.ProtobufReader
import io.github.aedev.flow.utils.protobuf.ProtobufWriter
import java.net.URLDecoder
import java.util.Base64

internal object ReelParams {
    /** The seedless feed's first page, which carries one entry and the continuation of the rest. */
    const val INITIAL_SEQUENCE = "CA8%3D"

    val SEARCH_SHORTS_FILTER: String? = YouTubeSearchParams.build(contentType = YouTubeSearchParams.ContentType.SHORTS)

    /**
     * Protobuf `{1: videoId}`, base64url — the only accepted way to seed the sequence. The same
     * token in `params` is rejected with HTTP 400 (#931), and the response never contains the seed.
     */
    fun seedSequenceParams(videoId: String): String =
        Base64
            .getUrlEncoder()
            .withoutPadding()
            .encodeToString(ProtobufWriter.encode { writeString(1, videoId) })

    /**
     * The channel a reel belongs to, read from the watch `params` its endpoint carries. Search results
     * name it nowhere else (probed 2026-12-28).
     */
    fun ownerChannelId(params: String?): String? {
        if (params.isNullOrBlank()) return null
        return runCatching {
            val base64 = URLDecoder.decode(params, Charsets.UTF_8.name()).replace('-', '+').replace('_', '/')
            ProtobufReader(Base64.getDecoder().decode(base64))
                .readAllFields()[OWNER_FIELD]
                ?.firstOrNull { it.wireType == ProtobufReader.WIRE_LENGTH_DELIMITED }
                ?.asString()
        }.getOrNull()?.takeIf { CHANNEL_ID.matches(it) }
    }

    private const val OWNER_FIELD = 23
    private val CHANNEL_ID = Regex("UC[0-9A-Za-z_-]{22}")
}
