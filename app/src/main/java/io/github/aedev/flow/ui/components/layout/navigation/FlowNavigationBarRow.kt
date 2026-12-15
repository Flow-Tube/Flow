package io.github.aedev.flow.ui.components.layout.navigation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShortNavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.unpackFloat1
import androidx.compose.ui.util.unpackFloat2
import io.github.aedev.flow.data.local.NavBarLabels

// Material's short navigation bar item with the icon on top.
private val IndicatorWidth: Dp = 56.dp
private val IndicatorHeight: Dp = 32.dp
private val ItemVerticalPadding: Dp = 6.dp
private val IndicatorToLabel: Dp = 4.dp

private const val ICON_ID = "icon"
private const val LABEL_ID = "label"
private const val RIPPLE_ID = "ripple"

/** One slot of the standard bar: a tab, or "More" when [tab] is null. */
internal data class BarSlot(
    val tab: FlowTab?,
    val name: String,
)

/**
 * The standard bar's tabs in equal slots with one indicator behind the open tab's icon. The indicator travels
 * between tabs the way the floating bar's does, stopping at the bar's ends, and dragging along the bar scrubs
 * it across them.
 *
 * Material's bar items each draw their own indicator, so none can travel between them; the slots are built
 * from foundation primitives to Material's item measurements instead.
 */
@Composable
internal fun FlowNavigationBarRow(
    slots: List<BarSlot>,
    open: Int,
    labels: NavBarLabels,
    scrubEnabled: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    bouncy: Boolean = false,
    overflowMenu: @Composable (expanded: Boolean, onDismiss: () -> Unit) -> Unit = { _, _ -> },
) {
    val count = slots.size
    val colors = ShortNavigationBarItemDefaults.colors()
    val scrub = remember { NavScrubState() }
    val lastOpen = remember { intArrayOf(open.coerceAtLeast(0)) }
    if (open >= 0) lastOpen[0] = open
    val target = if (scrub.hover >= 0) scrub.hover else lastOpen[0]
    val indicator = rememberTravellingSpan(target.toFloat(), bouncy)
    val labelledTarget = labels.shows(target == open)
    val towardLabelled =
        animateFloatAsState(
            targetValue = if (labelledTarget) 1f else 0f,
            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
            label = "navIndicatorTop",
        )
    val currentSelect by rememberUpdatedState(onSelect)
    val scrubModifier =
        rememberNavScrubModifier(
            state = scrub,
            enabled = scrubEnabled,
            itemAt = { x, width -> (x / (width.toFloat() / count)).toInt().coerceIn(0, count - 1) },
            onSelect = onSelect,
        )
    val indicatorColor = colors.selectedIndicatorColor
    var menuOpen by remember { mutableStateOf(false) }

    Layout(
        content = {
            slots.forEachIndexed { index, slot ->
                key(slot.tab, slot.name) {
                    val selected = index == open
                    Box(propagateMinConstraints = true) {
                        FlowNavigationBarItem(
                            slot = slot,
                            selected = selected,
                            showsLabel = labels.shows(selected),
                            iconColor = if (selected) colors.selectedIconColor else colors.unselectedIconColor,
                            labelColor = if (selected) colors.selectedTextColor else colors.unselectedTextColor,
                            onClick = {
                                if (slot.tab == null) menuOpen = true else currentSelect(index)
                            },
                        )
                        if (slot.tab == null) overflowMenu(menuOpen) { menuOpen = false }
                    }
                }
            }
        },
        modifier =
            modifier
                .drawBehind {
                    if (open < 0) return@drawBehind
                    val slotWidth = size.width / count
                    val half = IndicatorWidth.toPx() / 2f * indicator.widthScale
                    val span =
                        fitIndicator(
                            start = (indicator.start + 0.5f) * slotWidth - half,
                            end = (indicator.end + 0.5f) * slotWidth + half,
                            total = size.width,
                            minWidth = half * 2f,
                        )
                    var start = unpackFloat1(span)
                    var end = unpackFloat2(span)
                    if (layoutDirection == LayoutDirection.Rtl) {
                        val mirroredStart = size.width - end
                        end = size.width - start
                        start = mirroredStart
                    }
                    val restHeight = IndicatorHeight.toPx()
                    val height = restHeight * indicator.heightScale
                    val centred = (size.height - restHeight) / 2f
                    val top = centred + (ItemVerticalPadding.toPx() - centred) * towardLabelled.value + (restHeight - height) / 2f
                    drawRoundRect(
                        color = indicatorColor,
                        topLeft = Offset(start, top),
                        size = Size(end - start, height),
                        cornerRadius = CornerRadius(height / 2f),
                    )
                }.then(scrubModifier),
    ) { measurables, constraints ->
        val slotWidth = constraints.maxWidth / count.coerceAtLeast(1)
        val minHeight = maxOf(constraints.minHeight, FlowNavigationDefaults.BarHeight.roundToPx())
        val placeables = measurables.map { it.measure(Constraints(slotWidth, slotWidth, minHeight, Constraints.Infinity)) }
        val height = placeables.maxOfOrNull { it.height } ?: minHeight
        layout(constraints.maxWidth, height) {
            placeables.forEachIndexed { index, placeable ->
                placeable.placeRelative(index * slotWidth, (height - placeable.height) / 2)
            }
        }
    }
}

/** A slot's icon over its optional label, with the press ripple on the indicator only, as Material's item has it. */
@Composable
private fun FlowNavigationBarItem(
    slot: BarSlot,
    selected: Boolean,
    showsLabel: Boolean,
    iconColor: Color,
    labelColor: Color,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Layout(
        content = {
            Box(
                Modifier
                    .layoutId(RIPPLE_ID)
                    .clip(CircleShape)
                    .indication(interaction, ripple()),
            )
            Icon(
                imageVector = slot.tab?.icon(selected) ?: Icons.Filled.MoreHoriz,
                contentDescription = if (showsLabel) null else slot.name,
                tint = iconColor,
                modifier = Modifier.layoutId(ICON_ID),
            )
            if (showsLabel) {
                Text(
                    text = slot.name,
                    color = labelColor,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.layoutId(LABEL_ID),
                )
            }
        },
        modifier =
            Modifier.selectable(
                selected = selected,
                onClick = onClick,
                role = Role.Tab,
                interactionSource = interaction,
                indication = null,
            ),
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val indicatorW = IndicatorWidth.roundToPx()
        val indicatorH = IndicatorHeight.roundToPx()
        val pad = ItemVerticalPadding.roundToPx()
        val ripple = measurables.first { it.layoutId == RIPPLE_ID }.measure(Constraints.fixed(indicatorW, indicatorH))
        val icon = measurables.first { it.layoutId == ICON_ID }.measure(Constraints())
        val label = measurables.firstOrNull { it.layoutId == LABEL_ID }?.measure(Constraints(maxWidth = width))
        val content = indicatorH + (label?.let { IndicatorToLabel.roundToPx() + it.height } ?: 0)
        val height = maxOf(constraints.minHeight, content + 2 * pad)
        val indicatorTop = if (label != null) pad else (height - indicatorH) / 2
        layout(width, height) {
            ripple.placeRelative((width - indicatorW) / 2, indicatorTop)
            icon.placeRelative((width - icon.width) / 2, indicatorTop + (indicatorH - icon.height) / 2)
            label?.placeRelative((width - label.width) / 2, indicatorTop + indicatorH + IndicatorToLabel.roundToPx())
        }
    }
}
