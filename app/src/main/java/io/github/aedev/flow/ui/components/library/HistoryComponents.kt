package io.github.aedev.flow.ui.components.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.VideoHistoryEntry
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.model.toMusicTrack
import io.github.aedev.flow.data.model.toVideo
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.ui.components.layout.flowBottomContentPadding
import io.github.aedev.flow.ui.components.shared.FastScrollbar
import io.github.aedev.flow.ui.components.shared.FlowFilterChip
import io.github.aedev.flow.ui.components.shared.LoadMoreNearEnd
import io.github.aedev.flow.ui.components.shared.MediaRowAction
import io.github.aedev.flow.ui.components.shared.MediaShortCard
import io.github.aedev.flow.ui.components.shared.MediaThumbnailDefaults
import io.github.aedev.flow.ui.components.shared.ShortCardDefaults
import io.github.aedev.flow.ui.components.shared.animateMediaListItem
import io.github.aedev.flow.ui.components.shared.card.smallThumbnails
import io.github.aedev.flow.ui.screens.history.HistoryContentFilter
import io.github.aedev.flow.ui.screens.history.HistoryRow
import io.github.aedev.flow.ui.screens.history.HistorySort
import io.github.aedev.flow.ui.utils.StayAtStart
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private val FilterRowPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
private val SectionHeaderPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
private val ShortsRowPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)
private val ItemSpacing = 4.dp
private const val DAYS_IN_WEEK = 7
private const val MILLIS_PER_DAY = 24L * 60L * 60L * 1000L
private const val SECTION_HEADER_KEY_PREFIX = "header-"
private val ScrollbarInset = 8.dp

@Composable
internal fun HistoryFilterRow(
    shortsEnabled: Boolean,
    selectedFilter: HistoryContentFilter,
    onFilterSelected: (HistoryContentFilter) -> Unit,
    selectedSort: HistorySort,
    onSortSelected: (HistorySort) -> Unit,
    selectedYear: Int?,
    availableYears: List<Int>,
    onYearSelected: (Int?) -> Unit,
) {
    var sortExpanded by remember { mutableStateOf(false) }
    var yearExpanded by remember { mutableStateOf(false) }
    val visibleFilters =
        remember(shortsEnabled) {
            HistoryContentFilter.entries.filter { shortsEnabled || it != HistoryContentFilter.Shorts }
        }

    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = FilterRowPadding,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(items = visibleFilters, key = { it.name }) { filter ->
            FlowFilterChip(
                label = filter.label(),
                selected = selectedFilter == filter,
                onClick = { onFilterSelected(filter) },
            )
        }

        item(key = "sort") {
            Box {
                FlowFilterChip(
                    label = selectedSort.label(),
                    selected = selectedSort != HistorySort.Newest,
                    onClick = { sortExpanded = true },
                )
                DropdownMenu(
                    expanded = sortExpanded,
                    onDismissRequest = { sortExpanded = false },
                ) {
                    HistorySort.entries.forEach { sort ->
                        DropdownMenuItem(
                            text = { Text(sort.label()) },
                            onClick = {
                                sortExpanded = false
                                onSortSelected(sort)
                            },
                        )
                    }
                }
            }
        }

        item(key = "year") {
            Box {
                FlowFilterChip(
                    label = selectedYear?.toString() ?: stringResource(R.string.history_filter_all_years),
                    selected = selectedYear != null,
                    onClick = { yearExpanded = true },
                )
                DropdownMenu(
                    expanded = yearExpanded,
                    onDismissRequest = { yearExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.history_filter_all_years)) },
                        onClick = {
                            yearExpanded = false
                            onYearSelected(null)
                        },
                    )
                    availableYears.forEach { year ->
                        DropdownMenuItem(
                            text = { Text(year.toString()) },
                            onClick = {
                                yearExpanded = false
                                onYearSelected(year)
                            },
                        )
                    }
                }
            }
        }
    }
}

