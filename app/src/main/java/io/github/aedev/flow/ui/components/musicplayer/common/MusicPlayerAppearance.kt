package io.github.aedev.flow.ui.components.musicplayer.common

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import io.github.aedev.flow.data.local.ImmersiveArtworkLook
import io.github.aedev.flow.data.local.ImmersiveBehindArt
import io.github.aedev.flow.data.local.LyricsBackdrop
import io.github.aedev.flow.data.local.LyricsColour
import io.github.aedev.flow.data.local.MusicButtonStyle
import io.github.aedev.flow.data.local.MusicCoverTap
import io.github.aedev.flow.data.local.MusicPlainControlColors
import io.github.aedev.flow.data.local.MusicPlayerBackgroundStyle
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.PlayerRowButton
import io.github.aedev.flow.data.local.ReflectionMotion
import io.github.aedev.flow.data.local.defaultPlayerRowButtons
import io.github.aedev.flow.ui.components.shared.MediaPalette
import io.github.aedev.flow.ui.components.shared.rememberMediaPalette

/** How Immersive Artwork draws: its [look], and whether a [shade] darkens the art behind the controls. */
@Immutable
data class ImmersiveArt(
    val look: ImmersiveArtworkLook = ImmersiveArtworkLook.FADE,
    val shade: Boolean = true,
    val behind: ImmersiveBehindArt = ImmersiveBehindArt.BLUR,
    val reflectionMotion: ReflectionMotion = ReflectionMotion.OFF,
    val reflectionBlur: Boolean = true,
)

/** How the transport draws: Modern's [split] buttons, or Classic's [plainPlay] button with no shape behind it. */
@Immutable
internal class MusicTransport(
    val split: Boolean = false,
    val plainPlay: Boolean = false,
)

/**
 * How the full music player looks for the track on show: the cover's palette, the background style
 * and its colours, the player's own scheme and the scheme its controls draw with.
 */
@Immutable
internal class MusicPlayerAppearance(
    val palette: MediaPalette,
    val backdrop: PlayerBackdropColors,
    val backgroundStyle: MusicPlayerBackgroundStyle,
    val hideArtwork: Boolean,
    val rowButtons: List<PlayerRowButton>,
    val transport: MusicTransport,
    val buttonStyle: MusicButtonStyle,
    val inPlaceLyrics: InPlaceLyricsSettings,
    val lyricsBackdrop: LyricsBackdrop,
    val lyricsColour: LyricsColour,
    val immersiveArt: ImmersiveArt,
    val lyricLine: Boolean,
    val hideTitle: Boolean,
    val accentTitle: Boolean,
    val coverTap: MusicCoverTap,
    val keepScreenOn: Boolean,
    val playerScheme: ColorScheme,
    val controlScheme: ColorScheme,
)

/** The user's in-place lyrics switch: lyrics in the cover's place on a phone. */
@Immutable
internal data class InPlaceLyricsSettings(
    val onCover: Boolean = false,
)

/**
 * Read once per player host from the user's player settings and the artwork at [thumbnailUrl].
 * [style] replaces the chosen background style for a surface that always draws one look.
 */
