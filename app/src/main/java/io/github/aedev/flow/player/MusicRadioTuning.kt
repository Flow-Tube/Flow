package io.github.aedev.flow.player

import io.github.aedev.flow.innertube.pages.RadioFilter
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The filters of the running station and which one plays. A pick shows as selected at once and goes
 * to the service, which [confirm]s it when its songs are in, or [revert]s to the one still playing.
 */
internal class MusicRadioTuning {
    private val _filters = MutableStateFlow<List<RadioFilter>>(emptyList())
    val filters: StateFlow<List<RadioFilter>> = _filters.asStateFlow()

    private val _picks = MutableSharedFlow<RadioFilter>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val picks: SharedFlow<RadioFilter> = _picks.asSharedFlow()

    @Volatile
    private var stationId: String? = null

    @Volatile
    private var playingId: String? = null

    /** True while a filter other than the station's own mix plays. */
    val isTuned: Boolean get() = playingId != stationId

    /** A new station's [filters], or none when it has no choice to offer. */
    fun offer(filters: List<RadioFilter>) {
        stationId = filters.firstOrNull { it.selected }?.playlistId
        playingId = stationId
        _filters.value = filters.takeIf { it.size > 1 }.orEmpty()
    }

    fun clear() = offer(emptyList())

    fun pick(filter: RadioFilter) {
        if (_filters.value.none { it.playlistId == filter.playlistId && !it.selected }) return
        select(filter.playlistId)
        _picks.tryEmit(filter)
    }

    fun confirm(filter: RadioFilter) {
        playingId = filter.playlistId
    }

    fun revert() = select(playingId)

    private fun select(playlistId: String?) {
        _filters.update { filters -> filters.map { it.copy(selected = it.playlistId == playlistId) } }
    }
}
