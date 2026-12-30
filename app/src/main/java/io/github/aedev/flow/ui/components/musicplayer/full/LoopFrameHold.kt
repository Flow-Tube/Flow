package io.github.aedev.flow.ui.components.musicplayer.full

import android.view.TextureView
import android.view.View
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.media3.ui.PlayerView

/** The held frame is only seen mid-fade, so a smaller copy is enough. */
private const val HELD_FRAME_MAX_PX = 720f

/** A copy of the loop's frame, taken before it moves: a TextureView draws nothing from detach until its new surface gets a frame. */
@Stable
internal class LoopFrameHold {
    var drawn = false

    /** The bars the loop is zoomed past, which the copy still has. */
    var bars = FrameBars.NONE

    /** The shape of the loop's picture, so the copy is placed where the loop is. */
    var aspect = 0f
    var frame by mutableStateOf<ImageBitmap?>(null)

    /**
     * Whether the loop's view has no picture of its own right now. The loop fades at its edges, so a copy
     * drawn under it at any other time shows through as a frozen picture (#2959).
     */
    var loopBlank by mutableStateOf(false)
        private set
    private var view: PlayerView? = null
    private var moves = 0

    private val detachListener =
        object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit

            override fun onViewDetachedFromWindow(v: View) {
                if (v !== view) return
                moves++
                loopBlank = true
            }
        }

    fun follow(loopView: PlayerView) {
        view?.removeOnAttachStateChangeListener(detachListener)
        view = loopView
        loopBlank = false
        loopView.addOnAttachStateChangeListener(detachListener)
    }

    /** Forgets [loopView], unless the next song's loop has already taken its place. */
    fun release(loopView: PlayerView) {
        loopView.removeOnAttachStateChangeListener(detachListener)
        if (view === loopView) view = null
    }

    /** The frame just rendered reaches the screen on one of the next two display frames. */
    fun onLoopDrawn(loopView: PlayerView) {
        if (loopView !== view || !loopBlank) return
        val move = moves
        loopView.postOnAnimation { loopView.postOnAnimation { if (moves == move) loopBlank = false } }
    }

    fun capture() {
        val texture = view?.videoSurfaceView as? TextureView ?: return
        if (!drawn || !texture.isAvailable || texture.width == 0 || texture.height == 0) return
        val scale = minOf(1f, HELD_FRAME_MAX_PX / maxOf(texture.width, texture.height))
        frame = texture.getBitmap((texture.width * scale).toInt(), (texture.height * scale).toInt())?.asImageBitmap()
    }
}

/** [hold]'s frame, cropped and zoomed past its bars the way the loop itself is. */
@Composable
internal fun HeldFrame(
    hold: LoopFrameHold,
    modifier: Modifier,
) {
    val frame = hold.frame ?: return
    Image(
        bitmap = frame,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier =
            modifier.clipToBounds().graphicsLayer {
                val zoom = LetterboxTrim.extraScale(size.width, size.height, frame.width.toFloat(), frame.height.toFloat(), hold.bars)
                scaleX = zoom
                scaleY = zoom
            },
    )
}
