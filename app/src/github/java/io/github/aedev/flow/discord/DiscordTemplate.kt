package io.github.aedev.flow.discord

import io.github.aedev.flow.data.localmedia.LocalMediaIds

/** Fills the placeholders of a Discord status template from what is playing. */
internal object DiscordTemplate {
    fun render(
        template: String,
        snapshot: PlaybackSnapshot,
    ): String =
        template
            .replace("{title}", snapshot.title.trim())
            .replace("{artist}", snapshot.subtitle.trim())
            .replace("{album}", snapshot.album.trim())
            .replace("{url}", linkOf(snapshot))
            .replace(WHITESPACE, " ")
            .trim()

    /** The public page of what is playing; empty for a local file, which has none. */
    fun linkOf(snapshot: PlaybackSnapshot): String {
        val id = snapshot.mediaId.trim()
        if (id.isEmpty() || LocalMediaIds.isLocal(id)) return ""
        return when (snapshot.kind) {
            PlaybackKind.MUSIC -> "https://music.youtube.com/watch?v=$id"
            PlaybackKind.SHORT -> "https://www.youtube.com/shorts/$id"
            PlaybackKind.VIDEO, PlaybackKind.LIVE -> "https://www.youtube.com/watch?v=$id"
        }
    }

    /** The button as Discord takes it, or null when its label or link is missing or too long. */
    fun button(
        setting: DiscordButtonSetting,
        snapshot: PlaybackSnapshot,
    ): DiscordButton? {
        if (!setting.enabled) return null
        val label = render(setting.label, snapshot).take(DiscordCustomization.BUTTON_LABEL_MAX).trim()
        val url = render(setting.url, snapshot)
        val valid = label.isNotEmpty() && url.startsWith("https://") && url.length <= DiscordCustomization.BUTTON_URL_MAX
        return DiscordButton(label = label, url = url).takeIf { valid }
    }

    private val WHITESPACE = Regex("\\s+")
}
