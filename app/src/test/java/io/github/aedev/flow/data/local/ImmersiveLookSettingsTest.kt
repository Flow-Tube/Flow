package io.github.aedev.flow.data.local

import org.junit.Assert.assertEquals
import org.junit.Test

class ImmersiveLookSettingsTest {
    private fun resolved(
        legacyLook: String?,
        legacyFull: Boolean,
    ): Pair<ImmersiveArtworkLook, Boolean> =
        ImmersiveLookSettings.look(null, legacyLook, legacyFull) to ImmersiveLookSettings.shade(null, legacyLook, legacyFull)

    @Test
    fun `each old look and full artwork setting lands on the look that draws the same`() {
        assertEquals(ImmersiveArtworkLook.FADE to true, resolved(null, legacyFull = false))
        assertEquals(ImmersiveArtworkLook.FADE to true, resolved("FILL", legacyFull = false))
        assertEquals(ImmersiveArtworkLook.FILL to true, resolved("FILL", legacyFull = true))
        assertEquals(ImmersiveArtworkLook.WHOLE_COVER to true, resolved("WHOLE_COVER", legacyFull = false))
        assertEquals(ImmersiveArtworkLook.WHOLE_COVER to true, resolved("WHOLE_COVER", legacyFull = true))
        assertEquals(ImmersiveArtworkLook.REFLECTION to true, resolved("REFLECTION", legacyFull = false))
        assertEquals(ImmersiveArtworkLook.REFLECTION to false, resolved("REFLECTION", legacyFull = true))
    }

    @Test
    fun `a saved look and shade win over the old settings`() {
        assertEquals(ImmersiveArtworkLook.AMBIENT, ImmersiveLookSettings.look("AMBIENT", "REFLECTION", legacyFull = true))
        assertEquals(true, ImmersiveLookSettings.shade(true, "REFLECTION", legacyFull = true))
        assertEquals(false, ImmersiveLookSettings.shade(false, null, legacyFull = false))
    }

    @Test
    fun `an unknown saved look falls back to the old settings`() {
        assertEquals(ImmersiveArtworkLook.FADE, ImmersiveLookSettings.look("SQUARE", "FILL", legacyFull = false))
    }

    @Test
    fun `the old moving reflection switch becomes slow until a motion is saved`() {
        assertEquals(ReflectionMotion.SLOW, ReflectionMotion.resolve(null, legacyMoving = true))
        assertEquals(ReflectionMotion.OFF, ReflectionMotion.resolve(null, legacyMoving = false))
        assertEquals(ReflectionMotion.REAL_TIME, ReflectionMotion.resolve("REAL_TIME", legacyMoving = false))
        assertEquals(ReflectionMotion.OFF, ReflectionMotion.resolve("OFF", legacyMoving = true))
    }
}
