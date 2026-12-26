package io.github.aedev.flow.ui.components.musicplayer.lyrics

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.lyrics.LyricsEntry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

/**
 * The lyrics panel stays composed behind a locked phone, and its position loop waits on a timer that a
 * stopped app does not pause. These pin when the loop reads the player: only while the panel is shown,
 * the app is started and there are lines to follow, and never on a timer while paused.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class LyricsPositionClockTest {
    @get:Rule
    val rule = createComposeRule()

    private class TestLifecycleOwner(
        state: Lifecycle.State,
    ) : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = state }

        override val lifecycle: Lifecycle get() = registry
    }

    private val reads = AtomicInteger()
    private val lines = listOf(LyricsEntry(time = 0L, text = "one"), LyricsEntry(time = 5_000L, text = "two"))

    private fun show(
        owner: TestLifecycleOwner,
        state: LyricsPanelState = LyricsPanelState(UNSET_MS),
        shownLines: List<LyricsEntry> = lines,
        active: () -> Boolean = { true },
        isPlaying: () -> Boolean = { true },
        syncOffsetMs: () -> Long = { 0L },
    ) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                LyricsPositionClock(
                    lines = shownLines,
                    hasWordTimings = false,
                    active = active(),
                    isPlaying = isPlaying(),
                    syncOffsetMs = syncOffsetMs(),
                    state = state,
                    positionProvider = { SEED_POSITION_MS },
                    playerPosition = {
                        reads.incrementAndGet()
                        PLAYER_POSITION_MS
                    },
                    playerIsPlaying = { true },
                )
            }
        }
        rule.waitForIdle()
    }

    private fun pass(ms: Long) {
        rule.mainClock.advanceTimeBy(ms)
        rule.waitForIdle()
    }

    private fun move(
        owner: TestLifecycleOwner,
        to: Lifecycle.State,
    ) {
        rule.runOnUiThread { owner.registry.currentState = to }
        settle()
    }

    /** The test clock is driven by hand, so a change needs one frame before its effect has restarted. */
    private fun settle() {
        rule.mainClock.advanceTimeByFrame()
        rule.waitForIdle()
    }

    @Test
    fun `a playing song is followed while the app is started`() {
        val state = LyricsPanelState(UNSET_MS)
        show(TestLifecycleOwner(Lifecycle.State.RESUMED), state)

        pass(1_000L)

        assertThat(reads.get()).isAtLeast(10)
        assertThat(state.currentPosition).isAtLeast(PLAYER_POSITION_MS)
    }

    @Test
    fun `nothing is read while the app is not started`() {
        val state = LyricsPanelState(UNSET_MS)
        show(TestLifecycleOwner(Lifecycle.State.CREATED), state)

        pass(5_000L)

        assertThat(reads.get()).isEqualTo(0)
        assertThat(state.currentPosition).isEqualTo(UNSET_MS)
    }

    @Test
    fun `the loop stops when the app stops and reads the player again when it comes back`() {
        val owner = TestLifecycleOwner(Lifecycle.State.RESUMED)
        val state = LyricsPanelState(UNSET_MS)
        show(owner, state)
        pass(400L)
        assertThat(reads.get()).isGreaterThan(0)

        move(owner, Lifecycle.State.CREATED)
        val whileStopped = reads.get()
        pass(60_000L)
        assertThat(reads.get()).isEqualTo(whileStopped)

        move(owner, Lifecycle.State.STARTED)
        assertThat(reads.get()).isGreaterThan(whileStopped)
        val afterReturn = reads.get()
        pass(400L)
        assertThat(reads.get()).isGreaterThan(afterReturn)
        assertThat(state.currentPosition).isAtLeast(PLAYER_POSITION_MS)
    }

    @Test
    fun `a started app that is not in front keeps following`() {
        val owner = TestLifecycleOwner(Lifecycle.State.RESUMED)
        show(owner)
        pass(400L)

        move(owner, Lifecycle.State.STARTED)
        val before = reads.get()
        pass(400L)

        assertThat(reads.get()).isGreaterThan(before)
    }

    @Test
    fun `a hidden panel is not followed, and is again once shown`() {
        var active by mutableStateOf(false)
        show(TestLifecycleOwner(Lifecycle.State.RESUMED), active = { active })
        pass(5_000L)
        assertThat(reads.get()).isEqualTo(0)

        active = true
        settle()
        pass(400L)

        assertThat(reads.get()).isGreaterThan(0)
    }

    @Test
    fun `a paused song is read once and then only when the offset changes`() {
        var offset by mutableStateOf(0L)
        val state = LyricsPanelState(UNSET_MS)
        show(TestLifecycleOwner(Lifecycle.State.RESUMED), state, isPlaying = { false }, syncOffsetMs = { offset })
        assertThat(reads.get()).isEqualTo(1)
        assertThat(state.currentPosition).isEqualTo(PLAYER_POSITION_MS)

        pass(60_000L)
        assertThat(reads.get()).isEqualTo(1)

        offset = 250L
        settle()
        pass(100L)

        assertThat(reads.get()).isEqualTo(2)
        assertThat(state.currentPosition).isEqualTo(PLAYER_POSITION_MS + 250L)
    }

    @Test
    fun `a paused song is not read while the app is not started`() {
        val owner = TestLifecycleOwner(Lifecycle.State.CREATED)
        val state = LyricsPanelState(UNSET_MS)
        show(owner, state, isPlaying = { false })
        pass(5_000L)
        assertThat(reads.get()).isEqualTo(0)

        move(owner, Lifecycle.State.STARTED)

        assertThat(reads.get()).isEqualTo(1)
        assertThat(state.currentPosition).isEqualTo(PLAYER_POSITION_MS)
    }

    @Test
    fun `no lines means no loop`() {
        show(TestLifecycleOwner(Lifecycle.State.RESUMED), shownLines = emptyList())

        pass(5_000L)

        assertThat(reads.get()).isEqualTo(0)
    }

    @Test
    fun `pausing ends the timer and playing starts it again`() {
        var playing by mutableStateOf(true)
        show(TestLifecycleOwner(Lifecycle.State.RESUMED), isPlaying = { playing })
        pass(400L)

        playing = false
        settle()
        // The paused branch reads the position once as it starts.
        pass(100L)
        val paused = reads.get()
        pass(60_000L)
        assertThat(reads.get()).isEqualTo(paused)

        playing = true
        settle()
        pass(400L)

        assertThat(reads.get()).isGreaterThan(paused)
    }

    private companion object {
        const val UNSET_MS = -1L
        const val SEED_POSITION_MS = 1_000L
        const val PLAYER_POSITION_MS = 42_000L
    }
}
