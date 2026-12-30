package io.github.aedev.flow.ui.screens.library

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.aedev.flow.R

/** What the Downloads screen switches between. Images are only offered once one is saved. */
internal enum class DownloadsTab(
    @param:StringRes val labelRes: Int,
    val icon: ImageVector,
) {
    VIDEOS(R.string.tab_videos, Icons.Outlined.VideoLibrary),
    MUSIC(R.string.tab_music, Icons.Outlined.MusicNote),
    IMAGES(R.string.downloads_tab_images, Icons.Outlined.Image),
    ;

    companion object {
        fun available(hasImages: Boolean): List<DownloadsTab> = if (hasImages) entries else entries - IMAGES
    }
}
