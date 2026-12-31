package io.github.aedev.flow.ui.tv.components

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import io.github.aedev.flow.ui.components.shared.quickactions.QuickActionsHost
import io.github.aedev.flow.ui.screens.player.dialogs.PlayerQueueSheetHost
import io.github.aedev.flow.ui.tv.theme.LocalTvDimens

private val DirectionKeys = setOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight)

/**
 * What the video menus hand off to the TV app: the download menu, and each action's confirmation with its undo.
 * [bottomOffset] keeps the message clear of the mini player.
 */
@Composable
internal fun TvShellMessages(
    snackbarHostState: SnackbarHostState,
    bottomOffset: Dp,
) {
    var showQueue by rememberSaveable { mutableStateOf(false) }
    QuickActionsHost(snackbarHostState, onOpenQueue = { showQueue = true })
    if (showQueue) {
        TvSheetPresenter.Present(onDismiss = { showQueue = false }, onBack = null) {
            PlayerQueueSheetHost(asSidePanel = true, expandedHeight = null, onDismiss = { showQueue = false })
        }
    }
    Box(Modifier.fillMaxSize().padding(bottom = LocalTvDimens.current.overscanVertical + bottomOffset)) {
        SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter)) { data ->
            if (data.visuals.actionLabel == null) Snackbar(data) else TvActionSnackbar(data)
        }
    }
}

/**
 * A message with an action, in a window of its own that takes the remote: the D-pad can't reach the bottom of a page
 * from the middle of a list. OK runs the action, Back closes the message, and an arrow hands the remote back to the page,
 * which keeps its focus underneath.
 */
@Composable
private fun TvActionSnackbar(data: SnackbarData) {
    var holdsRemote by remember(data) { mutableStateOf(true) }
    val requester = remember { FocusRequester() }
    Popup(
        alignment = Alignment.BottomCenter,
        onDismissRequest = data::dismiss,
        properties = PopupProperties(focusable = holdsRemote, dismissOnClickOutside = false),
    ) {
        LaunchedEffect(requester) {
            withFrameNanos {}
            requester.requestFocus()
        }
        Snackbar(
            snackbarData = data,
            modifier =
                Modifier
                    .padding(bottom = SnackbarLift)
                    .onPreviewKeyEvent { event ->
                        if (event.key !in DirectionKeys) return@onPreviewKeyEvent false
                        if (event.type == KeyEventType.KeyDown) holdsRemote = false
                        true
                    }.focusRequester(requester)
                    .focusGroup(),
        )
    }
}

private val SnackbarLift = 4.dp
