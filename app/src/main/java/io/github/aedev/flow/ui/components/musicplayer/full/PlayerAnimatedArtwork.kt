package io.github.aedev.flow.ui.components.musicplayer.full

import android.view.LayoutInflater
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import io.github.aedev.flow.R
import io.github.aedev.flow.data.music.artwork.ArtworkLoopQuality
import io.github.aedev.flow.data.music.artwork.LoopVideo
import io.github.aedev.flow.data.music.artwork.musicVideoClipSources
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.ui.screens.music.AnimatedArtworkViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop

/** How long a hidden loop keeps its decoder, so a quick swipe back resumes at once. */
private const val HIDDEN_DECODER_KEEP_MS = 30_000L

/** Long enough for the next song's cover to fade in underneath, so the old song's still never shows. */
private const val NEXT_COVER_WAIT_MS = 500

/** How long after a clip starts its frame is measured for bars. */
private const val BAR_SAMPLE_DELAY_MS = 250L

/** How often, and how many times, a clip that opens on black is looked at again for its bars. */
private const val BAR_RETRY_MS = 500L
private const val BAR_SAMPLE_TRIES = 12

/** How long a held frame outlives the move it was taken for: past the end of the cover's slide. */
private const val MOVE_HOLD_MS = 1_500L

/** The held frame is only seen mid-fade, so a smaller copy is enough. */
private const val HELD_FRAME_MAX_PX = 720f

/**
 * Where the loop shows at its own shape over the [still]: whole, keeping to the top or the [atStart] edge, under
 * [fill] at full width, covering the whole screen for [fillScreen], or centred and faded for [ambient].
 */
@Immutable
internal class WholeLoop(
    val atStart: Boolean,
    val fade: Boolean,
    val still: StillUnderLoop,
    val fill: Boolean = false,
    val fillScreen: Boolean = false,
    val ambient: Boolean = false,
)

/** Set by the art layer that shows the loop whole; elsewhere the loop fills its box. Read where the loop is placed, so it follows a move. */
internal val LocalWholeLoop = compositionLocalOf<WholeLoop?> { null }

/**
 * The [loop] and, for the place it is about to reach or has just left, its [heldFrame]: the frame from the
 * moment before the move, so neither place shows the still cover while the two cross-fade.
 */
@Stable
internal class AnimatedArtwork(
    val loop: @Composable () -> Unit,
    val heldFrame: @Composable () -> Unit,
)

/** The loop for the place that [holds] it, and its held frame for the other one. */
internal fun AnimatedArtwork?.placedAt(holds: Boolean): (@Composable () -> Unit)? = this?.let { if (holds) it.loop else it.heldFrame }

/**
 * The animated artwork for [track], or null while it may not exist: it needs the setting on, a layout
 * that shows it ([allowed]) and the app on screen. Behind a collapsed player, lyrics or the queue it
 * stays on its last frame instead of leaving ([running] false), so nothing changes as they open and
 * close. Lookups only happen while it runs, so a collapsed player never asks for one. [tallSpace] asks
 * for the loop cut for a tall screen, and [shown] fades it out without releasing it. [moveSignal] changes
 * a moment before the loop moves to another place on screen, which keeps its frame for both places.
 */