/** The loaded history by day. A new [query] (filter, search, sort or year) starts the list from the top. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HistoryList(
    pages: LazyPagingItems<HistoryRow>,
    selectedFilter: HistoryContentFilter,
    onVideoClick: (MusicTrack) -> Unit,
    onShortClick: (row: List<Video>, tapped: Video) -> Unit,
    onMusicClick: (MusicTrack, List<MusicTrack>) -> Unit,
    onRemove: (VideoHistoryEntry) -> Unit,
    query: String = "",
) {
    val loaded = pages.itemSnapshotList
    val sections = remember(loaded) { historySections(loaded.items) }
    val musicQueue =
        remember(loaded) {
            loaded.items.filter { it.entry.isMusic }.map { it.entry.toMusicTrack() }
        }
    val today = remember(loaded) { startOfDay(System.currentTimeMillis()) }
    val listState = rememberLazyListState()
    listState.StayAtStart(
        sections
            .firstOrNull()
            ?.rows
            ?.first()
            ?.value
            ?.entry
            ?.videoId,
    )
    var listedQuery by rememberSaveable { mutableStateOf(query) }
    LaunchedEffect(query) {
        if (query != listedQuery) {
            listedQuery = query
            listState.scrollToItem(0)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val small = smallThumbnails()
        val thumbnailWidth = remember(maxWidth, small) { libraryListThumbnailWidth(maxWidth, small) }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = flowBottomContentPadding()),
            verticalArrangement = Arrangement.spacedBy(ItemSpacing),
        ) {
            sections.forEach { section ->
                stickyHeader(key = SECTION_HEADER_KEY_PREFIX + section.key, contentType = "header") {
                    HistorySectionHeader(
                        timestamp =
                            section.rows
                                .first()
                                .value.entry.timestamp,
                        today = today,
                    )
                }

                val (shorts, regular) =
                    when (selectedFilter) {
                        HistoryContentFilter.Shorts -> section.rows to emptyList()
                        HistoryContentFilter.All -> section.rows.partition { it.value.entry.isShort && !it.value.entry.isMusic }
                        else -> emptyList<IndexedValue<HistoryRow>>() to section.rows
                    }

                items(
                    items = regular,
                    key = { it.value.entry.videoId },
                    contentType = { if (it.value.entry.isMusic) "track" else "video" },
                ) { row ->
                    pages.notePlace(row.index)
                    HistoryEntryRow(
                        entry = row.value.entry,
                        musicQueue = musicQueue,
                        onVideoClick = onVideoClick,
                        onMusicClick = onMusicClick,
                        onRemove = onRemove,
                        thumbnailWidth = thumbnailWidth,
                        modifier = animateMediaListItem(),
                    )
                }

                if (shorts.isNotEmpty()) {
                    item(key = "shorts-${section.key}", contentType = "shorts") {
                        pages.notePlace(shorts.last().index)
                        ShortsHistoryRow(
                            rows = shorts.map { it.value },
                            onShortClick = onShortClick,
                            onRemove = onRemove,
                        )
                    }
                }
            }
        }

        FastScrollbar(
            state = listState,
            modifier =
                Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .padding(vertical = ScrollbarInset),
            tickKey = { listState.firstVisibleSectionTimestamp() },
            bubble = {
                val sectionTimestamp by remember(listState) {
                    derivedStateOf { listState.firstVisibleSectionTimestamp() }
                }
                sectionTimestamp?.let { timestamp ->
                    Text(
                        text = sectionTitle(timestamp, today),
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
            },
        )
    }
}

/** Tells paging how far the list has come; a refresh can leave it shorter than the rows still on screen. */
private fun LazyPagingItems<HistoryRow>.notePlace(index: Int) {
    if (index < itemCount) get(index)
}

@Composable
internal fun HistorySectionHeader(
    timestamp: Long,
    today: Long,
) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Text(
            text = sectionTitle(timestamp, today),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(SectionHeaderPadding),
        )
    }
}

@Composable
internal fun HistoryEntryRow(
    entry: VideoHistoryEntry,
    musicQueue: List<MusicTrack>,
    onVideoClick: (MusicTrack) -> Unit,
    onMusicClick: (MusicTrack, List<MusicTrack>) -> Unit,
    onRemove: (VideoHistoryEntry) -> Unit,
    modifier: Modifier = Modifier,
    thumbnailWidth: Dp = MediaThumbnailDefaults.VideoWidth,
) {
    val track = remember(entry) { entry.toMusicTrack() }
    val removeLabel = stringResource(R.string.remove_from_history)

    LibraryMediaListRow(
        track = track,
        video = remember(entry) { entry.toVideo() },
        isMusic = entry.isMusic,
        title = entry.title.ifBlank { entry.videoId },
        onVideoClick = { onVideoClick(track) },
        onMusicClick = { onMusicClick(track, musicQueue) },
        removeLabel = removeLabel,
        onRemove = { onRemove(entry) },
        showWatchProgress = true,
        modifier = modifier,
        subtitle = entry.channelName.takeIf { it.isNotBlank() },
        durationSeconds = (entry.duration / 1000L).toInt(),
        thumbnailWidth = thumbnailWidth,
    ) {
        MediaRowAction(
            icon = Icons.Default.Close,
            contentDescription = removeLabel,
            onClick = { onRemove(entry) },
        )
    }
}