@Composable
internal fun rememberMusicPlayerAppearance(
    thumbnailUrl: String?,
    style: MusicPlayerBackgroundStyle? = null,
): MusicPlayerAppearance {
    val context = LocalContext.current
    val playerPreferences = remember { PlayerPreferences(context) }
    val chosenStyle by playerPreferences.musicPlayerBackgroundStyle.collectAsState(
        initial = MusicPlayerBackgroundStyle.BLUR_GRADIENT,
    )
    val backgroundStyle = style ?: chosenStyle
    val hideArtwork by playerPreferences.hideMusicPlayerArtwork.collectAsState(initial = false)
    val rowButtons by playerPreferences.musicPlayerButtons.collectAsState(initial = defaultPlayerRowButtons(sleepTimerButton = false))
    val splitTransport by playerPreferences.musicSplitTransport.collectAsState(initial = true)
    val plainPlay by playerPreferences.musicClassicPlainPlay.collectAsState(initial = false)
    val buttonStyle by playerPreferences.musicButtonStyle.collectAsState(initial = MusicButtonStyle.MODERN)
    val lyricsOnCover by playerPreferences.immersiveLyricsOnCover.collectAsState(initial = false)
    val lyricsBackdrop by playerPreferences.musicLyricsBackdrop.collectAsState(initial = LyricsBackdrop.HIDE_ART)
    val lyricsColour by playerPreferences.musicLyricsColour.collectAsState(initial = LyricsColour.ARTWORK)
    val immersiveLook by playerPreferences.immersiveArtworkLook.collectAsState(initial = ImmersiveArtworkLook.FADE)
    val immersiveShade by playerPreferences.immersiveShade.collectAsState(initial = true)
    val behindArt by playerPreferences.immersiveBehindArt.collectAsState(initial = ImmersiveBehindArt.BLUR)
    val reflectionMotion by playerPreferences.immersiveReflectionMotion.collectAsState(initial = ReflectionMotion.OFF)
    val reflectionBlur by playerPreferences.immersiveReflectionBlur.collectAsState(initial = true)
    val lyricLine by playerPreferences.musicPlayerLyricLine.collectAsState(initial = false)
    val hideTitle by playerPreferences.musicPlayerHideTitle.collectAsState(initial = false)
    val accentTitle by playerPreferences.musicPlayerAccentTitle.collectAsState(initial = false)
    val coverTap by playerPreferences.musicCoverTap.collectAsState(initial = MusicCoverTap.FULLSCREEN)
    val keepScreenOn by playerPreferences.musicKeepScreenOn.collectAsState(initial = true)
    val followLightTheme by playerPreferences.musicPlayerFollowLightTheme.collectAsState(initial = false)
    val palette = rememberMediaPalette(thumbnailUrl)
    val lightPlayer = musicPlayerTurnsLight(backgroundStyle, followLightTheme, MaterialTheme.colorScheme.surface)
    val playerScheme = rememberMusicPlayerColorScheme(palette, backgroundStyle, lightPlayer)
    val backdrop = remember(palette, lightPlayer) { playerBackdropColors(palette.base, palette.accent, lightPlayer) }
    val artworkControlColors by playerPreferences.musicArtworkControlColors.collectAsState(initial = true)
    val plainControlColors by playerPreferences.musicPlainControlColors.collectAsState(initial = MusicPlainControlColors.MONOCHROME)
    val controlScheme =
        rememberMusicControlColorScheme(playerScheme, MaterialTheme.colorScheme, artworkControlColors, plainControlColors)
    return MusicPlayerAppearance(
        palette = palette,
        backdrop = backdrop,
        backgroundStyle = backgroundStyle,
        hideArtwork = hideArtwork,
        rowButtons = rowButtons,
        transport = MusicTransport(split = splitTransport, plainPlay = plainPlay),
        buttonStyle = buttonStyle,
        inPlaceLyrics = InPlaceLyricsSettings(lyricsOnCover),
        lyricsBackdrop = lyricsBackdrop,
        lyricsColour = lyricsColour,
        immersiveArt = ImmersiveArt(immersiveLook, immersiveShade, behindArt, reflectionMotion, reflectionBlur),
        lyricLine = lyricLine,
        hideTitle = hideTitle,
        accentTitle = accentTitle,
        coverTap = coverTap,
        keepScreenOn = keepScreenOn,
        playerScheme = playerScheme,
        controlScheme = controlScheme,
    )
}

/**
 * The colour sung lyrics take for [colour]: the player's accent, which follows the artwork, the [controlScheme]'s
 * accent, or the player's plain text colour.
 */
internal fun lyricsAccentColor(
    colour: LyricsColour,
    playerScheme: ColorScheme,
    controlScheme: ColorScheme,
): Color =
    when (colour) {
        LyricsColour.ARTWORK -> playerScheme.primary
        LyricsColour.CONTROLS -> controlScheme.primary
        LyricsColour.NEUTRAL -> playerScheme.onSurface
    }

/** Whether the transport draws as a split button, for a host that reads nothing else of the player's look. */
@Composable
internal fun rememberSplitTransport(): Boolean {
    val context = LocalContext.current
    val preferences = remember(context) { PlayerPreferences(context) }
    val split by preferences.musicSplitTransport.collectAsState(initial = true)
    return split
}