@Composable
internal fun rememberAnimatedArtwork(
    track: MusicTrack?,
    allowed: Boolean,
    running: Boolean,
    tallSpace: Boolean,
    shown: Boolean,
    moveSignal: Any? = null,
    viewModel: AnimatedArtworkViewModel = hiltViewModel(),
): AnimatedArtwork? {
    val enabled by viewModel.isEnabled.collectAsState()
    val loop by viewModel.loop.collectAsState()
    val quality by viewModel.quality.collectAsState()
    val sources by viewModel.sources.collectAsState()
    val musicVideoOptions by viewModel.musicVideoOptions.collectAsState()
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val mounted = enabled && allowed && lifecycleState.isAtLeast(Lifecycle.State.STARTED)
    val active = mounted && running
    LaunchedEffect(track, active, sources, musicVideoOptions) {
        if (active && track != null) viewModel.load(track, sources, musicVideoOptions) else viewModel.stopLookup()
    }
    if (!mounted) return null
    val video = loop?.videoFor(track?.videoId, tallSpace)
    val hold = remember(viewModel) { LoopFrameHold() }
    val latestMoveSignal by rememberUpdatedState(moveSignal)
    LaunchedEffect(hold) { snapshotFlow { latestMoveSignal }.drop(1).collect { hold.capture() } }
    LaunchedEffect(hold, video) { hold.frame = null }
    LaunchedEffect(hold.frame) {
        if (hold.frame != null) {
            delay(MOVE_HOLD_MS)
            hold.frame = null
        }
    }
    // Movable, so the full-screen cover can take the loop from the player and give it back without restarting it.
    val content =
        remember(viewModel) {
            movableContentOf { shownVideo: LoopVideo?, isRunning: Boolean, isShown: Boolean, loopQuality: ArtworkLoopQuality ->
                AnimatedLoop(shownVideo, isRunning, isShown, loopQuality, viewModel, hold)
            }
        }
    return AnimatedArtwork(
        loop = { content(video, running, shown, quality) },
        heldFrame = { if (shown) HeldFrame(hold, Modifier.fillMaxSize()) },
    )
}

