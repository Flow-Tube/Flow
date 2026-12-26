package io.github.aedev.flow.discord

class DiscordPresenceMapper(
    private val appName: String,
    private val playingFallback: String,
    private val creatorLabel: (String) -> String,
) {
    fun map(
        snapshot: PlaybackSnapshot,
        nowEpochSeconds: Long,
        custom: DiscordCustomization = DiscordCustomization.DEFAULT,
    ): DiscordPresencePayload? {
        if (!snapshot.isPlaying || snapshot.mediaId.isBlank()) return null

        val details = normalize(snapshot.title, fallback = playingFallback)
        val subtitle = normalize(snapshot.subtitle, fallback = appName)
        val durationMs = snapshot.durationMs.coerceAtLeast(0L)
        val positionMs =
            snapshot.positionMs.coerceAtLeast(0L).let { position ->
                if (durationMs > 0L) position.coerceAtMost(durationMs) else position
            }
        val hasTimestamps = !snapshot.isLive && durationMs > 0L
        val state =
            if (snapshot.kind == PlaybackKind.MUSIC) {
                subtitle
            } else {
                normalize(creatorLabel(subtitle), fallback = appName)
            }
        val customDetails = filled(custom.details, snapshot, fallback = details)

        return DiscordPresencePayload(
            type = activityType(custom.activityType, snapshot.kind),
            mediaId = snapshot.mediaId,
            details = customDetails,
            state = filled(custom.state, snapshot, fallback = state),
            largeImage =
                snapshot.artworkUrl
                    .trim()
                    .takeIf { it.startsWith("https://") }
                    ?: FALLBACK_IMAGE_KEY,
            largeImageText = filled(custom.imageText, snapshot, fallback = customDetails),
            startTimestampSeconds =
                if (hasTimestamps) {
                    nowEpochSeconds - positionMs / 1_000L
                } else {
                    null
                },
            endTimestampSeconds =
                if (hasTimestamps) {
                    nowEpochSeconds + (durationMs - positionMs) / 1_000L
                } else {
                    null
                },
            name =
                DiscordTemplate
                    .render(custom.name, snapshot)
                    .takeIf { it.length >= MIN_TEXT_LENGTH }
                    ?.take(MAX_TEXT_LENGTH),
            buttons =
                listOfNotNull(
                    DiscordTemplate.button(custom.button1, snapshot),
                    DiscordTemplate.button(custom.button2, snapshot),
                ),
        )
    }

    /** [template] filled in, or [fallback] when it is blank or fills in to nothing. */
    private fun filled(
        template: String,
        snapshot: PlaybackSnapshot,
        fallback: String,
    ): String =
        DiscordTemplate
            .render(template, snapshot)
            .takeIf { it.isNotBlank() }
            ?.let { normalize(it, fallback = fallback) }
            ?: fallback

    private fun activityType(
        choice: DiscordActivityChoice,
        kind: PlaybackKind,
    ): DiscordActivityType =
        when (choice) {
            DiscordActivityChoice.AUTO -> {
                if (kind == PlaybackKind.MUSIC) {
                    DiscordActivityType.LISTENING
                } else {
                    DiscordActivityType.WATCHING
                }
            }

            DiscordActivityChoice.LISTENING -> {
                DiscordActivityType.LISTENING
            }

            DiscordActivityChoice.WATCHING -> {
                DiscordActivityType.WATCHING
            }

            DiscordActivityChoice.PLAYING -> {
                DiscordActivityType.PLAYING
            }

            DiscordActivityChoice.COMPETING -> {
                DiscordActivityType.COMPETING
            }
        }

    private fun normalize(
        value: String,
        fallback: String,
    ): String =
        value
            .trim()
            .ifBlank { fallback }
            .take(MAX_TEXT_LENGTH)
            .padEnd(MIN_TEXT_LENGTH, ' ')

    private companion object {
        const val MIN_TEXT_LENGTH = 2
        const val MAX_TEXT_LENGTH = 128
        const val FALLBACK_IMAGE_KEY = "flow_logo"
    }
}
