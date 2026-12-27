package io.github.aedev.flow.ui.components.musicplayer.lyrics

import android.graphics.RenderEffect
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.LyricsAnimationStyle
import io.github.aedev.flow.data.local.LyricsGlow
import io.github.aedev.flow.data.lyrics.LyricsEntry
import kotlin.math.abs
import kotlin.math.roundToInt

/** Lines this close to the sung one draw through the karaoke canvas, so activation never re-lays out. */
private const val KARAOKE_WINDOW = 1

/** Past this distance the blur no longer changes, so far lines never re-create their effect. */
private const val MAX_BLUR_DISTANCE = 4
private const val ACTIVE_SCALE = 1.05f
private const val INACTIVE_SCALE = 0.92f
private const val BACKGROUND_ALPHA = 0.6f

/** Background vocals of the smooth styles grow in from this size while they fade in. */
private const val BACKGROUND_START_SCALE = 0.8f
private const val BACKGROUND_FADE_IN_MS = 380
private const val BACKGROUND_FADE_OUT_MS = 320

/**
 * How many 4 dp blur steps a line gets: none for the sung line, background vocals, unsynced lyrics or
 * while the user browses (auto-scroll off), so the lines being read stay sharp; more the further away.
 */
internal fun lyricsBlurSteps(
    blurOtherLines: Boolean,
    isSynced: Boolean,
    isActiveLine: Boolean,
    isBackground: Boolean,
    followsSong: Boolean,
    lineDistance: Int,
): Int =
    if (!blurOtherLines || !isSynced || isActiveLine || isBackground || !followsSong) {
        0
    } else {
        lineDistance.coerceAtMost(MAX_BLUR_DISTANCE)
    }

