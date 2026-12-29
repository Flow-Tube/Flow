package io.github.aedev.flow.ui.components.videoplayer.sheet

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

/** Writing in a stream's live chat as the signed-in YouTube account. Builds that cannot sign in bind none. */
interface LiveChatAccount {
    /** The field a message to [videoId]'s live chat is written in; shows nothing while nobody is signed in. */
    @Composable
    fun Composer(
        videoId: String,
        modifier: Modifier,
    )
}

val LocalLiveChatAccount = staticCompositionLocalOf<LiveChatAccount?> { null }

/** Sits under the messages of a chat that is live now; a replay takes no messages. */
@Composable
internal fun LiveChatComposer(
    videoId: String?,
    isReplay: Boolean,
    modifier: Modifier = Modifier,
) {
    if (videoId != null && !isReplay) LocalLiveChatAccount.current?.Composer(videoId, modifier)
}
