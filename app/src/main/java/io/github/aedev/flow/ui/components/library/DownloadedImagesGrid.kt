package io.github.aedev.flow.ui.components.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.aedev.flow.data.images.SavedPostImage
import io.github.aedev.flow.ui.components.layout.flowBottomContentPadding
import io.github.aedev.flow.ui.components.shared.FullSizeImageDialog
import io.github.aedev.flow.ui.components.shared.animateMediaGridItem

private val GridPadding = 16.dp
private val TileSpacing = 4.dp

/** Saved post images as square tiles under [header]; a tap opens the image, or picks it while selecting. */
@Composable
internal fun DownloadedImagesGrid(
    header: @Composable () -> Unit,
    images: List<SavedPostImage>,
    columns: Int,
    query: String,
    selection: LibrarySelection,
    modifier: Modifier = Modifier,
) {
    var openIndex by rememberSaveable { mutableStateOf(-1) }
    if (openIndex in images.indices) {
        FullSizeImageDialog(imageUrls = images.map { it.id }, initialIndex = openIndex, onDismiss = { openIndex = -1 })
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        contentPadding = PaddingValues(start = GridPadding, end = GridPadding, top = 4.dp, bottom = flowBottomContentPadding()),
        horizontalArrangement = Arrangement.spacedBy(TileSpacing),
        verticalArrangement = Arrangement.spacedBy(TileSpacing),
        modifier = modifier.fillMaxSize(),
    ) {
        item(key = "header", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
            Box(Modifier.padding(bottom = 8.dp)) { header() }
        }
        if (images.isEmpty() && query.isNotBlank()) {
            item(key = "no_results", span = { GridItemSpan(maxLineSpan) }, contentType = "no_results") { NoResults(query) }
        }
        itemsIndexed(images, key = { _, image -> image.id }, contentType = { _, _ -> "image" }) { index, image ->
            ImageTile(image, selection, onOpen = { openIndex = index }, modifier = animateMediaGridItem())
        }
    }
}

@Composable
private fun ImageTile(
    image: SavedPostImage,
    selection: LibrarySelection,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val selected = image.id in selection.ids
    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .then(
                if (selection.active) {
                    Modifier.toggleable(value = selected, onValueChange = { selection.onToggle(image.id) })
                } else {
                    Modifier.clickable(onClick = onOpen)
                },
            ),
    ) {
        AsyncImage(
            model = image.uri,
            contentDescription = image.channelName,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (selection.active) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = MaterialTheme.shapes.extraSmall,
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
            ) {
                Checkbox(checked = selected, onCheckedChange = null)
            }
        }
    }
}
