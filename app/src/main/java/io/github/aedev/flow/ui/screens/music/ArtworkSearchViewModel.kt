package io.github.aedev.flow.ui.screens.music

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.data.music.artwork.AnimatedArtworkRepository
import io.github.aedev.flow.data.music.artwork.ArtworkChoice
import io.github.aedev.flow.data.music.artwork.ArtworkResult
import io.github.aedev.flow.data.music.artwork.ArtworkSearch
import io.github.aedev.flow.data.music.artwork.ArtworkSource
import io.github.aedev.flow.data.music.artwork.ArtworkWords
import io.github.aedev.flow.data.music.model.MusicTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What a picked result turned out to be, when it could not be used. */
enum class ArtworkPickProblem { NO_LOOP, FAILED }

/**
 * A search as it stands: [searching] holds the sources still to answer, [failed] the ones that could not, and
 * [checking] the result being looked up after a tap.
 */
data class ArtworkSearchState(
    val searched: Boolean = false,
    val searching: Set<ArtworkSource> = emptySet(),
    val results: Map<ArtworkSource, List<ArtworkResult>> = emptyMap(),
    val failed: Set<ArtworkSource> = emptySet(),
    val checking: ArtworkChoice? = null,
    val problems: Map<ArtworkChoice, ArtworkPickProblem> = emptyMap(),
)

/** The search for one song's animated artwork. Nothing is sent before [search], and a result is looked up only when picked. */
@HiltViewModel
class ArtworkSearchViewModel
    @Inject
    constructor(
        private val search: ArtworkSearch,
        private val repository: AnimatedArtworkRepository,
    ) : ViewModel() {
        private val _state = MutableStateFlow(ArtworkSearchState())
        val state: StateFlow<ArtworkSearchState> = _state.asStateFlow()

        private var songId: String? = null
        private var searches: Job? = null
        private var check: Job? = null

        /** Starts empty for a song other than the last one. */
        fun open(track: MusicTrack) {
            if (track.videoId == songId) return
            songId = track.videoId
            searches?.cancel()
            check?.cancel()
            _state.value = ArtworkSearchState()
        }

        fun search(
            track: MusicTrack,
            words: ArtworkWords,
        ) {
            searches?.cancel()
            check?.cancel()
            _state.value = ArtworkSearchState(searched = true, searching = ArtworkSource.entries.toSet())
            searches = viewModelScope.launch { ArtworkSource.entries.forEach { launch { ask(it, track, words) } } }
        }

        private suspend fun ask(
            source: ArtworkSource,
            track: MusicTrack,
            words: ArtworkWords,
        ) {
            val found =
                try {
                    search.search(source, track, words)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            _state.update {
                it.copy(
                    searching = it.searching - source,
                    results = if (found.isNullOrEmpty()) it.results else it.results + (source to found),
                    failed = if (found == null) it.failed + source else it.failed,
                )
            }
        }

        /** Looks [result] up and hands its choice to [onUsable] when it has artwork; otherwise its row says why not. */
        fun pick(
            track: MusicTrack,
            result: ArtworkResult,
            onUsable: (ArtworkChoice) -> Unit,
        ) {
            val choice = result.choice
            check?.cancel()
            _state.update { it.copy(checking = choice, problems = it.problems - choice) }
            check =
                viewModelScope.launch {
                    val problem =
                        try {
                            if (repository.loopFor(track, choice = choice) == null) ArtworkPickProblem.NO_LOOP else null
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            ArtworkPickProblem.FAILED
                        }
                    _state.update {
                        it.copy(checking = null, problems = if (problem == null) it.problems else it.problems + (choice to problem))
                    }
                    if (problem == null) onUsable(choice)
                }
        }
    }
