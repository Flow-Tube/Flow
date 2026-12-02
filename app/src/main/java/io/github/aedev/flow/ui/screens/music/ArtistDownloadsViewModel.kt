package io.github.aedev.flow.ui.screens.music

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.R
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.video.BackgroundDownloadQueuer
import io.github.aedev.flow.ui.screens.music.collection.CollectionMessage
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Downloads an artist's top songs as loose songs, skipping the ones already saved. The batch runs in
 * the queuer, so it carries on after the page closes; its result is announced when it finishes.
 */
@HiltViewModel
internal class ArtistDownloadsViewModel
    @Inject
    constructor(
        private val queuer: BackgroundDownloadQueuer,
    ) : ViewModel() {
        private val _messages = Channel<CollectionMessage>(Channel.BUFFERED)
        val messages: Flow<CollectionMessage> = _messages.receiveAsFlow()

        /** How far each artist's top songs download has got, keyed by channel id, while it runs. */
        val progress: StateFlow<Map<String, Float>> =
            queuer.batches
                .map { batches ->
                    batches.values
                        .filter { !it.isFinished && it.collectionId.startsWith(BATCH_PREFIX) }
                        .associate { batch ->
                            channelIdOf(batch.collectionId) to if (batch.total == 0) 1f else batch.processed.toFloat() / batch.total
                        }
                }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(SHARING_TIMEOUT_MS), emptyMap())

        init {
            viewModelScope.launch {
                queuer.batches.collect { batches ->
                    batches.values.filter { it.isFinished && it.collectionId.startsWith(BATCH_PREFIX) }.forEach { batch ->
                        queuer.clearBatch(batch.collectionId)
                        _messages.send(
                            if (batch.queued > 0) {
                                CollectionMessage(
                                    pluralRes = R.plurals.songs_download_queued,
                                    count = batch.queued,
                                    args = listOf(batch.queued),
                                )
                            } else {
                                CollectionMessage(stringRes = R.string.songs_download_nothing_new)
                            },
                        )
                    }
                }
            }
        }

        fun downloadTopSongs(
            channelId: String,
            tracks: List<MusicTrack>,
            downloadedIds: Set<String>,
        ) {
            if (queuer.batches.value[batchId(channelId)]?.isFinished == false) return
            val toQueue = tracks.distinctBy { it.videoId }.filterNot { it.videoId in downloadedIds }
            viewModelScope.launch {
                if (toQueue.isEmpty()) {
                    _messages.send(CollectionMessage(stringRes = R.string.songs_download_nothing_new))
                    return@launch
                }
                _messages.send(
                    CollectionMessage(pluralRes = R.plurals.songs_downloading, count = toQueue.size, args = listOf(toQueue.size)),
                )
                queuer.queueSongs(batchId(channelId), toQueue)
            }
        }

        internal companion object {
            private const val BATCH_PREFIX = "artist:"
            private const val BATCH_SUFFIX = ":top"
            private const val SHARING_TIMEOUT_MS = 5_000L

            fun batchId(channelId: String): String = "$BATCH_PREFIX$channelId$BATCH_SUFFIX"

            fun channelIdOf(batchId: String): String = batchId.removePrefix(BATCH_PREFIX).removeSuffix(BATCH_SUFFIX)
        }
    }
