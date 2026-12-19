package io.github.aedev.flow.ui

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import io.github.aedev.flow.R
import io.github.aedev.flow.data.shorts.queue.ShortsQueueSource
import io.github.aedev.flow.ui.components.layout.navigation.DOWNLOADS_ROUTE
import io.github.aedev.flow.ui.components.layout.navigation.DOWNLOADS_TAB_ROUTE
import io.github.aedev.flow.utils.NetworkConnectivityObserver
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * Suspends until the NavHost has set its graph. The NavHost is composed only once the onboarding
 * check resolves, so a fresh activity has a window where navigate() throws (#1079, #1102).
 */
suspend fun NavController.awaitGraph() {
    currentBackStackEntryFlow.first()
}

/** Navigates to a route handed in from outside the graph, once the graph has its first entry. */
@Composable
fun HandlePendingRoute(
    pendingRoute: String?,
    navController: NavController,
    startRoute: String,
    downloadsTab: suspend () -> Boolean,
    localMediaTab: suspend () -> Boolean,
    onConsumed: () -> Unit,
    onBeforeNavigate: () -> Unit = {},
) {
    LaunchedEffect(pendingRoute) {
        pendingRoute?.let { route ->
            navController.awaitGraph()
            onBeforeNavigate()
            val tab = flowTabForRoute(route, downloadsTab(), localMediaTab())
            when {
                tab != null -> navController.navigateToTab(tab, startRoute)
                else -> openExternalPage(navController, route)
            }
            onConsumed()
        }
    }
}

/**
 * The launcher activity is exported, so any app can hand in a route the graph doesn't have, and
 * navigate() throws for those. Dropping it keeps Flow open on the current page.
 */
private fun openExternalPage(
    navController: NavController,
    route: String,
) {
    try {
        navController.openPage(route)
    } catch (e: IllegalArgumentException) {
        Log.w(PENDING_ROUTE_TAG, "No page for route $route", e)
    }
}

private const val PENDING_ROUTE_TAG = "PendingRoute"

/**
 * [asksFirst] turns a video into a question instead: [onAsk] gets it and nothing plays yet. A video
 * linked while Shorts is open plays after leaving Shorts, at [shortsExitRoute] when Shorts is the root.
 */
@Composable
fun HandleDeepLinks(
    deeplinkVideoId: String?,
    isShort: Boolean,
    navController: NavController,
    onDeeplinkConsumed: () -> Unit,
    shortsExitRoute: () -> String,
    asksFirst: suspend () -> Boolean = { false },
    onAsk: (videoId: String) -> Unit = {},
    disableShortsPlayer: suspend () -> Boolean = { false },
) {
    val currentAsksFirst by rememberUpdatedState(asksFirst)
    val currentDisableShortsPlayer by rememberUpdatedState(disableShortsPlayer)
    LaunchedEffect(deeplinkVideoId, isShort) {
        val videoId = deeplinkVideoId ?: return@LaunchedEffect
        val asShort = opensInShortsPlayer(isShort, currentDisableShortsPlayer())
        if (!asShort && currentAsksFirst()) {
            onAsk(videoId)
            onDeeplinkConsumed()
            return@LaunchedEffect
        }
        navController.awaitGraph()
        if (asShort) {
            // Every Shorts queue shares one route, so single-top would reuse whichever Shorts screen
            // is on top and keep its old queue instead of opening the linked short.
            navController.openShorts(ShortsQueueSource.SeededFeed(videoId))
        } else {
            navController.leaveShortsForPlayer(shortsExitRoute())
            navController.navigate("player/$videoId") {
                launchSingleTop = true
            }
        }
        onDeeplinkConsumed()
    }
}

private const val OFFLINE_NOTICE_DELAY_MS = 3_000L

/**
 * The app's one connectivity callback, shared by the offline notice and every screen through [LocalNetworkOnline].
 * Per-app reachability, since a general network callback keeps reporting internet while Android blocks Flow (#2708).
 */
@Composable
fun rememberNetworkOnline(context: Context): State<Boolean> {
    val connectivity = remember(context) { NetworkConnectivityObserver(context) }
    return remember(connectivity) { connectivity.observeReachability() }.collectAsStateWithLifecycle(initialValue = true)
}

@Composable
fun OfflineMonitor(
    context: Context,
    online: State<Boolean>,
    snackbarHostState: SnackbarHostState,
    currentRoute: State<String>,
    onOpenDownloads: () -> Unit,
) {
    val openDownloads by rememberUpdatedState(onOpenDownloads)
    val isConnected by online
    val route = currentRoute.value

    LaunchedEffect(isConnected, route) {
        if (isConnected) return@LaunchedEffect

        val isSafeRoute =
            route == DOWNLOADS_ROUTE ||
                route == DOWNLOADS_TAB_ROUTE ||
                route.startsWith("player") ||
                route.startsWith("musicPlayer") ||
                route == "settings" ||
                route == "notes" ||
                route == "savedComments"
        if (isSafeRoute) return@LaunchedEffect

        delay(OFFLINE_NOTICE_DELAY_MS)

        val result =
            snackbarHostState.showSnackbar(
                message = context.getString(R.string.error_no_internet_found),
                actionLabel = context.getString(R.string.downloads_title),
                duration = SnackbarDuration.Short,
            )
        if (result == SnackbarResult.ActionPerformed) {
            openDownloads()
        }
    }
}