@Composable
internal fun ShortsHistoryRow(
    rows: List<HistoryRow>,
    onShortClick: (row: List<Video>, tapped: Video) -> Unit,
    onRemove: (VideoHistoryEntry) -> Unit,
) {
    val rowVideos =
        remember(rows) {
            rows.map { it.shortVideo ?: it.entry.toVideo() }
        }
    val entriesById = remember(rows) { rows.associate { it.entry.videoId to it.entry } }
    val removeLabel = stringResource(R.string.remove_from_history)

    LazyRow(
        contentPadding = ShortsRowPadding,
        horizontalArrangement = Arrangement.spacedBy(ShortCardDefaults.Spacing),
    ) {
        items(
            items = rowVideos,
            key = Video::id,
            contentType = { "short" },
        ) { video ->
            MediaShortCard(
                video = video,
                onClick = { onShortClick(rowVideos, video) },
                trailingContent = {
                    IconButton(onClick = { entriesById[video.id]?.let(onRemove) }) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = removeLabel,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            )
        }
    }
}

@Composable
internal fun HistoryContentFilter.label(): String =
    when (this) {
        HistoryContentFilter.All -> stringResource(R.string.view_all_button_label)
        HistoryContentFilter.Unfinished -> stringResource(R.string.history_tab_unfinished)
        HistoryContentFilter.Videos -> stringResource(R.string.history_tab_videos)
        HistoryContentFilter.Shorts -> stringResource(R.string.history_tab_shorts)
        HistoryContentFilter.Music -> stringResource(R.string.nav_music)
        HistoryContentFilter.LocalVideos -> stringResource(R.string.history_tab_local_videos)
        HistoryContentFilter.LocalMusic -> stringResource(R.string.history_tab_local_music)
    }

@Composable
internal fun HistorySort.label(): String =
    when (this) {
        HistorySort.Newest -> stringResource(R.string.history_sort_newest)
        HistorySort.Oldest -> stringResource(R.string.history_sort_oldest)
    }

internal fun startOfDay(timestamp: Long): Long =
    Calendar
        .getInstance()
        .apply {
            timeInMillis = timestamp
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

internal fun historySectionKey(timestamp: Long): String = startOfDay(timestamp).toString()

/** One day of the loaded History rows, each with its position in the paged list. */
internal data class HistorySection(
    val key: String,
    val rows: List<IndexedValue<HistoryRow>>,
)

/** Splits the loaded rows into days, in list order; a day that comes back later stays one section. */
internal fun historySections(rows: List<HistoryRow>): List<HistorySection> =
    rows
        .withIndex()
        .groupBy { historySectionKey(it.value.entry.timestamp) }
        .map { (key, dayRows) -> HistorySection(key, dayRows) }

private fun LazyListState.firstVisibleSectionTimestamp(): Long? =
    layoutInfo.visibleItemsInfo.firstNotNullOfOrNull { item ->
        (item.key as? String)
            ?.takeIf { it.startsWith(SECTION_HEADER_KEY_PREFIX) }
            ?.removePrefix(SECTION_HEADER_KEY_PREFIX)
            ?.toLongOrNull()
    }

@Composable
internal fun sectionTitle(
    timestamp: Long,
    today: Long,
): String {
    val locale = Locale.getDefault()
    val weekdayFormat = remember(locale) { SimpleDateFormat("EEEE", locale) }
    val dateFormat = remember(locale) { SimpleDateFormat("MMMM d, yyyy", locale) }
    val target = startOfDay(timestamp)
    val diffDays = ((today - target) / MILLIS_PER_DAY).toInt()

    return when (diffDays) {
        0 -> stringResource(R.string.time_today)
        1 -> stringResource(R.string.time_yesterday)
        in 2 until DAYS_IN_WEEK -> weekdayFormat.format(target)
        else -> dateFormat.format(target)
    }
}
