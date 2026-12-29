package io.github.aedev.flow.data.account

import io.github.aedev.flow.player.stream.InnerTubeVideoStreamExtractor.VideoExtractionResult
import kotlinx.coroutines.flow.Flow

/** Better streams of a song that the signed-in account pays for. Every other build binds none. */
interface AccountAudio {
    /** Whether the account could give a better stream now. Never waits. */
    fun isReady(): Boolean

    /** The sign-in this source's urls belong to, or null without one. A url must not be used under another. */
    fun session(): Any?

    /** @param doubted one of the account's urls was refused lately, so new ones are to be tried out first. */
    suspend fun streams(
        videoId: String,
        doubted: Boolean,
    ): AccountAnswer

    /** On while songs cached before the account's streams were known should be fetched again. */
    val wantsFreshSongs: Flow<Boolean>

    suspend fun onSongsRefreshed()
}

sealed interface AccountAnswer {
    class Streams(
        val result: VideoExtractionResult,
    ) : AccountAnswer

    /** Asked and answered: this song has nothing better. */
    data object NothingBetter : AccountAnswer

    /** @param refused the stream host turned the url down, rather than the network failing or being slow. */
    data class Failed(
        val refused: Boolean,
    ) : AccountAnswer
}