@Composable
private fun AnimatedLoop(
    video: LoopVideo?,
    running: Boolean,
    shown: Boolean,
    quality: ArtworkLoopQuality,
    viewModel: AnimatedArtworkViewModel,
    hold: LoopFrameHold,
) {
    AnimatedContent(
        targetState = video,
        // A new loop fades in by itself on its first frame.
        transitionSpec = {
            (EnterTransition.None togetherWith fadeOut(tween(durationMillis = 300, delayMillis = NEXT_COVER_WAIT_MS))).using(null)
        },
        modifier = Modifier.fillMaxSize(),
        label = "animatedArtworkLoop",
    ) { loopVideo ->
        if (loopVideo != null) {
            PlayerAnimatedArtwork(
                video = loopVideo,
                running = running,
                shown = shown,
                quality = quality,
                dataSourceFactory = viewModel.dataSourceFactory,
                musicVideoDataSourceFactory = viewModel.musicVideoDataSourceFactory,
                onFailed = viewModel::onLoopFailed,
                hold = hold,
                // The next song's cover fades in under a loop on its way out.
                leaving = loopVideo != video,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * An album's motion artwork, or a song's Canvas, looping over its cover. It has a muted player of its own that never
 * takes audio focus, fades in on its first frame, and is released when it leaves composition. It
 * keeps moving while the song is paused and holds its frame while not [running], and it only starts
 * loading once it runs. A paused player still wakes every second, so after a while hidden it stops
 * and frees its decoder; the view keeps showing the frame. [shown] hides it without tearing it down,
 * as during an artwork swipe. [quality] caps how sharp an Apple loop it fetches; a Canvas has one size.
 * A music video plays its clips one after another through [musicVideoDataSourceFactory], then starts over.
 * It lays [hold]'s frame underneath, where it shows only while a move to another place leaves the view
 * blank, until the new surface draws.
 */
@OptIn(UnstableApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PlayerAnimatedArtwork(
    video: LoopVideo,
    running: Boolean,
    shown: Boolean,
    quality: ArtworkLoopQuality,
    dataSourceFactory: DataSource.Factory,
    onFailed: (errorCode: Int) -> Unit,
    modifier: Modifier = Modifier,
    musicVideoDataSourceFactory: DataSource.Factory? = null,
    hold: LoopFrameHold? = null,
    leaving: Boolean = false,
) {
    val context = LocalContext.current
    val reportFailure by rememberUpdatedState(onFailed)
    var hasFrame by remember(video) { mutableStateOf(false) }
    var aspect by remember(video) { mutableFloatStateOf(0f) }
    var videoSize by remember(video) { mutableStateOf(VideoSize.UNKNOWN) }
    val letterbox = remember(video) { LetterboxProbe() }
    // Shown without its bars: the box takes the picture's own shape, and a zoom pushes the bars past its edges.
    val shownAspect = if (letterbox.bar > 0f) aspect / (1f - 2f * letterbox.bar) else aspect
    val whole = LocalWholeLoop.current
    val player =
        remember(dataSourceFactory) {
            ExoPlayer
                .Builder(context)
                .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
                .build()
                .apply {
                    repeatMode = Player.REPEAT_MODE_ONE
                    volume = 0f
                    trackSelectionParameters =
                        trackSelectionParameters
                            .buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                            .build()
                }
        }
    DisposableEffect(player) { onDispose { player.release() } }
    SideEffect { hold?.drawn = hasFrame }
    LocalReflectionFrames.current?.let { frames ->
        ReflectionSampling(frames, video, running && hasFrame && shown && !leaving, bar = { letterbox.bar }) { letterbox.view }
    }

    DisposableEffect(player, video) {
        val listener =
            object : Player.Listener {
                override fun onRenderedFirstFrame() {
                    hasFrame = true
                    measureBars()
                }

                override fun onMediaItemTransition(
                    mediaItem: MediaItem?,
                    reason: Int,
                ) = measureBars()

                override fun onVideoSizeChanged(size: VideoSize) {
                    if (size.width > 0 && size.height > 0) {
                        aspect = size.width * size.pixelWidthHeightRatio / size.height
                        videoSize = size
                    }
                }

                // Each clip once, a moment after it starts so its own picture is on the surface. Many music videos
                // open on black, which can't show the bars, so it tries again until the picture comes in.
                private fun measureBars() {
                    if (video.musicVideo == null || !hasFrame) return
                    val clip = player.currentMediaItemIndex
                    val attempt =
                        object : Runnable {
                            var tries = 0

                            override fun run() {
                                if (player.currentMediaItemIndex != clip || letterbox.sample(clip)) return
                                if (++tries < BAR_SAMPLE_TRIES) letterbox.view?.postDelayed(this, BAR_RETRY_MS)
                            }
                        }
                    letterbox.view?.postDelayed(attempt, BAR_SAMPLE_DELAY_MS)
                }

                override fun onPlayerError(error: PlaybackException) = reportFailure(error.errorCode)
            }
        player.addListener(listener)
        val clips = video.musicVideo
        if (clips != null && musicVideoDataSourceFactory != null) {
            player.repeatMode = Player.REPEAT_MODE_ALL
            player.setMediaSources(musicVideoClipSources(musicVideoDataSourceFactory, clips))
        } else {
            player.repeatMode = Player.REPEAT_MODE_ONE
            player.setMediaItem(
                MediaItem
                    .Builder()
                    .setUri(video.url)
                    .setMimeType(if (video.isCanvas) MimeTypes.VIDEO_MP4 else MimeTypes.APPLICATION_M3U8)
                    .build(),
            )
        }
        onDispose { player.removeListener(listener) }
    }
    LaunchedEffect(player, running) {
        player.playWhenReady = running
        if (running) {
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
        } else {
            delay(HIDDEN_DECODER_KEEP_MS)
            player.stop()
        }
    }
    val alphaState =
        animateFloatAsState(
            targetValue = if (hasFrame && shown) 1f else 0f,
            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
            label = "animatedArtworkAlpha",
        )
    val alpha by alphaState
    val fadedIn by remember(alphaState) { derivedStateOf { alphaState.value >= 1f } }
    whole?.still?.let { still ->
        val covers = fadedIn && shown && !leaving
        DisposableEffect(still, video, covers) {
            if (covers) still.cover(video)
            onDispose { still.uncover(video) }
        }
    }

    BoxWithConstraints(modifier = modifier) {
        val widthPx = constraints.maxWidth
        val heightPx = constraints.maxHeight
        LaunchedEffect(player, widthPx, heightPx, quality, video.hasOneSize) {
            val bounded = widthPx != Constraints.Infinity && heightPx != Constraints.Infinity
            player.trackSelectionParameters =
                player.trackSelectionParameters
                    .buildUpon()
                    .apply {
                        // Auto takes the smallest variant that covers this box: a larger one would only cost data.
                        if (quality.followsViewport && bounded && !video.hasOneSize) {
                            setViewportSize(widthPx, heightPx, false)
                        } else {
                            clearViewportSizeConstraints()
                        }
                    }.setMaxVideoSize(if (video.hasOneSize) Int.MAX_VALUE else quality.maxWidth, Int.MAX_VALUE)
                    .build()
        }
        val loopRect =
            whole?.let {
                when {
                    it.ambient -> ImmersiveArtGeometry.ambientRect(widthPx, heightPx, shownAspect)
                    it.fill -> ImmersiveArtGeometry.fillLoopRect(widthPx, heightPx, shownAspect, it.fillScreen, it.atStart)
                    else -> ImmersiveArtGeometry.wholeLoopRect(widthPx, heightPx, shownAspect, it.atStart)
                }
            }
        val loopBox =
            when {
                whole == null || loopRect == null -> Modifier.fillMaxSize()
                whole.ambient -> Modifier.placedIn(loopRect, whole).ambientFade()
                else -> Modifier.placedIn(loopRect, whole)
            }
        if (hold != null) HeldFrame(hold, loopBox.graphicsLayer { this.alpha = alpha })
        AndroidView(
            factory = { viewContext ->
                // A TextureView, unlike a SurfaceView, fades and clips with the artwork around it.
                (LayoutInflater.from(viewContext).inflate(R.layout.video_player_view, null) as PlayerView).apply {
                    layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    setKeepContentOnPlayerReset(true)
                    artworkDisplayMode = PlayerView.ARTWORK_DISPLAY_MODE_OFF
                    setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                    subtitleView?.visibility = View.GONE
                    this.player = player
                    hold?.view = this
                    letterbox.view = this
                }
            },
            onRelease = {
                it.player = null
                hold?.view = null
                letterbox.view = null
            },
            modifier =
                loopBox.clipToBounds().graphicsLayer {
                    this.alpha = alpha
                    val zoom =
                        LetterboxTrim.extraScale(
                            size.width,
                            size.height,
                            videoSize.width * videoSize.pixelWidthHeightRatio,
                            videoSize.height.toFloat(),
                            letterbox.bar,
                        )
                    scaleX = zoom
                    scaleY = zoom
                },
        )
    }
}

/** Sized and placed at [rect] of the parent, fading out at its own edge the way the still does. */
private fun Modifier.placedIn(
    rect: IntRect,
    whole: WholeLoop,
): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(Constraints.fixed(rect.width, rect.height))
        layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(rect.left, rect.top) }
    }.then(if (whole.fade) Modifier.immersiveFade(whole.atStart, whole = !whole.fill) else Modifier)

/** A copy of the loop's frame, taken before it moves: a TextureView draws nothing from detach until its new surface gets a frame. */
@Stable
internal class LoopFrameHold {
    var view: PlayerView? = null
    var drawn = false
    var frame by mutableStateOf<ImageBitmap?>(null)

    fun capture() {
        val texture = view?.videoSurfaceView as? TextureView ?: return
        if (!drawn || !texture.isAvailable || texture.width == 0 || texture.height == 0) return
        val scale = minOf(1f, HELD_FRAME_MAX_PX / maxOf(texture.width, texture.height))
        frame = texture.getBitmap((texture.width * scale).toInt(), (texture.height * scale).toInt())?.asImageBitmap()
    }
}

@Composable
private fun HeldFrame(
    hold: LoopFrameHold,
    modifier: Modifier,
) {
    val frame = hold.frame ?: return
    Image(bitmap = frame, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
}
