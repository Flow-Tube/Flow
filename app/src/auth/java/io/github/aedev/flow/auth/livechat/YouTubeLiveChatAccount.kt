package io.github.aedev.flow.auth.livechat

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.aedev.flow.ui.components.videoplayer.sheet.LiveChatAccount
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class YouTubeLiveChatAccount
    @Inject
    constructor() : LiveChatAccount {
        @Composable
        override fun Composer(
            videoId: String,
            modifier: Modifier,
        ) = LiveChatInput(videoId, modifier)
    }
