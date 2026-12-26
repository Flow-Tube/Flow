package io.github.aedev.flow.ui.screens.lockscreen

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.data.localmedia.LocalMediaIds
import io.github.aedev.flow.data.lyrics.LyricsEntry
import io.github.aedev.flow.data.lyrics.LyricsHelper
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.player.EnhancedMusicPlayerManager
import io.github.aedev.flow.ui.components.musicplayer.lyrics.playerLyricLineEntries
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** A song's synced lines for the lock screen player, with the offset the user set for it. */
@Immutable
internal class LockScreenLyrics(
    val videoId: String,
    val lines: List<LyricsEntry>,
    val offsetMs: Long,
)

/**
 * The current song's synced lyrics, looked up only while the lock screen player is on screen: it is
 * collected with the activity's lifecycle, and lyrics the music player already shows are reused.
 */
@HiltViewModel
internal class LockScreenLyricsViewModel
    @Inject
    constructor(
        private val lyricsHelper: LyricsHelper,
    ) : ViewModel() {
        @OptIn(ExperimentalCoroutinesApi::class)
        val lyrics: StateFlow<LockScreenLyrics?> =
            combine(EnhancedMusicPlayerManager.currentTrack, lyricsHelper.shown) { track, shown ->
                track to shown?.takeIf { track != null && it.videoId == track.videoId && it.entries.isNotEmpty() }
            }.distinctUntilChanged()
                .flatMapLatest { (track, shown) ->
                    when {
                        track == null -> {
                            flowOf(null)
                        }

                        shown != null -> {
                            flowOf(LockScreenLyrics(track.videoId, playerLyricLineEntries(shown.entries), shown.syncOffsetMs))
                        }

                        else -> {
                            flow {
                                emit(null)
                                emit(lookUp(track))
                            }
                        }
                    }
                }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

        private suspend fun lookUp(track: MusicTrack): LockScreenLyrics? {
            if (LocalMediaIds.isLocal(track.videoId)) return null
            val answer =
                runCatching {
                    lyricsHelper.getLyrics(track.videoId, track.title, track.artist, track.duration, track.album.ifBlank { null })
                }.getOrNull() ?: return null
            val entries = answer.first.takeIf(lyricsHelper::entriesAreSynced) ?: return null
            return LockScreenLyrics(track.videoId, playerLyricLineEntries(entries), lyricsHelper.syncOffset(track.videoId) ?: 0L)
        }

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }
