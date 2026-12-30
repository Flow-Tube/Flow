package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize

/** The edge of the cover its mirror continues from: the bottom, or the one facing a landscape window's details. */
internal enum class ReflectionEdge {
    BOTTOM,
    RIGHT,
    LEFT,
    ;

    /** [cover], a square of [side], turned so this edge is its bottom one, which is all [ReflectionBleed] draws. */
    fun toBottom(
        cover: IntArray,
        side: Int,
    ): IntArray =
        when (this) {
            BOTTOM -> cover
            RIGHT -> IntArray(side * side) { i -> cover[i % side * side + i / side] }
            LEFT -> IntArray(side * side) { i -> cover[i % side * side + side - 1 - i / side] }
        }

    /** A mirror of [rows] rows, each [side] long, turned back to continue from this edge. */
    fun fromBottom(
        mirror: IntArray,
        side: Int,
        rows: Int,
    ): IntArray =
        when (this) {
            BOTTOM -> mirror
            RIGHT -> IntArray(mirror.size) { i -> mirror[i % rows * side + i / rows] }
            LEFT -> IntArray(mirror.size) { i -> mirror[(rows - 1 - i % rows) * side + i / rows] }
        }
}

/** Where Reflection's square cover is, [side] wide at [cover], and the [room] its mirror has past its [edge]. */
@Immutable
internal data class ReflectionPlace(
    val side: Int,
    val cover: IntOffset,
    val room: Int,
    val edge: ReflectionEdge,
) {
    /** Where a mirror [length] long goes when its first [lead] lies over the cover. */
    fun mirrorRect(
        length: Int,
        lead: Int,
    ): IntRect =
        when (edge) {
            ReflectionEdge.BOTTOM -> IntRect(IntOffset(cover.x, cover.y + side - lead), IntSize(side, length))
            ReflectionEdge.RIGHT -> IntRect(IntOffset(cover.x + side - lead, cover.y), IntSize(length, side))
            ReflectionEdge.LEFT -> IntRect(IntOffset(cover.x + lead - length, cover.y), IntSize(length, side))
        }

    companion object {
        fun of(
            width: Int,
            height: Int,
            atStart: Boolean,
            rtl: Boolean,
        ): ReflectionPlace {
            val side = ImmersiveArtGeometry.wholeCoverSide(width, height, atStart)
            val offset = ImmersiveArtGeometry.wholeCoverOffset(width, height, atStart)
            return when {
                !atStart -> ReflectionPlace(side, offset, height - offset.y - side, ReflectionEdge.BOTTOM)
                rtl -> ReflectionPlace(side, IntOffset(width - side, offset.y), width - side, ReflectionEdge.LEFT)
                else -> ReflectionPlace(side, offset, width - side, ReflectionEdge.RIGHT)
            }
        }
    }
}
