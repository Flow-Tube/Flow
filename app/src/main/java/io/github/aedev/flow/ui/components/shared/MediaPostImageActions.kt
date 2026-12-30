package io.github.aedev.flow.ui.components.shared

import android.content.Context
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.R
import io.github.aedev.flow.data.images.PostImageSource
import io.github.aedev.flow.data.images.SavedPostImages
import io.github.aedev.flow.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Saves post images in the application's scope, so closing the viewer doesn't stop a save. */
@HiltViewModel
class MediaPostImageViewModel
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val savedImages: SavedPostImages,
        @param:ApplicationScope private val applicationScope: CoroutineScope,
    ) : ViewModel() {
        private var saving: Job? = null

        fun save(images: List<PostImageSource>) {
            if (saving?.isActive == true) return
            saving =
                applicationScope.launch {
                    val saved = savedImages.save(images)
                    val message =
                        if (saved == images.size) {
                            context.resources.getQuantityString(R.plurals.post_images_saved, saved, saved)
                        } else {
                            context.resources.getQuantityString(R.plurals.post_images_save_failed, images.size - saved)
                        }
                    withContext(Dispatchers.Main) { Toast.makeText(context, message, Toast.LENGTH_SHORT).show() }
                }
        }
    }

/** Save this image, and save them all when the post has several. */
@Composable
internal fun MediaPostImageActions(
    images: List<PostImageSource>,
    shownIndex: Int,
    viewModel: MediaPostImageViewModel = hiltViewModel(),
) {
    if (images.size > 1) {
        FilledTonalIconButton(onClick = { viewModel.save(images) }) {
            Icon(Icons.Outlined.PhotoLibrary, contentDescription = stringResource(R.string.post_images_save_all))
        }
    }
    FilledTonalIconButton(onClick = { viewModel.save(listOf(images[shownIndex])) }) {
        Icon(Icons.Outlined.FileDownload, contentDescription = stringResource(R.string.post_image_save))
    }
}
