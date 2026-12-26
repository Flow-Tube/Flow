package io.github.aedev.flow.ui.screens.player.state

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import io.github.aedev.flow.R
import io.github.aedev.flow.ui.components.shared.CommentSortFilter
import io.github.aedev.flow.ui.components.shared.CommentThreadState
import io.github.aedev.flow.ui.components.videoplayer.overlay.ChapterSkipFeedback
import io.github.aedev.flow.ui.components.videoplayer.settings.PlayerSettingsPage
import io.github.aedev.flow.ui.components.videoplayer.subtitle.SubtitleStyle
import io.github.aedev.flow.ui.components.videoplayer.surface.VideoFrameSource

// Every property is snapshot state, so composables taking this instance can skip on identity.
@Stable
class PlayerScreenState(
    private val commentsPlace: CommentsPlace = CommentsPlace(),
) {
    internal val relatedFocus = PlayerRelatedFocus()
    val videoFrames = VideoFrameSource()

    // UI Visibility States
    var showControls by mutableStateOf(true)
    var showStatsForNerds by mutableStateOf(false)
    var isTouchLocked by mutableStateOf(false)
    var lockOverlayRevealSignal by mutableIntStateOf(0)
    private var fullscreenShown by mutableStateOf(false)
    internal var openedForTabletop by mutableStateOf(false)
        private set

    // Every way in or out of fullscreen goes through here, so the button's choice lasts one session.
    var isFullscreen: Boolean
        get() = fullscreenShown
        set(value) {
            if (value != fullscreenShown) resizeModeOverride = null
            fullscreenShown = value
            openedForTabletop = false
        }
    var isFullscreenPortrait by mutableStateOf(false)
    var lastInteractionTimestamp by mutableLongStateOf(System.currentTimeMillis())

    var isScrubbing by mutableStateOf(false)

    var isSeekDragging by mutableStateOf(false)
    var isSeekCancelArmed by mutableStateOf(false)
    var seekDragTargetMs by mutableLongStateOf(0L)
    var seekDragDeltaMs by mutableLongStateOf(0L)

    // Playback Position
    var currentPosition by mutableLongStateOf(0L)
    var bufferedPosition by mutableLongStateOf(0L)
    var duration by mutableLongStateOf(0L)

    // Sheets, panels and dialogs (exactly one at a time)
    internal var activeSheet by mutableStateOf<PlayerSheet>(PlayerSheet.None)

    // The tablet side column's own show/hide toggle, not a sheet: it survives a sheet dismissal.
    // Closed until tapped, because an open column is a running poll (#1042).
    var showLiveChatPanel by mutableStateOf(false)

    // The tablet side pane's resting comments, once closed, stay closed for the next videos too:
    // autoplay bringing them back was the same complaint (#2659). The Comments card still opens them.
    var sidePaneCommentsClosed by mutableStateOf(false)

    var commentSortFilter: CommentSortFilter
        get() = commentsPlace.sort
        set(value) {
            commentsPlace.sort = value
        }

    val commentsListState: LazyListState get() = commentsPlace.listState
    val commentThreads: CommentThreadState get() = commentsPlace.threads

    // Written by the host from the player sheet's settled anchor; the comments sheet outlives a collapse.
    var isPlayerExpanded by mutableStateOf(true)

    // Gesture States
    var brightnessLevel by mutableFloatStateOf(0.5f)
    var volumeLevel by mutableFloatStateOf(0.5f)
    var showBrightnessOverlay by mutableStateOf(false)
    var showVolumeOverlay by mutableStateOf(false)
    var showSpeedSwipeOverlay by mutableStateOf(false)
    var speedSwipeLevel by mutableFloatStateOf(1.0f)

    /** The speed read-out sits in the middle for a two-finger swipe, which has no thumb side to stay clear of. */
    var speedSwipeCentred by mutableStateOf(false)

    // Seek Animation States
    var showSeekForwardAnimation by mutableStateOf(false)
    var seekAccumulation by mutableIntStateOf(10)
    var showSeekBackAnimation by mutableStateOf(false)
    internal var chapterSkip by mutableStateOf<ChapterSkipFeedback?>(null)
    var showChapterSkip by mutableStateOf(false)

    /** A tap just lifted and the double-tap timeout is still running. */
    var isTapWindowOpen by mutableStateOf(false)

    // Subtitle States
    var subtitleStyle by mutableStateOf(SubtitleStyle())

    // The caption track the transcript is read from. Separate from the subtitle choice: reading
    // a transcript in another language should not put that language on top of the video.
    var selectedTranscriptUrl by mutableStateOf<String?>(null)

    /** The fullscreen button's pick for this fullscreen session; null follows the settings. */
    var resizeModeOverride by mutableStateOf<Int?>(null)

    /** False once the fullscreen button has picked Fill or Zoom. */
    val fitChosen: Boolean get() = resizeModeOverride.let { it == null || it == PlayerResizeMode.FIT }

    /** The resize mode the stage last drew with, for the surfaces outside it that switch it. */
    var resizeModeOnScreen by mutableIntStateOf(PlayerResizeMode.FIT)

    // Pinch-to-Zoom State
    var zoomScale by mutableFloatStateOf(1f)
    var zoomOffsetX by mutableFloatStateOf(0f)
    var zoomOffsetY by mutableFloatStateOf(0f)
    var showZoomIndicator by mutableStateOf(false)
    var zoomIndicatorSequence by mutableIntStateOf(0)
    var exitDragOffsetY by mutableFloatStateOf(0f)

    /** True while a pinch rests on the exact scale at which the video fills the view. */
    var isZoomAtFill by mutableStateOf(false)

    /** A resize switch the zoom read-out names in place of the scale, until the next pinch moves it. */
    var zoomIndicatorLabel by mutableStateOf<Int?>(null)

    /** True while the read-out names the fullscreen button's pick; the controls holding that button stay up. */
    var zoomIndicatorFromButton by mutableStateOf(false)

    // How far a swipe up has pulled the more videos row in before it commits to opening.
    var moreVideosDragY by mutableFloatStateOf(0f)

    // Speed Control
    var isSpeedBoostActive by mutableStateOf(false)
    var normalSpeed by mutableFloatStateOf(1.0f)
    var boostSpeed by mutableFloatStateOf(2.0f)

    // Shorts/Music Prompt
    var showShortsPrompt by mutableStateOf(false)
    var hasShownShortsPrompt by mutableStateOf(false)

    fun resetForNewVideo(videoId: String) {
        lastInteractionTimestamp = System.currentTimeMillis()
        showControls = true
        isScrubbing = false
        isSeekDragging = false
        isSeekCancelArmed = false
        seekDragTargetMs = 0L
        seekDragDeltaMs = 0L
        isFullscreenPortrait = false
        isTouchLocked = false
        lockOverlayRevealSignal = 0
        currentPosition = 0L
        duration = 0L
        commentsPlace.resetFor(videoId)
        selectedTranscriptUrl = null
        showBrightnessOverlay = false
        showVolumeOverlay = false
        showSpeedSwipeOverlay = false
        showSeekBackAnimation = false
        showSeekForwardAnimation = false
        chapterSkip = null
        showChapterSkip = false
        hasShownShortsPrompt = false
        showShortsPrompt = false
        activeSheet = PlayerSheet.None
        showLiveChatPanel = false
        zoomScale = 1f
        zoomOffsetX = 0f
        zoomOffsetY = 0f
        showZoomIndicator = false
        zoomIndicatorSequence = 0
        zoomIndicatorLabel = null
        zoomIndicatorFromButton = false
        exitDragOffsetY = 0f
        moreVideosDragY = 0f
    }

    fun changeCommentSort(filter: CommentSortFilter) {
        if (filter == commentSortFilter) return
        commentSortFilter = filter
        commentsPlace.resetScroll()
    }

    /** Opens the comments of [videoId] on its Saved chip. */
    internal fun openSavedComments(videoId: String) {
        commentsPlace.resetFor(videoId)
        changeCommentSort(CommentSortFilter.SAVED)
        open(PlayerSheet.Comments())
    }

    internal fun open(sheet: PlayerSheet) {
        activeSheet = sheet
    }

    internal fun closeSheet() {
        activeSheet = PlayerSheet.None
    }

    internal val isSettingsOpen: Boolean
        get() = activeSheet is PlayerSheet.Settings

    internal val settingsPage: PlayerSettingsPage
        get() = (activeSheet as? PlayerSheet.Settings)?.page ?: PlayerSettingsPage.Main

    /**
     * Re-anchoring the player — collapsing it, entering or leaving fullscreen — drops whatever it
     * had raised over the stage. Now that [activeSheet] holds a single surface this closes *every*
     * sheet: the sleep timer, download, cast and quick-action dialogs that the previous
     * eighteen-boolean state deliberately left standing cannot survive an exclusive state.
     */
    fun dismissMediaSheets() {
        closeSheet()
    }

    fun cycleResizeMode(current: Int) {
        val next = PlayerResizeMode.next(current)
        resizeModeOverride = next
        // Only a fitted picture may sit smaller than the view; a zoom in is kept across modes.
        if (zoomScale < 1f) {
            zoomScale = 1f
            zoomOffsetX = 0f
            zoomOffsetY = 0f
        }
        announceZoom(resizeModeLabel(next), fromButton = true)
    }

    /** A pinch switched the picture to [mode], which draws it unzoomed. */
    fun pinchToResizeMode(mode: Int) {
        resizeModeOverride = mode
        zoomScale = 1f
        zoomOffsetX = 0f
        zoomOffsetY = 0f
        isZoomAtFill = false
        announceZoom(if (mode == PlayerResizeMode.FIT) R.string.player_zoom_original else R.string.player_zoomed_to_fill)
    }

    private fun announceZoom(
        label: Int,
        fromButton: Boolean = false,
    ) {
        zoomIndicatorLabel = label
        zoomIndicatorFromButton = fromButton
        showZoomIndicator = true
        zoomIndicatorSequence += 1
    }

    fun toggleFullscreen() {
        isFullscreenPortrait = false
        isFullscreen = !isFullscreen
    }

    /** Unfolding undoes only an automatic entry, never the viewer's own fullscreen choice. */
    internal fun followTabletop(active: Boolean) {
        if (active && !isFullscreen) {
            isFullscreen = true
            openedForTabletop = true
        } else if (!active && openedForTabletop) {
            isFullscreen = false
        }
    }

    fun onInteraction() {
        lastInteractionTimestamp = System.currentTimeMillis()
    }

    fun revealLockOverlay() {
        lockOverlayRevealSignal++
    }

    fun playbackFraction(): Float = if (duration > 0) (currentPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f
}

@Composable
fun rememberPlayerScreenState(commentsPlace: CommentsPlace = remember { CommentsPlace() }): PlayerScreenState =
    remember(commentsPlace) { PlayerScreenState(commentsPlace) }

internal fun transcriptTrackUrl(
    playerState: io.github.aedev.flow.player.EnhancedPlayerState,
    screenState: PlayerScreenState,
    prefs: VideoPlayerPreferencesState,
    appLanguage: String?,
): String? =
    TranscriptTrackChoice
        .pick(
            tracks = playerState.availableSubtitles,
            pickedUrl = screenState.selectedTranscriptUrl,
            showingUrl = playerState.selectedSubtitleUrl,
            rememberedLanguage = prefs.transcriptLanguage,
            subtitleLanguage = prefs.preferredSubtitleLanguage,
            appLanguage = appLanguage,
        )?.url

internal fun hasTranscriptTrack(playerState: io.github.aedev.flow.player.EnhancedPlayerState): Boolean =
    playerState.availableSubtitles.any(TranscriptTrackChoice::isReadable)
