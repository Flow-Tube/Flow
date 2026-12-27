package io.github.aedev.flow.data.local

import android.os.Build

/** A button a media notification can show beside previous, play and next. */
enum class NotificationButton {
    LIKE,
    REPEAT,
    SHUFFLE,
    CLOSE,
}

/** The two extra buttons a media notification has room for: Android draws five at most (#2996). */
enum class NotificationButtonPair(
    val first: NotificationButton,
    val second: NotificationButton,
) {
    REPEAT_SHUFFLE(NotificationButton.REPEAT, NotificationButton.SHUFFLE),
    REPEAT_CLOSE(NotificationButton.REPEAT, NotificationButton.CLOSE),
    SHUFFLE_CLOSE(NotificationButton.SHUFFLE, NotificationButton.CLOSE),
    LIKE_REPEAT(NotificationButton.LIKE, NotificationButton.REPEAT),
    LIKE_SHUFFLE(NotificationButton.LIKE, NotificationButton.SHUFFLE),
    LIKE_CLOSE(NotificationButton.LIKE, NotificationButton.CLOSE),
    ;

    operator fun contains(button: NotificationButton): Boolean = button == first || button == second

    companion object {
        /** Likes belong to songs. */
        val forVideo: List<NotificationButtonPair> = entries.filterNot { NotificationButton.LIKE in it }

        fun videoDefault(sdk: Int = Build.VERSION.SDK_INT): NotificationButtonPair =
            if (keepsClosedCard(sdk)) REPEAT_CLOSE else REPEAT_SHUFFLE

        fun musicDefault(sdk: Int = Build.VERSION.SDK_INT): NotificationButtonPair =
            if (keepsClosedCard(sdk)) LIKE_CLOSE else REPEAT_SHUFFLE

        /** Android 11 and 12 pin a paused player's card, so there Close is worth a place by default. */
        private fun keepsClosedCard(sdk: Int) = sdk < Build.VERSION_CODES.TIRAMISU

        fun parse(
            stored: String?,
            allowed: List<NotificationButtonPair>,
            default: NotificationButtonPair,
        ): NotificationButtonPair = allowed.firstOrNull { it.name == stored } ?: default
    }
}
