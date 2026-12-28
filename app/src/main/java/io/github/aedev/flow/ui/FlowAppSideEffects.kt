package io.github.aedev.flow.ui

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavHostController
import io.github.aedev.flow.data.subscriptions.refreshSubscriptionsAtStartup
import io.github.aedev.flow.player.DeepFlowManager
import io.github.aedev.flow.player.EnhancedMusicPlayerManager
import io.github.aedev.flow.player.SleepTimerManager
import io.github.aedev.flow.service.MusicServiceState
import io.github.aedev.flow.ui.components.layout.navigation.FlowTab
import io.github.aedev.flow.ui.screens.music.sharedMusicPlayerViewModel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

/** App-wide effects with no UI of their own: preference propagation and the global snackbar feeds. */
@Composable
internal fun FlowAppSideEffects(
    snackbarHostState: SnackbarHostState,
    sleepTimerCloseAppOnExpiry: Boolean,
    subscriptionRefreshOnStartup: Boolean,
) {
    val context = LocalContext.current

    // Music the system media controls resumed plays before any music screen exists; the player
    // manager starts with its ViewModel, so start it now for the mini player and queue to show.
    if (remember { MusicServiceState.isRunning }) sharedMusicPlayerViewModel()

    LaunchedEffect(sleepTimerCloseAppOnExpiry) {
        SleepTimerManager.updatePreferredCloseAppOnExpiry(sleepTimerCloseAppOnExpiry)
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(subscriptionRefreshOnStartup, lifecycle) {
        if (!subscriptionRefreshOnStartup) return@LaunchedEffect
        // Not repeatOnLifecycle: leaving the app must not cut off a refresh that is under way.
        lifecycle.currentStateFlow
            .map { it.isAtLeast(Lifecycle.State.STARTED) }
            .distinctUntilChanged()
            .filter { it }
            .collect { refreshSubscriptionsAtStartup(context.applicationContext) }
    }

    LaunchedEffect(snackbarHostState) {
        DeepFlowManager.messages.collectLatest { message ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Short,
            )
        }
    }

    LaunchedEffect(snackbarHostState) {
        EnhancedMusicPlayerManager.playbackWarnings.collectLatest { message ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Long,
            )
        }
    }
}

/** The tab whose pages are showing, read from the whole back stack, so a tab brought back with a page on top still owns it. */
@Composable
internal fun rememberOwnerFlowTab(
    navController: NavHostController,
    defaultTab: FlowTab,
    visibleTabs: List<FlowTab>,
): FlowTab {
    val stack by navController.currentBackStack.collectAsState()
    return remember(stack, visibleTabs, defaultTab) { ownerTab(stack.map { it.flowTab() }, visibleTabs) ?: defaultTab }
}

/** Follows a changed default tab, and leaves Home for the default tab once the user hides Home. */
@Composable
internal fun FlowStartTabEffects(
    navController: NavHostController,
    currentRoute: MutableState<String>,
    defaultTab: FlowTab,
    isHomeNavigationEnabled: Boolean,
    needsOnboarding: Boolean?,
) {
    LaunchedEffect(defaultTab) {
        currentRoute.value = defaultTab.route
    }

    LaunchedEffect(isHomeNavigationEnabled, currentRoute.value, defaultTab, needsOnboarding) {
        if (needsOnboarding == false && !isHomeNavigationEnabled && currentRoute.value == "home") {
            currentRoute.value = defaultTab.route
            navController.navigate(defaultTab.route) {
                popUpTo("home") { inclusive = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }
}
