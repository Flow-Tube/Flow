package io.github.aedev.flow.ui.screens.music

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.data.music.similarity.ArtistFacts
import io.github.aedev.flow.data.music.similarity.MusicSimilarity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Open-data facts for the artist page's About section, fetched once per artist when About first shows. */
@HiltViewModel
class ArtistAboutViewModel
    @Inject
    constructor(
        private val similarity: MusicSimilarity,
    ) : ViewModel() {
        private val _facts = MutableStateFlow<ArtistFacts?>(null)
        val facts: StateFlow<ArtistFacts?> = _facts.asStateFlow()
        private var requested: String? = null

        fun load(artistName: String) {
            if (artistName.isBlank() || requested == artistName) return
            requested = artistName
            _facts.value = null
            viewModelScope.launch { _facts.value = runCatching { similarity.artistFacts(artistName) }.getOrNull() }
        }
    }
