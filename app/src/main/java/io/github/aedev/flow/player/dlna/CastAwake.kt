package io.github.aedev.flow.player.dlna

/**
 * When the phone stays awake for a renderer: it sends each next song itself when one ends and relays the
 * audio through its proxy, so a song playing or loading there needs it awake, as a song playing here does.
 */
internal object CastAwake {
    fun staysAwake(
        attached: Boolean,
        playing: Boolean,
        loading: Boolean,
    ): Boolean = attached && (playing || loading)
}
