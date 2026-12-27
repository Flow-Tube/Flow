package io.github.aedev.flow.data.music.artwork

/** Where the music player's animated artwork can come from. */
enum class ArtworkSource {
    /** Apple Music's album loops. */
    APPLE_MUSIC,

    /** Spotify's per-song Canvas, matched by the artwork service. */
    SPOTIFY_CANVAS,

    /** Clips of the song's official YouTube music video. */
    MUSIC_VIDEO,
}

/** One place in the ranked list of artwork sources, switched on or off. */
data class RankedArtworkSource(
    val source: ArtworkSource,
    val enabled: Boolean,
)

/** The sources to ask, in order, until one has a loop. */
val List<RankedArtworkSource>.enabledSources: List<ArtworkSource> get() = filter { it.enabled }.map { it.source }

/**
 * The ranked artwork sources, stored as `NAME:1,NAME:0` in the order they are asked. Before the list existed, a
 * single source choice, a Canvas-first switch and a music video switch said the same; those are read while the
 * list was never saved, so nobody's choice changes.
 */
internal object ArtworkSourceOrder {
    private const val LEGACY_APPLE = "APPLE_MUSIC"
    private const val LEGACY_CANVAS = "SPOTIFY_CANVAS"
    private const val LEGACY_BOTH = "BOTH"

    val Default: List<RankedArtworkSource> = fromLegacy(source = null, canvasFirst = false, musicVideo = false)

    fun encode(sources: List<RankedArtworkSource>): String = sources.joinToString(",") { "${it.source.name}:${if (it.enabled) 1 else 0}" }

    fun resolve(
        stored: String?,
        legacySource: String?,
        legacyCanvasFirst: Boolean,
        legacyMusicVideo: Boolean,
    ): List<RankedArtworkSource> = stored?.let(::decode) ?: fromLegacy(legacySource, legacyCanvasFirst, legacyMusicVideo)

    /** Unknown names and repeats are dropped, and a source missing from the list joins the end, off. */
    fun decode(stored: String): List<RankedArtworkSource>? {
        val parsed =
            stored
                .split(',')
                .mapNotNull { part ->
                    val name = part.substringBefore(':')
                    val source = ArtworkSource.entries.firstOrNull { it.name == name } ?: return@mapNotNull null
                    RankedArtworkSource(source, part.substringAfter(':', "1") == "1")
                }.distinctBy { it.source }
        if (parsed.isEmpty()) return null
        val missing = ArtworkSource.entries.filter { source -> parsed.none { it.source == source } }
        return parsed + missing.map { RankedArtworkSource(it, enabled = false) }
    }

    private fun fromLegacy(
        source: String?,
        canvasFirst: Boolean,
        musicVideo: Boolean,
    ): List<RankedArtworkSource> {
        val canvas = source == LEGACY_CANVAS || source == LEGACY_BOTH
        val canvasLeads = source == LEGACY_CANVAS || (source == LEGACY_BOTH && canvasFirst)
        val services =
            listOf(
                RankedArtworkSource(ArtworkSource.APPLE_MUSIC, enabled = source != LEGACY_CANVAS),
                RankedArtworkSource(ArtworkSource.SPOTIFY_CANVAS, enabled = canvas),
            )
        return (if (canvasLeads) services.reversed() else services) + RankedArtworkSource(ArtworkSource.MUSIC_VIDEO, musicVideo)
    }
}
