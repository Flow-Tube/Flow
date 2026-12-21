package io.github.aedev.flow.data.local

/**
 * The Immersive look and Shade switch, worked out from the Look and Full artwork settings they replaced until they are
 * first saved (#2439). Full artwork was "cover the screen" under Fill and "no shade" under Reflection, so the default
 * Fill becomes Fade, which draws the same, and Fill with Full artwork stays Fill. Those keys stay declared, so a synced
 * device on an older version keeps its own look.
 */
object ImmersiveLookSettings {
    fun look(
        stored: String?,
        legacyLook: String?,
        legacyFull: Boolean,
    ): ImmersiveArtworkLook {
        ImmersiveArtworkLook.entries.firstOrNull { it.name == stored }?.let { return it }
        return when (val legacy = ImmersiveArtworkLook.fromStored(legacyLook)) {
            ImmersiveArtworkLook.FILL -> if (legacyFull) ImmersiveArtworkLook.FILL else ImmersiveArtworkLook.FADE
            else -> legacy
        }
    }

    fun shade(
        stored: Boolean?,
        legacyLook: String?,
        legacyFull: Boolean,
    ): Boolean = stored ?: !(legacyFull && ImmersiveArtworkLook.fromStored(legacyLook) == ImmersiveArtworkLook.REFLECTION)
}
