package io.github.aedev.flow.ui.utils

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot

/** A list resting at its start shows an item that arrives before [firstKey]; left alone, it keeps to the item it was on. */
@Composable
fun LazyListState.StayAtStart(firstKey: Any?) {
    remember(firstKey) {
        val atStart = Snapshot.withoutReadObservation { firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0 }
        if (atStart) requestScrollToItem(0)
    }
}

/** [StayAtStart] for a grid. */
@Composable
fun LazyGridState.StayAtStart(firstKey: Any?) {
    remember(firstKey) {
        val atStart = Snapshot.withoutReadObservation { firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0 }
        if (atStart) requestScrollToItem(0)
    }
}
