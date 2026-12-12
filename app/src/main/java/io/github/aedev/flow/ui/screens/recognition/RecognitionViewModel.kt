package io.github.aedev.flow.ui.screens.recognition

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.data.local.entity.RecognitionHistoryEntity
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.recognition.MusicRecognitionRepository
import io.github.aedev.flow.data.recognition.RecognitionHistoryRepository
import io.github.aedev.flow.data.recognition.RecognitionResult
import io.github.aedev.flow.data.recognition.RecognitionStatus
import io.github.aedev.flow.data.recognition.RecognizedTrackResolver
import io.github.aedev.flow.data.recognition.toRecognitionResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the recognize screen shows. A match stays [Active] until its playable track is looked up. */
sealed interface RecognitionScreenState {
    data object Idle : RecognitionScreenState

    data class Active(
        val stage: RecognitionStage,
    ) : RecognitionScreenState

    data class Found(
        val result: RecognitionResult,
        val track: MusicTrack?,
    ) : RecognitionScreenState

    data object NoMatch : RecognitionScreenState

    data class Failed(
        val message: String,
    ) : RecognitionScreenState
}

enum class RecognitionStage { LISTENING, MATCHING, FINDING }

private class Resolution(
    val result: RecognitionResult,
    val track: MusicTrack?,
)

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@HiltViewModel
class RecognitionViewModel
    @Inject
    constructor(
        private val recognitionRepository: MusicRecognitionRepository,
        private val historyRepository: RecognitionHistoryRepository,
        private val resolver: RecognizedTrackResolver,
    ) : ViewModel() {
        private val resolution = MutableStateFlow<Resolution?>(null)

        val screenState: StateFlow<RecognitionScreenState> =
            combine(recognitionRepository.status, resolution) { status, resolved -> screenStateOf(status, resolved) }
                .stateIn(
                    viewModelScope,
                    SharingStarted.WhileSubscribed(5_000),
                    screenStateOf(recognitionRepository.status.value, null),
                )

        /** The newest match, read by the screen to start its lookup. */
        val status: StateFlow<RecognitionStatus> = recognitionRepository.status

        val micLevel: StateFlow<Float> = recognitionRepository.micLevel

        private val searchQuery = MutableStateFlow("")
        val query: StateFlow<String> = searchQuery

        val history: StateFlow<List<RecognitionHistoryEntity>> =
            searchQuery
                .flatMapLatest { historyRepository.search(it) }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        private var recognitionJob: Job? = null
        private var resolveJob: Job? = null
        private var resolvingFor: RecognitionResult? = null
        private var historyJob: Job? = null

        fun hasRecordPermission(): Boolean = recognitionRepository.hasRecordPermission()

        fun startRecognition() {
            if (recognitionJob?.isActive == true) return
            recognitionJob = viewModelScope.launch { recognitionRepository.recognize() }
        }

        fun recognizeFile(uri: Uri) {
            if (recognitionJob?.isActive == true) return
            recognitionJob = viewModelScope.launch { recognitionRepository.recognizeFile(uri) }
        }

        fun cancel() {
            recognitionJob?.cancel()
            recognitionJob = null
            recognitionRepository.reset()
        }

        /** On screen entry, clear a previous result but never interrupt a running recognition. */
        fun clearResultOnEnter() {
            when (recognitionRepository.status.value) {
                is RecognitionStatus.Success,
                is RecognitionStatus.NoMatch,
                is RecognitionStatus.Error,
                -> recognitionRepository.reset()

                else -> Unit
            }
        }

        /**
         * Looks up the playable track for a new match, then saves it to history with the id found.
         * Only the recognize screen calls this, so the history screen's instance never repeats the lookup.
         */
        fun onRecognized(result: RecognitionResult) {
            if (resolvingFor === result) return
            resolvingFor = result
            resolveJob?.cancel()
            resolveJob =
                viewModelScope.launch {
                    val track = resolver.resolve(result)
                    resolution.value = Resolution(result, track)
                    historyRepository.save(result.copy(youtubeVideoId = track?.videoId ?: result.youtubeVideoId))
                }
        }

        /** Resolves a history row the way a new match is; [onResolved] gets null when only search can find it. */
        fun resolveHistoryItem(
            item: RecognitionHistoryEntity,
            onResolved: (MusicTrack?) -> Unit,
        ) {
            if (historyJob?.isActive == true) return
            historyJob = viewModelScope.launch { onResolved(resolver.resolve(item.toRecognitionResult())) }
        }

        fun onQueryChange(value: String) {
            searchQuery.value = value
        }

        fun delete(id: Long) = viewModelScope.launch { historyRepository.delete(id) }

        fun clearHistory() = viewModelScope.launch { historyRepository.clearAll() }

        companion object {
            fun searchQueryFor(
                title: String,
                artist: String,
            ): String = listOf(title, artist).filter { it.isNotBlank() }.joinToString(" ")
        }
    }

private fun screenStateOf(
    status: RecognitionStatus,
    resolution: Resolution?,
): RecognitionScreenState =
    when (status) {
        RecognitionStatus.Ready -> {
            RecognitionScreenState.Idle
        }

        RecognitionStatus.Listening -> {
            RecognitionScreenState.Active(RecognitionStage.LISTENING)
        }

        RecognitionStatus.Processing -> {
            RecognitionScreenState.Active(RecognitionStage.MATCHING)
        }

        is RecognitionStatus.Success -> {
            if (resolution?.result === status.result) {
                RecognitionScreenState.Found(status.result, resolution.track)
            } else {
                RecognitionScreenState.Active(RecognitionStage.FINDING)
            }
        }

        is RecognitionStatus.NoMatch -> {
            RecognitionScreenState.NoMatch
        }

        is RecognitionStatus.Error -> {
            RecognitionScreenState.Failed(status.message)
        }
    }