/** How one lyric line is dressed: its size, spacing, colour and alignment, decided by the panel. */
internal class LyricsLineLook(
    val textSize: Float,
    val lineSpacing: Float,
    val accent: Color,
    val align: TextAlign,
    val backdrop: Color?,
) {
    fun withAlign(lineAlign: TextAlign): LyricsLineLook =
        if (lineAlign == align) this else LyricsLineLook(textSize, lineSpacing, accent, lineAlign, backdrop)

    /**
     * The accent at [alpha], blended onto the backdrop up front. Translucent text paints overlapping
     * glyphs twice, which shows as bright seams in joined scripts such as Bengali (#1484).
     */
    fun ink(alpha: Float): Color {
        val translucent = accent.copy(alpha = alpha)
        return backdrop?.let { translucent.compositeOver(it) } ?: translucent
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LyricsLine(
    index: Int,
    item: LyricsEntry,
    isSynced: Boolean,
    isActiveLine: Boolean,
    isPlaying: Boolean,
    syncOffsetMs: Long,
    bgVisible: Boolean,
    positionProvider: () -> Long,
    nextLineTimeMs: Long?,
    look: LyricsLineLook,
    isAutoScrollEnabled: Boolean,
    displayedCurrentLineIndex: Int,
    showTranslation: Boolean,
    romanization: String?,
    romanizationOnly: Boolean,
    motionEnabled: Boolean,
    blurOtherLines: Boolean,
    animationStyle: LyricsAnimationStyle,
    glow: LyricsGlow,
    lookStaggerMs: Int,
    panelActive: Boolean,
    onSizeChanged: (Int) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val motion = MaterialTheme.motionScheme
    val smooth = animationStyle.smoothLines()
    val lineDistance = abs(index - displayedCurrentLineIndex)
    val followsSong = isAutoScrollEnabled && displayedCurrentLineIndex >= 0
    val blurSteps = lyricsBlurSteps(blurOtherLines, isSynced, isActiveLine, item.isBackground, isAutoScrollEnabled, lineDistance)
    val directionText = romanization?.takeIf { romanizationOnly } ?: item.text
    val lineLook = remember(look, directionText) { look.withAlign(lyricLineAlign(look.align, directionText)) }
    val dofBlurRadius by animateFloatAsState(
        targetValue = with(density) { blurSteps * 4.dp.toPx() },
        // Browsing drops the blur at once, so no blurred layer moves under the finger (#2448); it eases back in.
        animationSpec = if (motionEnabled && isAutoScrollEnabled) motion.slowEffectsSpec() else snap(),
        label = "lyricsDofBlur",
    )
    val depthScale by animateFloatAsState(
        targetValue =
            when {
                !smooth -> if (isActiveLine) ACTIVE_SCALE else INACTIVE_SCALE
                else -> ACTIVE_SCALE * smoothLineScale(isSynced, isActiveLine, followsSong, lineDistance)
            },
        // A hidden panel snaps, so nothing animates where it can't be seen.
        animationSpec =
            when {
                !motionEnabled || !panelActive -> snap()
                smooth -> tween(LINE_SCALE_MS + lookStaggerMs * 2, easing = FastOutSlowInEasing)
                else -> motion.defaultSpatialSpec()
            },
        label = "lyricsDepthScale",
    )
    val lineAlpha =
        animateFloatAsState(
            targetValue = lyricsLineAlpha(smooth, isSynced, isActiveLine || item.isBackground, followsSong, lineDistance),
            animationSpec =
                when {
                    !motionEnabled || (smooth && !panelActive) -> snap()
                    smooth -> tween(LINE_FADE_MS + lookStaggerMs, easing = FastOutSlowInEasing)
                    else -> motion.defaultEffectsSpec()
                },
            label = "lyricsLineAlpha",
        )
    // Radii are whole pixels, so an animation re-uses a handful of effects instead of one per frame.
    val blurEffects = remember { HashMap<Int, androidx.compose.ui.graphics.RenderEffect>() }
    val playFromHere = stringResource(R.string.lyrics_play_from_line)
    // Lines grow from their own edge, so a start or end aligned line (a duet side) never scales past the panel.
    val (scaleOrigin, contentAlignment) =
        when (lineLook.align) {
            TextAlign.Left -> TransformOrigin(0f, 0.5f) to AbsoluteAlignment.CenterLeft
            TextAlign.Right -> TransformOrigin(1f, 0.5f) to AbsoluteAlignment.CenterRight
            TextAlign.Start -> TransformOrigin(0f, 0.5f) to Alignment.CenterStart
            TextAlign.End -> TransformOrigin(1f, 0.5f) to Alignment.CenterEnd
            else -> TransformOrigin.Center to Alignment.Center
        }

    val itemModifier =
        modifier
            .fillMaxWidth()
            .onSizeChanged { onSizeChanged(it.height) }
            .graphicsLayer {
                transformOrigin = scaleOrigin
                scaleX = depthScale
                scaleY = depthScale
                val radius = dofBlurRadius.roundToInt()
                renderEffect =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && radius > 0) {
                        blurEffects.getOrPut(radius) {
                            RenderEffect
                                .createBlurEffect(radius.toFloat(), radius.toFloat(), android.graphics.Shader.TileMode.DECAL)
                                .asComposeRenderEffect()
                        }
                    } else {
                        null
                    }
            }.combinedClickable(
                interactionSource = null,
                // Lyric lines are text, not buttons: no pressed layer, the tap just plays from the line (#2147).
                indication = null,
                onClickLabel = if (isSynced) playFromHere else null,
                onClick = onClick,
            ).padding(
                start = 24.dp,
                end = 24.dp,
                top = if (item.isBackground) 0.dp else 12.dp,
                bottom = if (item.isBackground) 2.dp else 12.dp,
            )

    Box(modifier = itemModifier, contentAlignment = contentAlignment) {
        @Composable
        fun LyricContent() {
            LyricBody(
                index = index,
                item = item,
                isSynced = isSynced,
                isActiveLine = isActiveLine,
                isPlaying = isPlaying,
                syncOffsetMs = syncOffsetMs,
                positionProvider = positionProvider,
                nextLineTimeMs = nextLineTimeMs,
                look = lineLook,
                lineDistance = lineDistance,
                lineAlpha = lineAlpha,
                showTranslation = showTranslation,
                romanization = romanization,
                romanizationOnly = romanizationOnly,
                motionEnabled = motionEnabled,
                panelActive = panelActive,
                animationStyle = animationStyle,
                glow = glow,
            )
        }

        if (item.isBackground) {
            AnimatedVisibility(
                visible = bgVisible,
                enter =
                    if (smooth) {
                        fadeIn(tween(BACKGROUND_FADE_IN_MS, easing = LinearOutSlowInEasing)) +
                            scaleIn(motion.slowSpatialSpec(), initialScale = BACKGROUND_START_SCALE, transformOrigin = scaleOrigin)
                    } else {
                        fadeIn(tween(durationMillis = 250, delayMillis = 100))
                    },
                exit =
                    if (smooth) {
                        fadeOut(tween(BACKGROUND_FADE_OUT_MS, easing = FastOutSlowInEasing)) +
                            scaleOut(tween(BACKGROUND_FADE_OUT_MS, easing = FastOutSlowInEasing), BACKGROUND_START_SCALE, scaleOrigin)
                    } else {
                        fadeOut(tween(250))
                    },
            ) {
                LyricContent()
            }
        } else {
            LyricContent()
        }
    }
}

/**
 * The line's text, translation and romanization. [lineAlpha] is read only while drawing in the smooth
 * styles, so their long fade redraws the line without recomposing it; the others read it here as before.
 */
@Composable
private fun LyricBody(
    index: Int,
    item: LyricsEntry,
    isSynced: Boolean,
    isActiveLine: Boolean,
    isPlaying: Boolean,
    syncOffsetMs: Long,
    positionProvider: () -> Long,
    nextLineTimeMs: Long?,
    look: LyricsLineLook,
    lineDistance: Int,
    lineAlpha: State<Float>,
    showTranslation: Boolean,
    romanization: String?,
    romanizationOnly: Boolean,
    motionEnabled: Boolean,
    panelActive: Boolean,
    animationStyle: LyricsAnimationStyle,
    glow: LyricsGlow,
) {
    val smooth = animationStyle.smoothLines()
    val alignment =
        when (look.align) {
            TextAlign.Left -> AbsoluteAlignment.Left
            TextAlign.Right -> AbsoluteAlignment.Right
            TextAlign.Start -> Alignment.Start
            TextAlign.End -> Alignment.End
            else -> Alignment.CenterHorizontally
        }
    // Narrow enough that the active line's scale still ends inside the row.
    Column(modifier = Modifier.fillMaxWidth(1f / ACTIVE_SCALE), horizontalAlignment = alignment) {
        val focusedAlpha =
            when {
                item.isBackground -> BACKGROUND_ALPHA
                smooth -> SMOOTH_UNLIT_ALPHA
                else -> 0.45f
            }
        val accent = look.accent
        val alphaNow: () -> Float = { if (item.isBackground) focusedAlpha else lineAlpha.value }
        // Other styles read the alpha here, as before; the smooth ones only while drawing.
        val composedInk = if (smooth) Color.Unspecified else look.ink(alphaNow())
        val restingInk: () -> Color = { if (smooth) look.ink(alphaNow()) else composedInk }
        val romanizedMain = romanization?.takeIf { romanizationOnly }
        val shownText = romanizedMain ?: item.text
        val mainText = if (item.isBackground) shownText.removePrefix("(").removeSuffix(")") else shownText
        val translation = item.translation?.takeIf { showTranslation && it.isNotBlank() }
        val textSize =
            remember(
                mainText,
                look.textSize,
                item.isBackground,
            ) { adaptiveLyricsTextSize(look.textSize, mainText.length, item.isBackground) }
        val lyricStyle =
            TextStyle(
                fontSize = textSize.sp,
                fontWeight = FontWeight.Bold,
                fontStyle = if (item.isBackground) FontStyle.Italic else FontStyle.Normal,
                lineHeight = (textSize * look.lineSpacing).sp,
                letterSpacing = 0.sp,
                textAlign = look.align,
                fontFamily = MaterialTheme.typography.bodyLarge.fontFamily,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
                lineHeightStyle = LineHeightStyle(alignment = LineHeightStyle.Alignment.Center, trim = LineHeightStyle.Trim.Both),
            )
        val timing = remember(item, mainText, nextLineTimeMs) { lineWordTimings(item, mainText, romanizedMain != null, nextLineTimeMs) }
        val words = timing.words

        if (isSynced && words.isNotEmpty() && (isActiveLine || lineDistance <= KARAOKE_WINDOW)) {
            KaraokeLine(
                text = mainText,
                words = words,
                style = lyricStyle,
                sungColor = accent,
                unsungColor = if (isActiveLine || smooth) look.ink(focusedAlpha) else restingInk(),
                isCurrent = isActiveLine,
                isPlaying = isPlaying,
                isBackground = item.isBackground,
                syncOffsetMs = syncOffsetMs,
                positionProvider = positionProvider,
                motionEnabled = motionEnabled,
                animationStyle = animationStyle,
                glow = glow,
                timingsGuessed = timing.guessed,
                panelActive = panelActive,
                restingInk = if (smooth) restingInk else null,
            )
        } else {
            BasicText(
                text = mainText,
                style = lyricStyle,
                color = if (isActiveLine && !smooth) ColorProducer { accent } else ColorProducer(restingInk),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        val secondaryInk =
            ColorProducer { look.ink(if (isActiveLine) 0.72f else (alphaNow() * 0.78f).coerceIn(0.08f, 0.6f)) }
        val secondaryStyle =
            lyricStyle.copy(
                fontSize = (textSize * 0.52f).coerceAtLeast(15f).sp,
                lineHeight = (textSize * 0.68f).coerceAtLeast(19f).sp,
                fontWeight = FontWeight.SemiBold,
                fontStyle = FontStyle.Normal,
            )
        if (romanization != null && romanizedMain == null) {
            BasicText(
                text = romanization,
                color = secondaryInk,
                style = secondaryStyle.copy(fontStyle = FontStyle.Italic),
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            )
        }
        if (translation != null) {
            BasicText(
                text = translation,
                color = secondaryInk,
                style = secondaryStyle,
                modifier = Modifier.fillMaxWidth().padding(top = 7.dp),
            )
        }
    }
}
