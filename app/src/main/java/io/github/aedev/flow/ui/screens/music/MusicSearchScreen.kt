package io.github.aedev.flow.ui.screens.music

import android.app.Activity
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.SearchType
import io.github.aedev.flow.data.music.model.MusicArtist
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.innertube.models.SongItem
import io.github.aedev.flow.innertube.pages.MoodAndGenres
import io.github.aedev.flow.innertube.pages.parseYouTubeViewCount
import io.github.aedev.flow.ui.components.layout.navigation.LocalMediaNavigator
import io.github.aedev.flow.ui.components.music.search.MusicSearchBar
import io.github.aedev.flow.utils.YouTubeLink
import io.github.aedev.flow.utils.asMusic
import io.github.aedev.flow.utils.canVoiceSearch
import io.github.aedev.flow.utils.launchVoiceSearch
import io.github.aedev.flow.utils.parseYouTubeLink
import kotlinx.coroutines.delay

private const val FOCUS_DELAY_MS = 100L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicSearchScreen(
    onBackClick: () -> Unit,
    onTrackClick: (MusicTrack, List<MusicTrack>, String?) -> Unit,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onChannelClick: (String) -> Unit,
    onPlaylistClick: (String) -> Unit,
    onMoodClick: (MoodAndGenres.Item) -> Unit,
    onMoodsSeeAll: () -> Unit,
    onStartRadio: (MusicTrack) -> Unit,
    onPlayWatchPlaylist: suspend (playlistId: String, params: String?, shuffle: Boolean) -> Boolean,
    initialQuery: String? = null,
    viewModel: MusicSearchViewModel = hiltViewModel(),
) {
    val query by viewModel.query.collectAsState()
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val mediaNavigator = LocalMediaNavigator.current

    // Only the first visit focuses the field: coming back from a result, or from a pasted link that
    // played at once, would otherwise put the keyboard over what was found.
    var entered by rememberSaveable { mutableStateOf(false) }

    // When opened with a preset query (e.g. from music recognition), run the search instead of auto-focusing.
    LaunchedEffect(Unit) {
        if (entered) return@LaunchedEffect
        entered = true
        if (!initialQuery.isNullOrBlank()) {
            viewModel.onQueryChange(initialQuery)
            viewModel.performSearch(initialQuery)
            keyboardController?.hide()
        } else if (viewModel.opensKeyboard()) {
            delay(FOCUS_DELAY_MS)
            focusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    BackHandler(enabled = uiState.isSearching && uiState.isTyping) {
        focusManager.clearFocus(force = true)
        viewModel.returnToResults()
    }

    fun dismissSearchInput() {
        keyboardController?.hide()
        focusManager.clearFocus(force = true)
    }

    val voiceSearchAvailable = remember(context) { canVoiceSearch(context) }
    val voiceSearchLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.StartActivityForResult(),
        ) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                val spokenText = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
                if (!spokenText.isNullOrBlank()) {
                    viewModel.onQueryChange(spokenText)
                    viewModel.performSearch(spokenText, SearchType.VOICE)
                    dismissSearchInput()
                }
            }
        }

    val deepFlowActive by viewModel.deepFlowActive.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            MusicSearchBar(
                query = query,
                onQueryChange = viewModel::onQueryChange,
                onSearch = {
                    val link = parseYouTubeLink(query.trim())
                    when {
                        link == null -> {
                            viewModel.performSearch()
                        }

                        link is YouTubeLink.Search -> {
                            viewModel.onQueryChange(link.query)
                            viewModel.performSearch(link.query)
                        }

                        !mediaNavigator.openLink(link.asMusic()) -> {
                            Toast.makeText(context, R.string.link_not_supported, Toast.LENGTH_SHORT).show()
                        }
                    }
                    focusManager.clearFocus(force = true)
                },
                onBackClick = onBackClick,
                onClearClick = { viewModel.onQueryChange("") },
                onFieldFocused = viewModel::startTyping,
                onVoiceSearchClick =
                    if (voiceSearchAvailable) {
                        { launchVoiceSearch(context.getString(R.string.voice_search_prompt), voiceSearchLauncher::launch) }
                    } else {
                        null
                    },
                focusRequester = focusRequester,
                privateKeyboard = deepFlowActive,
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0.dp),
    ) { padding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding),
        ) {
            MusicSearchBody(
                viewModel = viewModel,
                onTrackClick = onTrackClick,
                onAlbumClick = onAlbumClick,
                onArtistClick = onArtistClick,
                onChannelClick = onChannelClick,
                onPlaylistClick = onPlaylistClick,
                onMoodClick = onMoodClick,
                onMoodsSeeAll = onMoodsSeeAll,
                onStartRadio = onStartRadio,
                onPlayWatchPlaylist = onPlayWatchPlaylist,
                dismissSearchInput = ::dismissSearchInput,
                onFillSuggestion = viewModel::onQueryChange,
            )
        }
    }
}

// Helper to convert SongItem to MusicTrack (shared with the TV search screen)
internal fun convertSongToMusicTrack(item: SongItem): MusicTrack =
    MusicTrack(
        videoId = item.id,
        title = item.title,
        artist = item.artists.joinToString { it.name },
        thumbnailUrl = item.thumbnail,
        duration = item.duration ?: 0,
        views = parseYouTubeViewCount(item.viewCountText),
        sourceUrl = "https://www.youtube.com/watch?v=${item.id}",
        album = item.album?.name ?: "Unknown Album",
        channelId = item.artists.firstOrNull()?.id ?: "",
        isExplicit = item.explicit,
        isVideoSong = item.isVideoTrack,
        isPodcastEpisode = item.isPodcastEpisode,
        podcastId = item.podcastId,
        artists = item.artists.map { MusicArtist(it.name, it.id) },
    )
