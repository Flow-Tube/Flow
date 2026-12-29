package io.github.aedev.flow.ui.components.layout.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults.floatingToolbarVerticalNestedScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShortNavigationBarDefaults
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass
import io.github.aedev.flow.data.local.NavBarColours
import io.github.aedev.flow.data.local.NavBarLook
import io.github.aedev.flow.data.local.NavBarScroll
import io.github.aedev.flow.data.local.NavBarStyle
import io.github.aedev.flow.ui.utils.Backdrop
import io.github.aedev.flow.ui.utils.LocalBarBlur
import io.github.aedev.flow.ui.utils.LocalWindowIsLandscape
import io.github.aedev.flow.ui.utils.LocalWindowSizeClass
import io.github.aedev.flow.ui.utils.backdropBlurSupported
import io.github.aedev.flow.ui.utils.backdropSource
import io.github.aedev.flow.ui.utils.isExpandedWidth
import io.github.aedev.flow.ui.utils.isMediumHeight
import io.github.aedev.flow.ui.utils.rememberBackdrop
import kotlin.math.roundToInt

const val FLOW_NAV_BAR_TAG = "flow_nav_bar"
const val FLOW_NAV_RAIL_TAG = "flow_nav_rail"

object FlowNavigationDefaults {
    /**
     * The bar's height above the system navigation inset: Material's short navigation bar
     * container. The bar reports its real height, which grows past this at large font scales.
     */
    val BarHeight: Dp = 64.dp

    /** One tab of the floating bar; shrunk, the bar is this plus the toolbar's side padding. */
    val FloatingItemSize: Dp = FloatingNavItemHeight
}

/**
 * Whether this window navigates from the start edge instead of the bottom. An expanded window tall
 * enough for the rail's items gets it, as on tablets. A landscape window too short for that, which
 * is a phone on its side, gets it too: a bottom bar would take a sixth of its height (#1845), and
 * the rail moves what does not fit behind "More". The decision belongs to the window, so a phone in
 * a narrow portrait split window keeps the bar even on a large display.
 */
@Composable
fun flowUsesNavigationRail(): Boolean = usesNavigationRail(LocalWindowSizeClass.current, LocalWindowIsLandscape.current)

internal fun usesNavigationRail(
    windowSizeClass: WindowSizeClass,
    isLandscape: Boolean,
): Boolean =
    (windowSizeClass.isExpandedWidth && windowSizeClass.isMediumHeight) ||
        (isLandscape && !windowSizeClass.isMediumHeight)

