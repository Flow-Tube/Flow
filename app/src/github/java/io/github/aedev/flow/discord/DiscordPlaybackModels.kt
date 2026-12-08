package io.github.aedev.flow.discord

enum class PlaybackKind {
    VIDEO,
    SHORT,
    LIVE,
    MUSIC,
}

enum class DiscordActivityType {
    WATCHING,
    LISTENING,
    PLAYING,
    COMPETING,
}

data class PlaybackSnapshot(
    val kind: PlaybackKind,
    val mediaId: String,
    val title: String,
    val subtitle: String,
    val artworkUrl: String,
    val positionMs: Long,
    val durationMs: Long,
    val isPlaying: Boolean,
    val isLive: Boolean,
    val album: String = "",
)

data class DiscordPresencePayload(
    val type: DiscordActivityType,
    val mediaId: String,
    val details: String,
    val state: String,
    val largeImage: String,
    val largeImageText: String,
    val startTimestampSeconds: Long?,
    val endTimestampSeconds: Long?,
    /** The activity's name, shown as "Listening to <name>"; null sends the app's name. */
    val name: String? = null,
    val buttons: List<DiscordButton> = emptyList(),
)

data class DiscordButton(
    val label: String,
    val url: String,
)

data class SentPresence(
    val payload: DiscordPresencePayload,
    val sentAtElapsedMs: Long,
)

sealed interface DiscordPresenceDecision {
    data class Send(
        val payload: DiscordPresencePayload,
    ) : DiscordPresenceDecision

    data object Skip : DiscordPresenceDecision
}

data class DiscordAuthTokens(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochSeconds: Long,
)
