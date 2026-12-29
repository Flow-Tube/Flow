package io.github.aedev.flow.ui.screens.music.collection

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.ui.components.layout.topbar.FlowTopBar
import io.github.aedev.flow.ui.components.shared.FlowErrorState

/** A collection page with no songs to show yet: loading, or failed with Retry. */
@Composable
internal fun MusicCollectionPlaceholder(
    isLoading: Boolean,
    collectionId: String,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = { FlowTopBar(title = "", onBack = onBack) },
        contentWindowInsets = WindowInsets(0.dp),
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        if (isLoading) {
            MusicCollectionLoadingHero(collectionId, Modifier.padding(padding))
        } else {
            FlowErrorState(
                error = stringResource(R.string.error_failed_to_load_playlist),
                onRetry = onRetry,
                modifier = Modifier.padding(padding),
            )
        }
    }
}
