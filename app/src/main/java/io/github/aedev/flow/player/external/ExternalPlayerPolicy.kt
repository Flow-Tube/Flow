package io.github.aedev.flow.player.external

import io.github.aedev.flow.player.dlna.CastMode
import io.github.aedev.flow.player.dlna.CastStreamChoice
import io.github.aedev.flow.player.dlna.ProxyActivity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transformLatest
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/** What may be handed to another player app on this phone, and how. */
internal object ExternalPlayerPolicy {
    /** Read by mpv-android (MPVActivity.parseIntentExtras) and VLC (VideoPlayerActivity, PLAY_EXTRA_ITEM_TITLE). */
    const val TITLE_EXTRA = "title"

    /** Milliseconds as an Int: mpv-android reads getInt, VLC reads getLong and falls back to getInt. */
    const val POSITION_EXTRA = "position"

    const val VIDEO_TYPE = "video/*"

    val IDLE_TIMEOUT: Duration = 10.minutes

    /**
     * Only the video the player has open can go, since its streams are already resolved. A live
     * manifest's segment list can't be rewritten by the proxy, and Shorts loop in their own player.
     */
    fun canHandOff(
        videoId: String,
        isShort: Boolean,
        isLive: Boolean,
        playingVideoId: String?,
        playingLive: Boolean,
    ): Boolean = !isShort && !isLive && !playingLive && playingVideoId == videoId

    /**
     * The proxy modes to try, best first. AV1 is left out: mpv plays it, but many other players
     * don't, and there is no way to hear back from the app that a mode failed.
     */
    fun modes(choice: CastStreamChoice): List<CastMode> = choice.modes(withAv1 = false)

    /** Where the other app starts, or null for the beginning. */
    fun startPosition(positionMs: Long): Int? = positionMs.takeIf { it >= 1_000 }?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt()

    /** Returns once nothing has been asked of the proxy for [timeout], counted from its last request ending. */
    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun awaitIdle(
        activity: Flow<ProxyActivity>,
        timeout: Duration = IDLE_TIMEOUT,
    ) {
        activity
            .transformLatest {
                if (it.open == 0) {
                    delay(timeout)
                    emit(Unit)
                }
            }.first()
    }
}
