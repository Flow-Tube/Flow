package io.github.aedev.flow.ui.components.musicplayer.full

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ReflectionBleedTest {
    private val width = 100
    private val height = 100

    // Top half red, bottom half a ramp from blue to green, so the mirror's colours can be traced to the cover's rows.
    private val cover =
        IntArray(width * height) { i ->
            val y = i / width
            if (y < height / 2) {
                0xFFFF0000.toInt()
            } else {
                val t = (y - height / 2) * 255 / (height / 2)
                (0xFF shl 24) or (t shl 8) or (255 - t)
            }
        }

    private fun channels(argb: Int) = intArrayOf((argb shr 16) and 0xFF, (argb shr 8) and 0xFF, argb and 0xFF)

    private fun close(
        a: Int,
        b: Int,
        tolerance: Int,
    ) = channels(a).zip(channels(b)).all { (x, y) -> abs(x - y) <= tolerance }

    @Test
    fun `it begins as the sharp cover, all but transparent, and is opaque by the cover's edge`() {
        val out = ReflectionBleed.render(cover, width, height, belowRows = 150)
        val lead = ReflectionBleed.leadRows(height)
        assertEquals(width * (lead + 150), out.size)
        assertTrue(out[0] ushr 24 < 8)
        assertTrue(close(out[0], cover[(height - lead) * width], tolerance = 1))
        assertEquals(255, out[lead * width] ushr 24)
    }

    @Test
    fun `without its fade in it is opaque from the first row`() {
        val out = ReflectionBleed.render(cover, width, height, belowRows = 150, fadeIn = false)
        assertEquals(255, out[0] ushr 24)
    }

    @Test
    fun `below the edge it mirrors the cover's bottom, not its top`() {
        val out = ReflectionBleed.render(cover, width, height, belowRows = 150)
        val lead = ReflectionBleed.leadRows(height)
        val firstBelow = out[lead * width + width / 2]
        assertTrue(close(firstBelow, cover[(height - 1) * width + width / 2], tolerance = 24))
        assertTrue(channels(firstBelow)[0] < 40)
    }

    @Test
    fun `the blur grows from nothing and never shrinks`() {
        assertEquals(0f, ReflectionBleed.blurRadius(0, width), 0f)
        val radii = (0 until 200).map { ReflectionBleed.blurRadius(it, width) }
        assertTrue(radii.zipWithNext().all { (a, b) -> b >= a })
        assertTrue(radii.last() > radii[20] * 4)
    }

    @Test
    fun `the far end settles into the cover's tone`() {
        val out = ReflectionBleed.render(cover, width, height, belowRows = 300)
        val tone = ReflectionBleed.tone(cover, width, height)
        assertTrue(close(out[out.size - width / 2], tone, tolerance = 30))
    }

    @Test
    fun `the tone stays dark even for a white cover`() {
        val white = IntArray(width * height) { 0xFFFFFFFF.toInt() }
        val tone = channels(ReflectionBleed.tone(white, width, height))
        assertTrue(tone.all { it in 15..75 })
    }

    @Test
    fun `without its tint the mirror keeps the cover's brightness`() {
        val bright = IntArray(width * height) { 0xFFE0C0A0.toInt() }
        val out = ReflectionBleed.render(bright, width, height, belowRows = 300, style = ReflectionStyle(tint = false))
        assertTrue(close(out[out.size - width / 2], bright[0], tolerance = 2))
    }

    @Test
    fun `the art above the seam stays clear of the mirror but for a sliver`() {
        assertTrue(ReflectionBleed.leadRows(1080) in 1..54)
    }

    @Test
    fun `without its blur the mirror is the cover's own rows`() {
        val out = ReflectionBleed.render(cover, width, height, belowRows = 60, style = ReflectionStyle(tint = false, blur = false))
        val lead = ReflectionBleed.leadRows(height)
        assertTrue(close(out[(lead + 50) * width + 7], cover[(height - 1 - 20) * width + 7], tolerance = 2))
    }
}
