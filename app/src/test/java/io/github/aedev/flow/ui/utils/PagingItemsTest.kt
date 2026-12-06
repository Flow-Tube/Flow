package io.github.aedev.flow.ui.utils

import android.app.Application
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.unit.dp
import androidx.paging.PagingData
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.filter
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp")
class PagingItemsTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `peekOrNull returns loaded items and null outside the list`() {
        lateinit var pagingItems: LazyPagingItems<String>
        rule.setContent {
            pagingItems = flowOf(PagingData.from(listOf("a", "b", "c"))).collectAsLazyPagingItems()
        }
        rule.waitForIdle()

        assertThat(pagingItems.peekOrNull(0)).isEqualTo("a")
        assertThat(pagingItems.peekOrNull(2)).isEqualTo("c")
        assertThat(pagingItems.peekOrNull(3)).isNull()
        assertThat(pagingItems.peekOrNull(-1)).isNull()
    }

    @Test
    fun `a shrinking paged grid never shows a wrong item or a blank cell`() {
        val all = (0 until 40).map { "video$it" }
        val watched = MutableStateFlow(emptySet<String>())
        val pages = watched.map { ids -> PagingData.from(all).filter { it !in ids } }
        lateinit var pagingItems: LazyPagingItems<String>
        rule.setContent {
            pagingItems = pages.collectAsLazyPagingItems()
            LazyVerticalGrid(columns = GridCells.Fixed(4), modifier = Modifier.fillMaxSize()) {
                items(
                    count = pagingItems.itemCount,
                    key = { index -> pagingItems.peekOrNull(index) ?: "placeholder:$index" },
                    contentType = { index -> if (pagingItems.peekOrNull(index) == null) "placeholder" else "video" },
                ) { index ->
                    Text(
                        text = pagingItems[index].orEmpty(),
                        modifier = Modifier.height(16.dp).testTag(CELL),
                    )
                }
            }
        }
        rule.waitForIdle()
        assertThat(shownCells()).containsExactlyElementsIn(all).inOrder()

        val middle = all.filterNot { it == "video17" }
        markWatchedAndStepFrames(watched, setOf("video17"), before = all, after = middle) { pagingItems.itemCount }

        val withoutLast = middle.dropLast(1)
        markWatchedAndStepFrames(watched, setOf("video17", "video39"), before = middle, after = withoutLast) { pagingItems.itemCount }
    }

    private fun markWatchedAndStepFrames(
        watched: MutableStateFlow<Set<String>>,
        ids: Set<String>,
        before: List<String>,
        after: List<String>,
        itemCount: () -> Int,
    ) {
        rule.mainClock.autoAdvance = false
        watched.value = ids
        var framesSinceShrink = 0
        repeat(MAX_FRAMES) {
            rule.mainClock.advanceTimeByFrame()
            val shown = shownCells()
            assertThat(shown).doesNotContain("")
            assertThat(shown).containsNoDuplicates()
            assertThat(before).containsAtLeastElementsIn(shown)
            if (itemCount() == after.size) framesSinceShrink++
            if (framesSinceShrink == SETTLE_FRAMES) {
                assertThat(shown).containsExactlyElementsIn(after).inOrder()
                rule.mainClock.autoAdvance = true
                return
            }
        }
        error("the grid never settled on ${after.size} items")
    }

    private fun shownCells(): List<String> =
        rule.onAllNodesWithTag(CELL).fetchSemanticsNodes().map { node ->
            node.config[SemanticsProperties.Text].joinToString { it.text }
        }

    private companion object {
        const val CELL = "cell"
        const val MAX_FRAMES = 200
        const val SETTLE_FRAMES = 3
    }
}
