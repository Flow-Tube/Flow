package io.github.aedev.flow.ui.components.shared

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.aedev.flow.R
import io.github.aedev.flow.data.lyrics.LyricsHelper

/** The name shown for a lyrics source. Lyrics from a file already carry a readable one, which stays. */
@Composable
internal fun lyricsSourceName(source: String): String = SourceNames[source]?.let { stringResource(it) } ?: source

private val SourceNames =
    mapOf(
        "Limusic" to R.string.lyrics_provider_limusic,
        "BetterLyrics" to R.string.lyrics_provider_better_lyrics,
        "LrcRed" to R.string.lyrics_provider_lrc_red,
        "LyricsPlus" to R.string.lyrics_provider_lyrics_plus,
        "SimpMusic" to R.string.lyrics_provider_simpmusic,
        "KuGou" to R.string.lyrics_provider_kugou,
        "Paxsenix" to R.string.lyrics_provider_paxsenix,
        "LrcLib" to R.string.lyrics_provider_lrclib,
        "Unison" to R.string.lyrics_provider_unison,
        "NetEase" to R.string.lyrics_provider_netease,
        "AMLL" to R.string.lyrics_provider_amll,
        "YouTubeSubtitle" to R.string.lyrics_provider_youtube_captions,
        "YouTube" to R.string.lyrics_provider_youtube_music,
        LyricsHelper.EDITED_SOURCE to R.string.lyrics_source_edited,
        LyricsHelper.UNKNOWN_SOURCE to R.string.lyrics_source_saved,
    )
