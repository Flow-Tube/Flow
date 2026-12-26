package io.github.aedev.flow.ui.components.layout.navigation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShortNavigationBarDefaults
import androidx.compose.material3.ShortNavigationBarItemDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.unpackFloat1
import androidx.compose.ui.util.unpackFloat2
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.NavBarLabels
import io.github.aedev.flow.data.local.NavBarLook
import io.github.aedev.flow.ui.components.shared.MediaMiniBarDefaults
import io.github.aedev.flow.ui.theme.bottomBarBlurTint
import io.github.aedev.flow.ui.utils.backdropBlur
import kotlin.math.roundToInt

private const val SCRUB_SCALE = 1.035f

/** One slot of the floating bar: a tab, or the "More" slot when [tab] is null. */
private data class FloatingNavSlot(
    val tab: FlowTab?,
    val name: String,
)

/**
 * The bottom bar in its floating style: Material's floating toolbar holding one row of tabs with a single
 * indicator that travels between them. Its front edge leads on the fast spring and its back edge follows on
 * the default one, so it stretches on the way, and every slot's width springs with it. The indicator follows
 * the slots as they are laid out and stops at the row's ends, where the toolbar would cut it off. Dragging
 * along the bar scrubs the indicator across the tabs and opens the one under the finger on release.
 *
 * Material's navigation items each draw their own indicator, so none can travel between them; the row is
 * built from foundation primitives inside Material's toolbar container instead.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FlowFloatingNavigationBar(
    tabs: List<FlowTab>,
    selectedTab: FlowTab?,
    onTabSelected: (FlowTab) -> Unit,
    look: NavBarLook,
    collapsed: Boolean,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
    foldTab: FlowTab? = selectedTab,
    blur: BarBackdrop? = null,
) {
    val (barTabs, overflowTabs) = splitTabsForOverflow(tabs, MAX_BAR_TABS)
    val moreName = stringResource(R.string.nav_more)
    val slots =
        barTabs.map { FloatingNavSlot(it, stringResource(it.labelRes)) } +
            listOfNotNull(FloatingNavSlot(null, moreName).takeIf { overflowTabs.isNotEmpty() })

    fun slotOf(tab: FlowTab?): Int =
        when (tab) {
            null -> -1
            in barTabs -> barTabs.indexOf(tab)
            in overflowTabs -> slots.lastIndex
            else -> -1
        }
    val open = slotOf(selectedTab)
    // On a page no tab is lit, so a shrunk bar folds to the tab the page belongs to, without its indicator.
    val anchor = if (open >= 0) open else slotOf(foldTab)
    val labels = if (open < 0 && look.labels == NavBarLabels.SELECTED) NavBarLabels.NEVER else look.labels

    val metrics = rememberFloatingNavMetrics()
    val density = LocalDensity.current
    val openNames = if (labels == NavBarLabels.ALWAYS) FloatingNavNames.BELOW else FloatingNavNames.NONE
    val windowWidth = LocalWindowInfo.current.containerSize.width
    val maxRowWidth = with(density) { windowWidth - 2 * (MediaMiniBarDefaults.CompactMargin + openNames.edgeGap).toPx() }
    val measurer = rememberTextMeasurer()
    val besideStyle = MaterialTheme.typography.labelLarge
    val belowStyle = MaterialTheme.typography.labelMedium
    val nameWidths =
        remember(slots, labels, besideStyle, belowStyle, density) {
            val style = if (labels == NavBarLabels.ALWAYS) belowStyle else besideStyle
            slots.map {
                measurer
                    .measure(it.name, style, maxLines = 1, softWrap = false)
                    .size.width
                    .toFloat()
            }
        }
    val geometry =
        remember(nameWidths, anchor, labels, maxRowWidth, metrics, collapsed) {
            floatingNavGeometry(
                nameWidths,
                anchor.coerceAtLeast(0),
                labels,
                maxRowWidth,
                collapsed = collapsed && anchor >= 0,
                metrics = metrics,
            )
        }
    val folded = collapsed && anchor >= 0
    val fold =
        animateFloatAsState(
            targetValue = if (folded) 1f else 0f,
            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
            label = "navFold",
        )

    val scrub = remember { NavScrubState() }
    val scrubScale by animateFloatAsState(
        targetValue = if (scrub.scrubbing) SCRUB_SCALE else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "navScrubScale",
    )
    var menuOpen by remember { mutableStateOf(false) }

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .windowInsetsPadding(ShortNavigationBarDefaults.windowInsets.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(horizontal = MediaMiniBarDefaults.CompactMargin)
                .padding(bottom = FloatingToolbarDefaults.ScreenOffset),
        contentAlignment = Alignment.BottomStart,
    ) {
        val standardColors = FloatingToolbarDefaults.standardFloatingToolbarColors()
        val container = standardColors.toolbarContainerColor
        HorizontalFloatingToolbar(
            expanded = true,
            colors = if (blur == null) standardColors else standardColors.copy(toolbarContainerColor = Color.Transparent),
            // A shadow under a see-through toolbar shows through it as a dark ring.
            expandedShadowElevation = if (blur == null) FloatingToolbarDefaults.ContainerExpandedElevation else 0.dp,
            // Items bring their own height; the toolbar's vertical padding would make the bar taller than 64 dp.
            contentPadding = PaddingValues(horizontal = geometry.names.edgeGap),
            modifier =
                Modifier
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints.copy(minWidth = 0))
                        layout(constraints.maxWidth, placeable.height) {
                            // Centred while open, sliding to the start edge as it folds to the open tab.
                            val centred = (constraints.maxWidth - placeable.width) / 2f
                            placeable.placeRelative((centred * (1f - fold.value)).roundToInt(), 0)
                        }
                    }.graphicsLayer {
                        scaleX = scrubScale
                        scaleY = scrubScale
                        transformOrigin = TransformOrigin(0.5f, 1f)
                    }.then(
                        if (blur == null) {
                            Modifier
                        } else {
                            Modifier.backdropBlur(
                                backdrop = blur.backdrop,
                                tint = bottomBarBlurTint(container),
                                fallback = container,
                                shape = FloatingToolbarDefaults.ContainerShape,
                                blurred = blur.inSight,
                            )
                        },
                    ),
        ) {
            FloatingNavRow(
                slots = slots,
                open = open,
                anchor = anchor,
                geometry = geometry,
                metrics = metrics,
                scrub = scrub,
                scrubEnabled = look.scrub && !folded,
                folded = folded,
                pop = look.iconPop,
                bouncy = look.bounce,
                onSelect = { index ->
                    val tab = slots.getOrNull(index)?.tab
                    when {
                        folded -> onExpand()
                        tab != null -> onTabSelected(tab)
                        overflowTabs.isNotEmpty() -> menuOpen = true
                    }
                },
            )
            if (overflowTabs.isNotEmpty()) {
                // The menu anchors to the end of the bar, where "More" sits.
                Box {
                    FlowTabOverflowMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        tabs = overflowTabs,
                        selectedTab = selectedTab,
                        onTabSelected = onTabSelected,
                    )
                }
            }
        }
    }
}

@Composable
private fun FloatingNavRow(
    slots: List<FloatingNavSlot>,
    open: Int,
    anchor: Int,
    geometry: FloatingNavGeometry,
    metrics: FloatingNavMetrics,
    scrub: NavScrubState,
    scrubEnabled: Boolean,
    folded: Boolean,
    pop: Boolean,
    bouncy: Boolean,
    onSelect: (Int) -> Unit,
) {
    val motion = MaterialTheme.motionScheme
    val colors = ShortNavigationBarItemDefaults.colors()
    val target = if (scrub.hover >= 0) scrub.hover else anchor.coerceAtLeast(0)
    val indicator = rememberTravellingSpan(target.toFloat(), bouncy)
    val placed = remember { PlacedNavItems() }
    val currentSelect by rememberUpdatedState(onSelect)
    val scrubModifier =
        rememberNavScrubModifier(
            state = scrub,
            enabled = scrubEnabled,
            itemAt = { x, _ -> geometry.itemAt(x) },
            onSelect = onSelect,
        )
    val indicatorColor = colors.selectedIndicatorColor
    val belowNames = geometry.names == FloatingNavNames.BELOW

    Layout(
        content = {
            slots.forEachIndexed { index, slot ->
                key(slot.tab, slot.name) {
                    val selected = index == open
                    val target = geometry.widths.getOrElse(index) { 0f }
                    val width = animateFloatAsState(target, motion.defaultSpatialSpec(), label = "navItemWidth")
                    FloatingNavItem(
                        icon = slot.tab?.icon(selected) ?: Icons.Filled.MoreHoriz,
                        name = slot.name,
                        selected = selected,
                        names = geometry.names,
                        width = width,
                        namedWidth = target,
                        contentColor =
                            when {
                                !selected -> colors.unselectedIconColor
                                belowNames -> colors.selectedIconColor
                                else -> colors.selectedTextColorStartIconPosition
                            },
                        pop = pop,
                        hidden = folded && index != anchor,
                        onClick = { currentSelect(index) },
                    )
                }
            }
        },
        modifier =
            Modifier
                .drawBehind {
                    val placement = placed.current
                    if (open < 0 || placement.starts.isEmpty()) return@drawBehind
                    val height = size.height * indicator.heightScale
                    val stretched =
                        stretchSpan(
                            start = indicatorEdge(indicator.start, placement.starts, placement.widths, end = false),
                            end = indicatorEdge(indicator.end, placement.starts, placement.widths, end = true),
                            scale = indicator.widthScale,
                        )
                    val span = fitIndicator(unpackFloat1(stretched), unpackFloat2(stretched), placement.total, minWidth = height)
                    var start = unpackFloat1(span)
                    var end = unpackFloat2(span)
                    if (layoutDirection == LayoutDirection.Rtl) {
                        val mirroredStart = size.width - end
                        end = size.width - start
                        start = mirroredStart
                    }
                    drawRoundRect(
                        color = indicatorColor,
                        topLeft = Offset(start, (size.height - height) / 2f),
                        size = Size(end - start, height),
                        cornerRadius = CornerRadius(height / 2f),
                    )
                }.then(scrubModifier),
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity)) }
        val starts = IntArray(placeables.size)
        var x = 0f
        placeables.forEachIndexed { index, placeable ->
            starts[index] = x.roundToInt()
            x += placeable.width
            val next = placeables.getOrNull(index + 1)
            if (next != null) x += metrics.gap * minOf(1f, placeable.width / metrics.iconItem, next.width / metrics.iconItem)
        }
        val height = placeables.maxOfOrNull { it.height } ?: 0
        placed.update(
            NavItemPlacement(
                starts = FloatArray(starts.size) { starts[it].toFloat() },
                widths = FloatArray(placeables.size) { placeables[it].width.toFloat() },
                total = x.roundToInt().toFloat(),
            ),
        )
        layout(x.roundToInt(), height) {
            placeables.forEachIndexed { index, placeable -> placeable.placeRelative(starts[index], (height - placeable.height) / 2) }
        }
    }
}

/** Where the row placed its items, in px. */
private class NavItemPlacement(
    val starts: FloatArray,
    val widths: FloatArray,
    val total: Float,
) {
    fun sameAs(other: NavItemPlacement): Boolean =
        total == other.total && starts.contentEquals(other.starts) && widths.contentEquals(other.widths)
}

/**
 * The row's last placement, for the indicator to follow its items as they resize. Written in layout and read in
 * draw; as state, so the indicator is drawn again when the items move after its own animation has stopped.
 */
private class PlacedNavItems {
    var current by mutableStateOf(NavItemPlacement(FloatArray(0), FloatArray(0), 0f))
        private set

    fun update(placement: NavItemPlacement) {
        if (!placement.sameAs(current)) current = placement
    }
}
