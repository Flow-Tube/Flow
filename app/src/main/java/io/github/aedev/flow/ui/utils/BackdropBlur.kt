package io.github.aedev.flow.ui.utils

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt

/** Whether the bars blur the page behind them: the user's choice, and only where [backdropBlurSupported]. */
val LocalBarBlur = staticCompositionLocalOf { false }

/** Render effects, which the blur needs, arrived in Android 12. */
val backdropBlurSupported: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * A page that bars can show through. [backdropSource] records the page into [layer] and draws it; each
 * [backdropBlur] draws that same layer again behind its bar, blurred. The bar's layer only refers to the
 * page's layer, so it follows the page as it scrolls without being recorded again.
 */
@Stable
class Backdrop internal constructor(
    internal val layer: GraphicsLayer,
    internal val ground: Color,
) {
    internal var positionInRoot: Offset = Offset.Zero
}

/** [ground] shows wherever the page itself is clear, as the window behind it does. */
@Composable
fun rememberBackdrop(ground: Color = MaterialTheme.colorScheme.background): Backdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer, ground) { Backdrop(layer, ground) }
}

/** Records this page for [backdrop]'s bars. It must not hold a bar that blurs the same [backdrop]. */
fun Modifier.backdropSource(backdrop: Backdrop): Modifier =
    onGloballyPositioned { backdrop.positionInRoot = it.positionInRoot() }
        .captureInto(backdrop.layer)

/**
 * Draws the page behind this bar from [backdrop], blurred and covered with [tint], inside [shape]. While
 * [blurred] answers false, or before the page has drawn, the bar is filled with [fallback] instead.
 * [blurred] is read in the draw phase, so a state it reads redraws only this bar.
 */
fun Modifier.backdropBlur(
    backdrop: Backdrop,
    tint: Color,
    fallback: Color,
    shape: Shape,
    blurred: () -> Boolean = { true },
): Modifier = this then BackdropBlurElement(backdrop, tint, fallback, shape, blurred)

private data class BackdropBlurElement(
    val backdrop: Backdrop,
    val tint: Color,
    val fallback: Color,
    val shape: Shape,
    val blurred: () -> Boolean,
) : ModifierNodeElement<BackdropBlurNode>() {
    override fun create() = BackdropBlurNode(backdrop, tint, fallback, shape, blurred)

    override fun update(node: BackdropBlurNode) {
        node.backdrop = backdrop
        node.tint = tint
        node.fallback = fallback
        node.shape = shape
        node.blurred = blurred
        node.invalidateDraw()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "backdropBlur"
    }
}

private class BackdropBlurNode(
    var backdrop: Backdrop,
    var tint: Color,
    var fallback: Color,
    var shape: Shape,
    var blurred: () -> Boolean,
) : Modifier.Node(),
    DrawModifierNode,
    GlobalPositionAwareModifierNode {
    private var blurLayer: GraphicsLayer? = null
    private var positionInRoot: Offset = Offset.Zero

    override fun ContentDrawScope.draw() {
        val outline = shape.createOutline(size, layoutDirection, this)
        val page = backdrop.layer
        if (!backdropBlurSupported || page.size == IntSize.Zero || !blurred()) {
            drawOutline(outline, fallback)
            drawContent()
            return
        }
        val layer = blurLayer ?: requireGraphicsContext().createGraphicsLayer().also { blurLayer = it }
        layer.renderEffect = BlurEffect(BLUR_RADIUS_PX, BLUR_RADIUS_PX, TileMode.Mirror)
        val offset = positionInRoot - backdrop.positionInRoot
        layer.record(IntSize(size.width.roundToInt() + 2 * BLEED_PX, size.height.roundToInt() + 2 * BLEED_PX)) {
            drawRect(backdrop.ground)
            translate(BLEED_PX - offset.x, BLEED_PX - offset.y) { drawLayer(page) }
        }
        clipPath(Path().apply { addOutline(outline) }) {
            translate(-BLEED_PX.toFloat(), -BLEED_PX.toFloat()) { drawLayer(layer) }
            drawRect(tint)
        }
        drawContent()
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val position = coordinates.positionInRoot()
        if (position != positionInRoot) {
            positionInRoot = position
            invalidateDraw()
        }
    }

    override fun onDetach() {
        blurLayer?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        blurLayer = null
    }
}

// YouTube's frosted bars: a 64 px blur, recorded 64 px past the bar so its edges sample the page, not a cut.
private const val BLUR_RADIUS_PX = 64f
private const val BLEED_PX = 64