/**
 * The app's primary navigation around [content]: the bottom bar over it on compact and medium
 * windows, the wide navigation rail beside it once the window is expanded.
 *
 * The bar overlays the content, so callers reserve [onBarHeightChanged] themselves. [barScrollState]
 * moves it with the content's scroll. The rail takes
 * its own column; [onRailWidthChanged] is only for overlays drawn outside this layout.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FlowNavigationChrome(
    tabs: List<FlowTab>,
    selectedTab: FlowTab?,
    onTabSelected: (FlowTab) -> Unit,
    barVisible: Boolean,
    railVisible: Boolean,
    modifier: Modifier = Modifier,
    barCovered: Boolean = false,
    barCoveredFraction: () -> Float = { 0f },
    barScrollState: FlowNavigationScrollState? = null,
    barLook: NavBarLook = NavBarLook(),
    barBlur: Boolean = false,
    // The cover of the song open in the music player, for a bar that takes the player's colours.
    barSongCover: String? = null,
    onBarHeightChanged: (Dp) -> Unit = {},
    onRailWidthChanged: (Dp) -> Unit = {},
    ownerTab: FlowTab? = selectedTab,
    content: @Composable BoxScope.() -> Unit,
) {
    val usesRail = flowUsesNavigationRail()
    val showRail = usesRail && railVisible
    val shrinks = !usesRail && barLook.style == NavBarStyle.FLOATING && barLook.scroll == NavBarScroll.SHRINK
    SideEffect { barScrollState?.shrinks = shrinks }
    val shrinkOnScroll =
        if (barScrollState != null && barScrollState.shrinks) {
            Modifier.floatingToolbarVerticalNestedScroll(
                expanded = !barScrollState.isCollapsed,
                onExpand = barScrollState::expand,
                onCollapse = barScrollState::collapse,
            )
        } else {
            Modifier
        }
    val density = LocalDensity.current
    val railInsets = WideNavigationRailDefaults.windowInsets
    val blur = barBlur && backdropBlurSupported
    val backdrop = rememberBackdrop()

    Row(modifier = modifier.fillMaxSize()) {
        if (showRail) {
            FlowNavigationRail(
                tabs = tabs,
                selectedTab = selectedTab,
                onTabSelected = onTabSelected,
                labels = barLook.labels,
                modifier =
                    Modifier
                        .testTag(FLOW_NAV_RAIL_TAG)
                        .onSizeChanged { onRailWidthChanged(with(density) { it.width.toDp() }) },
            )
        }
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .then(shrinkOnScroll)
                    .then(
                        if (showRail) {
                            Modifier.consumeWindowInsets(railInsets.only(WindowInsetsSides.Start))
                        } else {
                            Modifier
                        },
                    ),
        ) {
            CompositionLocalProvider(LocalBarBlur provides blur) {
                Box(if (blur && !usesRail) Modifier.fillMaxSize().backdropSource(backdrop) else Modifier.fillMaxSize()) {
                    content()
                }
            }
            if (!usesRail) {
                NavigationBarSlot(
                    tabs = tabs,
                    selectedTab = selectedTab,
                    ownerTab = ownerTab,
                    onTabSelected = onTabSelected,
                    visible = barVisible,
                    covered = barCovered,
                    coveredFraction = barCoveredFraction,
                    scrollState = barScrollState,
                    look = barLook,
                    songCover = barSongCover.takeIf { barLook.colours == NavBarColours.MUSIC_PLAYER },
                    backdrop = backdrop.takeIf { blur },
                    onHeightChanged = onBarHeightChanged,
                )
            }
        }
    }
}

@Composable
private fun BoxScope.NavigationBarSlot(
    tabs: List<FlowTab>,
    selectedTab: FlowTab?,
    ownerTab: FlowTab?,
    onTabSelected: (FlowTab) -> Unit,
    visible: Boolean,
    covered: Boolean,
    coveredFraction: () -> Float,
    scrollState: FlowNavigationScrollState?,
    look: NavBarLook,
    songCover: String?,
    backdrop: Backdrop?,
    onHeightChanged: (Dp) -> Unit,
) {
    val density = LocalDensity.current
    val bottomInsetPx = ShortNavigationBarDefaults.windowInsets.getBottom(density)
    val motion = MaterialTheme.motionScheme
    val travelToBottom = remember { mutableFloatStateOf(0f) }
    val currentCoveredFraction by rememberUpdatedState(coveredFraction)
    // Under the expanded player the bar stays composed but unseen: it stops blurring the page there.
    val inSight = remember { derivedStateOf { currentCoveredFraction() < 1f } }
    val blur = backdrop?.let { BarBackdrop(it) { inSight.value } }
    AnimatedVisibility(
        visible = visible,
        modifier = Modifier.align(Alignment.BottomCenter),
        enter = slideInVertically(motion.defaultSpatialSpec()) { it } + fadeIn(motion.defaultEffectsSpec()),
        exit = slideOutVertically(motion.fastSpatialSpec()) { it } + fadeOut(motion.fastEffectsSpec()),
    ) {
        // While a video player is up the bar stays under it and rides its expand fraction down
        // off screen, measured from where the bar rests so the scroll-away offset is not counted.
        val barModifier =
            Modifier
                .testTag(FLOW_NAV_BAR_TAG)
                .onPlaced { coords ->
                    travelToBottom.floatValue = coords.findRootCoordinates().size.height - coords.positionInRoot().y
                }.onSizeChanged {
                    onHeightChanged(with(density) { (it.height - bottomInsetPx).toDp() })
                    scrollState?.setBarHeight(it.height.toFloat())
                }.offset { IntOffset(0, scrollState?.offsetPx?.roundToInt() ?: 0) }
                .graphicsLayer { translationY = coveredFraction().coerceIn(0f, 1f) * travelToBottom.floatValue }
                .then(if (covered) Modifier.clearAndSetSemantics { } else Modifier)
        val scheme = songCover?.let { rememberMusicNavigationBarScheme(it, inSight = !covered) } ?: MaterialTheme.colorScheme
        if (songCover != null && look.style == NavBarStyle.STANDARD && visible && !covered && scrollState?.isBarVisible != false) {
            SystemButtonsOver(scheme.surface)
        }
        MaterialTheme(colorScheme = scheme) {
            when (look.style) {
                NavBarStyle.STANDARD -> {
                    FlowNavigationBar(
                        tabs = tabs,
                        selectedTab = selectedTab,
                        onTabSelected = onTabSelected,
                        labels = look.labels,
                        scrub = look.scrub,
                        bouncy = look.bounce,
                        blur = blur,
                        modifier = barModifier,
                    )
                }

                NavBarStyle.FLOATING -> {
                    FlowFloatingNavigationBar(
                        tabs = tabs,
                        selectedTab = selectedTab,
                        foldTab = ownerTab,
                        onTabSelected = onTabSelected,
                        look = look,
                        collapsed = scrollState?.isCollapsed == true,
                        onExpand = { scrollState?.expand() },
                        blur = blur,
                        modifier = barModifier,
                    )
                }
            }
        }
    }
}

/** The page a bottom bar blurs behind itself, and whether it is in sight to do so. */
internal class BarBackdrop(
    val backdrop: Backdrop,
    val inSight: () -> Boolean,
)
