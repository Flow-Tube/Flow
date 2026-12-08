package io.github.aedev.flow.discord

/** The activity type the Discord status shows. [AUTO] is Listening for music and Watching for everything else. */
enum class DiscordActivityChoice {
    AUTO,
    LISTENING,
    WATCHING,
    PLAYING,
    COMPETING,
}

/** One link button on the Discord status. Discord shows it to other people, never to the account itself. */
data class DiscordButtonSetting(
    val enabled: Boolean = false,
    val label: String = "",
    val url: String = "",
)

/**
 * What the viewer changed about their Discord status. A blank template keeps the text Flow sends
 * without it, so the defaults reproduce the status exactly as it was before customizing existed.
 * Templates fill `{title}`, `{artist}`, `{album}` and `{url}` from what is playing.
 */
data class DiscordCustomization(
    val activityType: DiscordActivityChoice = DiscordActivityChoice.AUTO,
    val name: String = "",
    val details: String = "",
    val state: String = "",
    val imageText: String = "",
    val button1: DiscordButtonSetting = DiscordButtonSetting(),
    val button2: DiscordButtonSetting = DiscordButtonSetting(),
) {
    companion object {
        val DEFAULT = DiscordCustomization()

        /** Discord's limits on a button. */
        const val BUTTON_LABEL_MAX = 32
        const val BUTTON_URL_MAX = 512

        val PLACEHOLDERS = listOf("{title}", "{artist}", "{album}", "{url}")
    }
}
