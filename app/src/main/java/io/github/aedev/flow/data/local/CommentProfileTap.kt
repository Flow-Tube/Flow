package io.github.aedev.flow.data.local

/** What a tap on a commenter's name needs to open their channel. Stored by name. */
enum class CommentProfileTap {
    TAP,
    DOUBLE_TAP,
    OFF,
    ;

    companion object {
        fun fromStored(stored: String?): CommentProfileTap = entries.firstOrNull { it.name == stored } ?: TAP
    }
}
