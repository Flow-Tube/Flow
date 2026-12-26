package io.github.aedev.flow.ui.components.musicplayer.controls

import androidx.annotation.StringRes
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Cast
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.outlined.MotionPhotosOn
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.PlayerRowButton
import io.github.aedev.flow.player.RepeatMode

/** Where a button sits in a connected group, which decides which of its corners are round. */
internal enum class SegmentPosition {
    SINGLE,
    LEADING,
    INNER,
    TRAILING,
}

internal fun segmentPosition(
    index: Int,
    count: Int,
): SegmentPosition =
    when {
        count <= 1 -> SegmentPosition.SINGLE
        index == 0 -> SegmentPosition.LEADING
        index == count - 1 -> SegmentPosition.TRAILING
        else -> SegmentPosition.INNER
    }

internal fun SegmentPosition.shape(): Shape =
    when (this) {
        SegmentPosition.SINGLE -> PlayerSegmentSingleShape
        SegmentPosition.LEADING -> PlayerSegmentLeadingShape
        SegmentPosition.INNER -> PlayerSegmentInnerShape
        SegmentPosition.TRAILING -> PlayerSegmentTrailingShape
    }

internal val PlayerSegmentSingleShape: Shape = RoundedCornerShape(PlayerSegmentFullRadius)

/** The icon a button draws; repeat, the sleep timer, like and download change theirs with the state they show. */
internal fun PlayerRowButton.icon(
    repeatMode: RepeatMode = RepeatMode.OFF,
    sleepTimerActive: Boolean = false,
    liked: Boolean = false,
    downloaded: Boolean = false,
): ImageVector =
    when (this) {
        PlayerRowButton.LYRICS -> Icons.Outlined.Lyrics
        PlayerRowButton.SHUFFLE -> Icons.Rounded.Shuffle
        PlayerRowButton.REPEAT -> if (repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat
        PlayerRowButton.QUEUE -> Icons.AutoMirrored.Outlined.QueueMusic
        PlayerRowButton.SLEEP_TIMER -> if (sleepTimerActive) Icons.Filled.Bedtime else Icons.Outlined.Bedtime
        PlayerRowButton.ADD_TO_PLAYLIST -> Icons.AutoMirrored.Outlined.PlaylistAdd
        PlayerRowButton.AUDIO_EFFECTS -> Icons.Outlined.GraphicEq
        PlayerRowButton.CAST -> Icons.Outlined.Cast
        PlayerRowButton.LIKE -> if (liked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder
        PlayerRowButton.DOWNLOAD -> if (downloaded) Icons.Rounded.OfflinePin else Icons.Outlined.Download
        PlayerRowButton.ANIMATED_ARTWORK -> Icons.Outlined.MotionPhotosOn
    }

@StringRes
internal fun PlayerRowButton.labelRes(): Int =
    when (this) {
        PlayerRowButton.LYRICS -> R.string.mini_button_lyrics
        PlayerRowButton.SHUFFLE -> R.string.shuffle
        PlayerRowButton.REPEAT -> R.string.repeat
        PlayerRowButton.QUEUE -> R.string.mini_button_queue
        PlayerRowButton.SLEEP_TIMER -> R.string.mini_button_sleep_timer
        PlayerRowButton.ADD_TO_PLAYLIST -> R.string.add_to_playlist
        PlayerRowButton.AUDIO_EFFECTS -> R.string.audio_effects
        PlayerRowButton.CAST -> R.string.cast_to_tv
        PlayerRowButton.LIKE -> R.string.like
        PlayerRowButton.DOWNLOAD -> R.string.download
        PlayerRowButton.ANIMATED_ARTWORK -> R.string.player_appearance_animated_artwork_title
    }

/** The Classic button style keeps shuffle and repeat in its transport, so its button row leaves them out. */
internal fun classicRowButtons(buttons: List<PlayerRowButton>): List<PlayerRowButton> =
    buttons.filterNot { it == PlayerRowButton.SHUFFLE || it == PlayerRowButton.REPEAT }
