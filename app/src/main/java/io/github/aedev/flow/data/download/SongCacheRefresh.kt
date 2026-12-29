package io.github.aedev.flow.data.download

import android.util.Log
import androidx.media3.datasource.cache.SimpleCache
import io.github.aedev.flow.data.account.AccountAudio
import io.github.aedev.flow.data.local.MusicAudioQuality
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.di.MusicCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.Optional
import javax.inject.Inject

/** Empties the song cache once when the account's better streams become available, or cached songs would never use them. */
class SongCacheRefresh
    @Inject
    constructor(
        @MusicCache private val musicCache: SimpleCache,
        private val account: Optional<AccountAudio>,
        private val preferences: PlayerPreferences,
    ) {
        /** @param inUse the songs the player may be reading, which keep the file they are on. */
        suspend fun run(inUse: () -> Set<String>) {
            val source = account.orElse(null) ?: return
            source.wantsFreshSongs.filter { it }.collect {
                if (preferences.musicAudioQuality.first() in setOf(MusicAudioQuality.LOW, MusicAudioQuality.MEDIUM)) return@collect
                val keep = inUse()
                withContext(Dispatchers.IO) { musicCache.keys.filterNot { it in keep }.forEach(musicCache::removeResource) }
                Log.i("SongCacheRefresh", "Song cache emptied once for the account's streams")
                source.onSongsRefreshed()
            }
        }
    }
