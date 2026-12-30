package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import coil3.compose.AsyncImagePainter

private const val REMEMBERED_SHAPES = 16

// A cover already seen is placed at its shape from the first frame; touched from the main thread only.
private val seenShapes = LinkedHashMap<String, Float>()

/** The width over height of the still at [url], a square until it is known. */
@Stable
internal class StillShape(
    private val url: String?,
) {
    var aspect by mutableFloatStateOf(seenShapes[url] ?: 1f)
        private set

    fun onLoaded(state: AsyncImagePainter.State.Success) {
        val size = state.painter.intrinsicSize
        if (!(size.width > 0f && size.height > 0f)) return
        aspect = size.width / size.height
        if (url == null) return
        seenShapes[url] = aspect
        if (seenShapes.size > REMEMBERED_SHAPES) seenShapes.remove(seenShapes.keys.first())
    }
}

@Composable
internal fun rememberStillShape(url: String?): StillShape = remember(url) { StillShape(url) }
