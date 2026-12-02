package io.github.aedev.flow.player.stream

import io.github.aedev.flow.data.local.StreamClient
import io.github.aedev.flow.innertube.models.YouTubeClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Direct clients GVS cuts off without a PO Token Flow cannot mint (DroidGuard). The gate is bound to
 * the byte offset, not wall-clock time, and measured between media position 60s and 67s. Never
 * promote these above the SABR clients. 1.65.10 leads as the only build still answering; the others
 * are kept because a bot wall is reputation-bound, not structural.
 */
internal val ANDROID_VR_CLIENTS: List<YouTubeClient> =
    listOf(
        YouTubeClient.ANDROID_VR_1_65_10,
        YouTubeClient.ANDROID_VR_1_61_48,
        YouTubeClient.ANDROID_VR_NO_AUTH,
        YouTubeClient.ANDROID_VR_1_43_32,
    )

/** What a [StreamClient] choice asks before the built-in ladder. */
internal sealed interface PreferredStep {
    data class Direct(
        val clients: List<YouTubeClient>,
    ) : PreferredStep

    data class Sabr(
        val client: YouTubeClient,
    ) : PreferredStep

    data object Tv : PreferredStep
}

/**
 * The step [choice] puts ahead of the ladder, or null when the ladder already starts where the user
 * asked: Automatic, and visionOS, which is the ladder's own first client. The web clients only
 * stream over SABR, so they lead only for a caller that can play a SABR session ([sabrPlayable]);
 * Shorts, music and downloads read direct URLs and keep the built-in order.
 */
internal fun preferredStep(
    choice: StreamClient,
    sabrPlayable: Boolean,
): PreferredStep? =
    when (choice) {
        StreamClient.AUTOMATIC, StreamClient.VISIONOS -> null
        StreamClient.VISIONOS_EXPERIMENTAL -> PreferredStep.Direct(listOf(YouTubeClient.VISIONOS_1_06))
        StreamClient.MOBILE_WEB -> PreferredStep.Sabr(YouTubeClient.MWEB).takeIf { sabrPlayable }
        StreamClient.WEB -> PreferredStep.Sabr(YouTubeClient.WEB).takeIf { sabrPlayable }
        StreamClient.TV -> PreferredStep.Tv
        StreamClient.TV_SIMPLY -> PreferredStep.Direct(listOf(YouTubeClient.TVHTML5_SIMPLY))
        StreamClient.ANDROID_VR -> PreferredStep.Direct(ANDROID_VR_CLIENTS)
    }

/**
 * The SABR clients in the order they are asked. MWEB first: it carries every dubbed audio track and
 * is web-family, so its GVS token is one Flow's own BotGuard session can mint. A user who chose Web
 * gets it first here too, so a forced SABR reload stays on their client.
 */
internal fun sabrClientOrder(choice: StreamClient): List<YouTubeClient> =
    if (choice == StreamClient.WEB) {
        listOf(YouTubeClient.WEB, YouTubeClient.MWEB)
    } else {
        listOf(YouTubeClient.MWEB, YouTubeClient.WEB)
    }

/** The user's stream client, kept current by the application from the device preferences. */
object StreamClientChoice {
    private const val LOAD_WAIT_MS = 500L

    private val state = MutableStateFlow<StreamClient?>(null)

    val current: StateFlow<StreamClient?> = state.asStateFlow()

    fun set(choice: StreamClient) {
        state.value = choice
    }

    /** The choice, waiting briefly on a cold start for the stored one rather than ignoring it. */
    internal suspend fun await(): StreamClient =
        state.value ?: withTimeoutOrNull(LOAD_WAIT_MS) { state.filterNotNull().first() } ?: StreamClient.AUTOMATIC
}
