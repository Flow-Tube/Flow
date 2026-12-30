package io.github.aedev.flow.ui.screens.library

import android.content.IntentSender
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.data.images.SavedPostImage
import io.github.aedev.flow.data.images.SavedPostImages
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The post images saved to the device, read again each time the Downloads screen comes back. */
@HiltViewModel
class DownloadedImagesViewModel
    @Inject
    constructor(
        private val savedImages: SavedPostImages,
    ) : ViewModel() {
        private val _images = MutableStateFlow<List<SavedPostImage>>(emptyList())
        val images: StateFlow<List<SavedPostImage>> = _images.asStateFlow()

        private val _deleteConsent = MutableSharedFlow<IntentSender>(extraBufferCapacity = 1)

        /** The system's delete prompt for images an earlier install saved, which Flow can't remove itself. */
        val deleteConsent: SharedFlow<IntentSender> = _deleteConsent.asSharedFlow()

        fun refresh() {
            viewModelScope.launch { _images.value = savedImages.list() }
        }

        fun delete(ids: Set<String>) {
            viewModelScope.launch {
                savedImages.delete(_images.value.filter { it.id in ids })?.let(_deleteConsent::tryEmit)
                _images.value = savedImages.list()
            }
        }
    }
