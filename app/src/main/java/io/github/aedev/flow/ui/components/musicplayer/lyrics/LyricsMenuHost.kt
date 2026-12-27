package io.github.aedev.flow.ui.components.musicplayer.lyrics

import android.content.ClipData
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import io.github.aedev.flow.R
import io.github.aedev.flow.data.lyrics.LyricsCandidate
import io.github.aedev.flow.data.lyrics.LyricsEntry
import io.github.aedev.flow.data.lyrics.lrcText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The lyrics a menu acts on and the actions it calls, shared by every surface that opens the menu. */
@Immutable
internal class LyricsMenuModel(
    val trackTitle: String,
    val trackArtist: String,
    val artworkUrl: String,
    val lyrics: String?,
    val syncedLyrics: List<LyricsEntry>,
    val positionProvider: () -> Long,
    val providerName: String,
    val alignPref: String,
    val syncOffsetMs: Long,
    val display: LyricsDisplayOptions,
    val candidates: List<LyricsCandidate>,
    val isBrowsing: Boolean,
    val onRefresh: () -> Unit,
    val onAlignChange: (String) -> Unit,
    val onDisplayChange: (LyricsDisplayOptions) -> Unit,
    val onAdjustOffset: (Long) -> Unit,
    val onResetOffset: () -> Unit,
    /** Null for a device song, whose lyrics only ever come from its own file. */
    val onBrowseSources: (() -> Unit)?,
    val onSearchSources: (title: String, artist: String) -> Unit,
    val onCancelBrowse: () -> Unit,
    val onSelectCandidate: (LyricsCandidate) -> Unit,
    val onApplyEditedLyrics: (String) -> Unit,
) {
    val hasLyrics: Boolean get() = !lyrics.isNullOrBlank() || syncedLyrics.isNotEmpty()
}

/** Which of the lyrics menu's sheets and dialogs are open. The sync row is drawn by the surface that hosts the menu. */
@Stable
internal class LyricsMenuState {
    var actionsOpen by mutableStateOf(false)
    var sourcesOpen by mutableStateOf(false)
    var editOpen by mutableStateOf(false)
    var syncControlsOpen by mutableStateOf(false)
    var shareOpen by mutableStateOf(false)

    fun closeAll() {
        actionsOpen = false
        sourcesOpen = false
        editOpen = false
        syncControlsOpen = false
        shareOpen = false
    }
}

@Composable
internal fun rememberLyricsMenuState(): LyricsMenuState = remember { LyricsMenuState() }

/**
 * The lyrics menu and the sheets it opens: sources, edit, share and the LRC save. [onOpenLyricsPage]
 * adds a row for surfaces that show lyrics outside the lyrics page.
 */
@Composable
internal fun LyricsMenuHost(
    state: LyricsMenuState,
    menu: LyricsMenuModel,
    onOpenLyricsPage: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    var pendingSaveText by remember { mutableStateOf<String?>(null) }
    val saveLauncher =
        rememberLauncherForActivityResult(
            // LRC is UTF-8 text; a text MIME keeps document providers, previews and
            // share targets treating the export as the plain text it is.
            ActivityResultContracts.CreateDocument("text/plain"),
        ) { uri ->
            val text = pendingSaveText
            pendingSaveText = null
            if (uri != null && text != null) {
                scope.launch(Dispatchers.IO) {
                    val ok =
                        runCatching {
                            context.contentResolver.openOutputStream(uri)?.use { out ->
                                out.write(text.toByteArray(Charsets.UTF_8))
                            } != null
                        }.getOrDefault(false)
                    withContext(Dispatchers.Main) {
                        Toast
                            .makeText(
                                context,
                                context.getString(if (ok) R.string.lyrics_saved else R.string.lyrics_save_failed),
                                Toast.LENGTH_SHORT,
                            ).show()
                    }
                }
            }
        }

    if (state.actionsOpen) {
        LyricsActionsSheet(
            hasLyrics = menu.hasLyrics,
            providerName = menu.providerName,
            alignPref = menu.alignPref,
            syncOffsetMs = menu.syncOffsetMs,
            display = menu.display,
            japaneseLyrics =
                remember(menu.lyrics, menu.syncedLyrics) {
                    isJapaneseLyrics(menu.syncedLyrics.map { it.text }.ifEmpty { menu.lyrics?.lines().orEmpty() })
                },
            hasTranslation = remember(menu.syncedLyrics) { menu.syncedLyrics.any { !it.translation.isNullOrBlank() } },
            onRefresh = menu.onRefresh,
            onChooseSource =
                menu.onBrowseSources?.let { browse ->
                    {
                        state.sourcesOpen = true
                        browse()
                    }
                },
            onEdit = { state.editOpen = true },
            onCopy = {
                val text = menu.lyrics ?: menu.syncedLyrics.joinToString("\n") { it.text }
                if (text.isNotBlank()) {
                    scope.launch {
                        clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(menu.trackTitle, text)))
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                            Toast
                                .makeText(context, R.string.lyrics_copied, Toast.LENGTH_SHORT)
                                .show()
                        }
                    }
                }
            },
            onSaveFile = {
                pendingSaveText = lrcText(menu.syncedLyrics, menu.lyrics)
                saveLauncher.launch(lyricsFileName(menu.trackTitle, menu.trackArtist, "lrc"))
            },
            onShare = { state.shareOpen = true },
            onAlignChange = menu.onAlignChange,
            onDisplayChange = menu.onDisplayChange,
            onAdjustSync = { state.syncControlsOpen = true },
            onOpenLyricsPage = onOpenLyricsPage,
            onDismiss = { state.actionsOpen = false },
        )
    }

    if (state.sourcesOpen) {
        LyricsSourcesSheet(
            candidates = menu.candidates,
            isBrowsing = menu.isBrowsing,
            currentProviderName = menu.providerName,
            initialTitle = menu.trackTitle,
            initialArtist = menu.trackArtist,
            onSearch = menu.onSearchSources,
            onSelect = {
                menu.onSelectCandidate(it)
                state.sourcesOpen = false
            },
            onDismiss = {
                menu.onCancelBrowse()
                state.sourcesOpen = false
            },
        )
    }

    if (state.shareOpen) {
        LyricsShareSheet(
            title = menu.trackTitle,
            artist = menu.trackArtist,
            artworkUrl = menu.artworkUrl,
            lines = remember(menu.lyrics, menu.syncedLyrics) { buildLines(menu.lyrics, menu.syncedLyrics) },
            positionProvider = menu.positionProvider,
            initialAlign = lyricsShareAlignFor(menu.alignPref),
            onDismiss = { state.shareOpen = false },
        )
    }

    if (state.editOpen) {
        LyricsEditDialog(
            initialText = lrcText(menu.syncedLyrics, menu.lyrics),
            onApply = menu.onApplyEditedLyrics,
            onDismiss = { state.editOpen = false },
        )
    }
}
