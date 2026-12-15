package io.github.aedev.flow.ui.components.layout.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationItemIconPosition
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarArrangement
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.stringResource
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.NavBarLabels
import io.github.aedev.flow.ui.theme.bottomBarBlurTint
import io.github.aedev.flow.ui.utils.LocalWindowSizeClass
import io.github.aedev.flow.ui.utils.backdropBlur
import io.github.aedev.flow.ui.utils.isMediumWidth

internal const val MAX_BAR_TABS = 5

/**
 * The bottom navigation bar. Material allows at most five destinations in a bar, so a sixth and
 * seventh enabled tab move behind a "More" item. On compact windows one indicator travels between the
 * tabs, [scrub] lets a drag along the bar move between them and [bouncy] makes the indicator bounce as it
 * travels; medium windows keep Material's items, whose labels sit beside their icons.
 */
@Composable
internal fun FlowNavigationBar(
    tabs: List<FlowTab>,
    selectedTab: FlowTab?,
    onTabSelected: (FlowTab) -> Unit,
    modifier: Modifier = Modifier,
    labels: NavBarLabels = NavBarLabels.ALWAYS,
    scrub: Boolean = true,
    bouncy: Boolean = false,
    blur: BarBackdrop? = null,
) {
    val container = MaterialTheme.colorScheme.surface
    val barModifier =
        modifier.then(
            if (blur == null) {
                Modifier
            } else {
                Modifier.backdropBlur(
                    backdrop = blur.backdrop,
                    tint = bottomBarBlurTint(container),
                    fallback = container,
                    shape = RectangleShape,
                    blurred = blur.inSight,
                )
            },
        )
    val containerColor = if (blur == null) container else Color.Transparent
    val horizontalItems = LocalWindowSizeClass.current.isMediumWidth
    val (barTabs, overflowTabs) = splitTabsForOverflow(tabs, MAX_BAR_TABS)

    if (!horizontalItems) {
        val moreName = stringResource(R.string.nav_more)
        val slots =
            barTabs.map { BarSlot(it, stringResource(it.labelRes)) } +
                listOfNotNull(BarSlot(null, moreName).takeIf { overflowTabs.isNotEmpty() })
        val open =
            when (selectedTab) {
                null -> -1
                in barTabs -> barTabs.indexOf(selectedTab)
                in overflowTabs -> slots.lastIndex
                else -> -1
            }
        ShortNavigationBar(
            modifier = barModifier,
            containerColor = containerColor,
            arrangement = ShortNavigationBarArrangement.EqualWeight,
        ) {
            FlowNavigationBarRow(
                slots = slots,
                open = open,
                labels = labels,
                scrubEnabled = scrub,
                bouncy = bouncy,
                onSelect = { index -> slots.getOrNull(index)?.tab?.let(onTabSelected) },
                overflowMenu = { expanded, onDismiss ->
                    FlowTabOverflowMenu(
                        expanded = expanded,
                        onDismissRequest = onDismiss,
                        tabs = overflowTabs,
                        selectedTab = selectedTab,
                        onTabSelected = onTabSelected,
                    )
                },
            )
        }
        return
    }

    ShortNavigationBar(
        modifier = barModifier,
        containerColor = containerColor,
        arrangement = ShortNavigationBarArrangement.Centered,
    ) {
        barTabs.forEach { tab ->
            val selected = tab == selectedTab
            FlowTabBarItem(
                tab = tab,
                selected = selected,
                onClick = { onTabSelected(tab) },
                showsLabel = labels.shows(selected),
                iconPosition = NavigationItemIconPosition.Start,
            )
        }
        if (overflowTabs.isNotEmpty()) {
            FlowOverflowBarItem(
                tabs = overflowTabs,
                selectedTab = selectedTab,
                onTabSelected = onTabSelected,
                showsLabel = labels.shows(selectedTab in overflowTabs),
                iconPosition = NavigationItemIconPosition.Start,
            )
        }
    }
}

/** One tab in a bottom bar; without its label the icon carries the tab's name for TalkBack. */
@Composable
internal fun FlowTabBarItem(
    tab: FlowTab,
    selected: Boolean,
    onClick: () -> Unit,
    showsLabel: Boolean,
    iconPosition: NavigationItemIconPosition,
    modifier: Modifier = Modifier,
) {
    val name = stringResource(tab.labelRes)
    ShortNavigationBarItem(
        selected = selected,
        onClick = onClick,
        icon = { Icon(imageVector = tab.icon(selected), contentDescription = if (showsLabel) null else name) },
        label = if (showsLabel) ({ Text(text = name) }) else null,
        iconPosition = iconPosition,
        modifier = modifier,
    )
}

/** The "More" slot of a bottom bar, opening the tabs it had no room for. */
@Composable
internal fun FlowOverflowBarItem(
    tabs: List<FlowTab>,
    selectedTab: FlowTab?,
    onTabSelected: (FlowTab) -> Unit,
    showsLabel: Boolean,
    iconPosition: NavigationItemIconPosition,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val name = stringResource(R.string.nav_more)
    // One Box per bar slot: the bar measures every direct child as an item, and the menu's
    // popup anchor would otherwise count as one.
    Box(modifier = modifier, propagateMinConstraints = true) {
        ShortNavigationBarItem(
            selected = selectedTab in tabs,
            onClick = { expanded = true },
            icon = { Icon(imageVector = Icons.Filled.MoreHoriz, contentDescription = if (showsLabel) null else name) },
            label = if (showsLabel) ({ Text(text = name) }) else null,
            iconPosition = iconPosition,
        )
        FlowTabOverflowMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            tabs = tabs,
            selectedTab = selectedTab,
            onTabSelected = onTabSelected,
        )
    }
}

internal fun NavBarLabels.shows(selected: Boolean): Boolean =
    when (this) {
        NavBarLabels.ALWAYS -> true
        NavBarLabels.SELECTED -> selected
        NavBarLabels.NEVER -> false
    }
