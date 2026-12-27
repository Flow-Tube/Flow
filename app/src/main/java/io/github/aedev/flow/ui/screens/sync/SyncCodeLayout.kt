package io.github.aedev.flow.ui.screens.sync

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.min
import io.github.aedev.flow.ui.components.shared.LocalDpadNavigation
import io.github.aedev.flow.ui.utils.flowWindowDpSize

/** The space the Sync page gives its content, inside its bars, the keyboard and its padding. */
internal val LocalSyncPage = staticCompositionLocalOf { DpSize.Unspecified }

/**
 * Left on screen above a code below its text, as measured on a TV: with a remote, the text and the button it
 * scrolls the code under, about 135 dp; by touch, the header's icon, title and text, about 190 dp.
 */
private val TextAboveRemote = 160.dp
private val TextAboveTouch = 200.dp
private val MinCodeSide = 200.dp

/** The Sync page's reading column: cards stay this narrow on tablets and unfolded devices. */
internal val SyncColumnMaxWidth = 520.dp

private val TwoPaneMaxWidth = 880.dp
private val PaneSpacing = 32.dp

/** Beside a code, the text keeps this much, so its buttons don't wrap. */
private val MinTextWidth = 280.dp

internal val SyncPagePadding = 16.dp

@Composable
internal fun ProvideSyncPage(
    padding: PaddingValues,
    bottom: Dp,
    content: @Composable () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(padding).imePadding()) {
        val page = DpSize(maxWidth - SyncPagePadding * 2, maxHeight - SyncPagePadding * 2 - bottom)
        CompositionLocalProvider(LocalSyncPage provides page, content = content)
    }
}

@Composable
private fun syncPageSize(): DpSize = LocalSyncPage.current.takeIf { it.isSpecified } ?: flowWindowDpSize()

@Composable
private fun stackedSide(page: DpSize): Dp {
    val above = if (LocalDpadNavigation.current) TextAboveRemote else TextAboveTouch
    return min(min(page.width, SyncColumnMaxWidth), page.height - above).coerceAtLeast(MinCodeSide)
}

private fun besideSide(page: DpSize): Dp = min(page.height, min(page.width, TwoPaneMaxWidth) - PaneSpacing - MinTextWidth)

/**
 * Whether a code goes beside its text, where that shows it bigger than below the text: a landscape window too short
 * for both stacked, such as a TV or a phone turned sideways (#2799).
 */
@Composable
internal fun codeBesideText(): Boolean {
    val page = syncPageSize()
    return besideSide(page) > stackedSide(page)
}

/**
 * Caps a code's plate below its text so it shows whole with that text, whatever the interface mode: a full-width
 * code in the phone layout ran off a TV screen (#2799).
 *
 * With [bringIntoView], the plate also scrolls fully into view when it appears: nothing below the
 * code takes focus, so a remote has no other way to scroll to its bottom on a short screen.
 */
@Composable
internal fun Modifier.qrPlate(bringIntoView: Boolean = false): Modifier {
    val capped = widthIn(max = stackedSide(syncPageSize()))
    if (!bringIntoView || !LocalDpadNavigation.current) return capped
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(requester) { requester.bringIntoView() }
    return capped.bringIntoViewRequester(requester)
}

/**
 * The text on the left and the code on the right, both from the top, the code as tall as the page allows. Wider
 * than the page's reading column, which only centres it.
 */
@Composable
internal fun SyncCodeBeside(
    text: @Composable ColumnScope.() -> Unit,
    code: @Composable (Modifier) -> Unit,
) {
    val page = syncPageSize()
    val width = min(page.width, TwoPaneMaxWidth)
    val side = besideSide(page)
    Row(
        modifier = Modifier.requiredWidth(width),
        horizontalArrangement = Arrangement.spacedBy(PaneSpacing),
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = text,
        )
        code(Modifier.size(side))
    }
}
