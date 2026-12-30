package io.github.aedev.flow.ui.components.shared

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import io.github.aedev.flow.data.model.Comment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** What one press of "Keep searching" reads at most, so a rare word never walks a whole section. */
private const val PAGES_PER_PRESS = 25

/** New matches that end a press early. */
private const val MATCHES_PER_PRESS = 20
private const val TYPING_PAUSE_MS = 200L

/** How long a request may take to show as started, and its comments to arrive once it ended. */
private const val PAGE_SETTLE_MS = 500L

/** The words of the comment search in force, so every comment and reply can mark them. */
internal val LocalCommentSearchTerms = compositionLocalOf { emptyList<String>() }

/** The comments a search looks through and how to load more of them, as the sheet last had them. */
internal data class SearchedComments(
    val comments: List<Comment>,
    val hasMore: Boolean,
    val isLoadingMore: Boolean,
    val onLoadMore: () -> Unit,
)

/**
 * A search through the comments loaded so far, since YouTube has no comment search. It never loads
 * a page by itself: only [searchMore] does.
 */
@Stable
internal class CommentSearchState(
    private val scope: CoroutineScope,
    private val source: State<SearchedComments>,
) {
    var isOpen by mutableStateOf(false)
        private set
    var query by mutableStateOf("")
    var terms by mutableStateOf(emptyList<String>())
        private set
    var isReading by mutableStateOf(false)
        private set
    private var reading: Job? = null
    private val matcher = CommentMatcher()

    val isSearching: Boolean get() = terms.isNotEmpty()

    fun open() {
        isOpen = true
    }

    fun close() {
        isOpen = false
        query = ""
        apply("")
    }

    fun apply(query: String) {
        terms = commentSearchTerms(query)
        stopReading()
    }

    fun filter(comments: List<Comment>): List<Comment> = if (isSearching) comments.filter { matcher.matchesThread(it, terms) } else comments

    /** The comments shown only because of a reply under them. */
    fun foundInReplies(comments: List<Comment>): List<Comment> =
        if (isSearching) comments.filter { !matcher.matches(it, terms) && matcher.matchesThread(it, terms) } else emptyList()

    fun searchMore() {
        if (isReading) return
        isReading = true
        reading =
            scope.launch {
                val enough = filter(source.value.comments).size + MATCHES_PER_PRESS
                var pages = 0
                while (pages < PAGES_PER_PRESS && source.value.hasMore && readPage()) {
                    pages++
                    if (filter(source.value.comments).size >= enough) break
                }
                isReading = false
            }
    }

    fun stopReading() {
        reading?.cancel()
        isReading = false
    }

    /** Whether a page arrived; one that failed or brought nothing ends the reading. */
    private suspend fun readPage(): Boolean {
        val before = source.value.comments.size
        source.value.onLoadMore()
        withTimeoutOrNull(PAGE_SETTLE_MS) { snapshotFlow { source.value.isLoadingMore }.first { it } }
        snapshotFlow { source.value.isLoadingMore }.first { !it }
        return withTimeoutOrNull(PAGE_SETTLE_MS) { snapshotFlow { source.value.comments.size }.first { it > before } } != null
    }
}

/** The search over [source], kept while [key] is the same video; another [filter] stops its reading. */
@Composable
internal fun rememberCommentSearch(
    key: Any?,
    filter: CommentSortFilter,
    source: SearchedComments,
): CommentSearchState {
    val scope = rememberCoroutineScope()
    val latestSource = rememberUpdatedState(source)
    val state = remember(key) { CommentSearchState(scope, latestSource) }
    LaunchedEffect(state, state.query) {
        if (state.query.isNotBlank()) delay(TYPING_PAUSE_MS)
        state.apply(state.query)
    }
    DisposableEffect(state, filter) { onDispose(state::stopReading) }
    return state
}

/** The text with every find of [terms] marked. */
@Composable
internal fun AnnotatedString.withFinds(
    terms: List<String>,
    background: Color,
    color: Color,
): AnnotatedString =
    remember(this, terms, background, color) {
        val finds = foundRanges(text, terms)
        if (finds.isEmpty()) {
            this
        } else {
            buildAnnotatedString {
                append(this@withFinds)
                finds.forEach { addStyle(SpanStyle(color = color, background = background), it.first, it.last + 1) }
            }
        }
    }
