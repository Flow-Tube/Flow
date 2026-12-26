package io.github.aedev.flow.innertube

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** A video's own type on YouTube Music, which a search row can hide, and its length. Either is null when not given. */
data class MusicVideoFacts(
    val type: String?,
    val seconds: Int?,
)

internal fun JsonObject.toMusicVideoFacts(): MusicVideoFacts {
    val details = this["videoDetails"]?.jsonObject
    return MusicVideoFacts(
        type = details?.get("musicVideoType")?.jsonPrimitive?.contentOrNull,
        seconds =
            details
                ?.get("lengthSeconds")
                ?.jsonPrimitive
                ?.contentOrNull
                ?.toIntOrNull()
                ?.takeIf { it > 0 },
    )
}
