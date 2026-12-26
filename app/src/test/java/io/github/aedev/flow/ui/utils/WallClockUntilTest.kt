package io.github.aedev.flow.ui.utils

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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The premiere and sync-code countdowns ticked on a bare timer: behind a locked phone, and the sync
 * one for ever after it reached zero. These pin when the clock is read.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class WallClockUntilTest {
    @get:Rule
    val rule = createComposeRule()

    private class TestLifecycleOwner(
        state: Lifecycle.State,
    ) : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = state }

        override val lifecycle: Lifecycle get() = registry
    }

    private var wallMs = START_MS
    private var reads = 0
    private var shownMs = -1L

    private fun show(
        owner: TestLifecycleOwner = TestLifecycleOwner(Lifecycle.State.RESUMED),
        deadline: () -> Long? = { START_MS + 10_000L },
    ): TestLifecycleOwner {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                val now by rememberWallClockUntil(deadline()) {
                    reads++
                    wallMs
                }
                shownMs = now
            }
        }
        settle()
        return owner
    }

    /** Lets wall time and the test's frame clock move together. */
    private fun pass(ms: Long) {
        wallMs += ms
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

    /**
     * The test clock is driven by hand: a change needs one frame before its effect has restarted and
     * another before the value it wrote has been composed.
     */
    private fun settle() {
        repeat(SETTLE_FRAMES) {
            rule.waitForIdle()
            rule.mainClock.advanceTimeByFrame()
        }
        rule.waitForIdle()
    }

    @Test
    fun `it shows the time at once`() {
        show()

        assertThat(shownMs).isEqualTo(START_MS)
    }

    @Test
    fun `it follows the clock each second while the deadline is ahead`() {
        show()

        pass(3_000L)

        assertThat(shownMs).isAtLeast(START_MS + 2_000L)
        assertThat(shownMs).isAtMost(START_MS + 3_000L)
    }

    @Test
    fun `it stops reading the clock once the deadline has passed`() {
        show()
        pass(11_000L)
        assertThat(shownMs).isAtLeast(START_MS + 10_000L)
        val readsAtDeadline = reads

        pass(60_000L)

        assertThat(reads).isEqualTo(readsAtDeadline)
    }

    @Test
    fun `a deadline already behind is read once and never ticks`() {
        show(deadline = { START_MS - 1L })
        val readsAtStart = reads

        pass(60_000L)

        assertThat(shownMs).isEqualTo(START_MS)
        assertThat(reads).isEqualTo(readsAtStart)
    }

    @Test
    fun `no deadline means no ticking`() {
        show(deadline = { null })
        val readsAtStart = reads

        pass(60_000L)

        assertThat(shownMs).isEqualTo(START_MS)
        assertThat(reads).isEqualTo(readsAtStart)
    }

    @Test
    fun `it does not tick while the app is stopped`() {
        val owner = show()
        move(owner, Lifecycle.State.CREATED)
        val readsWhenStopped = reads

        pass(8_000L)

        assertThat(reads).isEqualTo(readsWhenStopped)
    }

    @Test
    fun `coming back shows the current time, not the one from before`() {
        val owner = show(deadline = { START_MS + 600_000L })
        move(owner, Lifecycle.State.CREATED)
        pass(300_000L)

        move(owner, Lifecycle.State.STARTED)

        assertThat(shownMs).isAtLeast(START_MS + 300_000L)
        pass(2_000L)
        assertThat(shownMs).isAtLeast(START_MS + 301_000L)
    }

    @Test
    fun `coming back after the deadline shows it as passed and does not tick`() {
        val owner = show()
        move(owner, Lifecycle.State.CREATED)
        pass(30_000L)

        move(owner, Lifecycle.State.STARTED)
        val readsOnReturn = reads
        pass(30_000L)

        assertThat(shownMs).isAtLeast(START_MS + 30_000L)
        assertThat(reads).isEqualTo(readsOnReturn)
    }

    @Test
    fun `a screen that starts stopped waits for its first start`() {
        val owner = show(owner = TestLifecycleOwner(Lifecycle.State.CREATED))
        val readsAtStart = reads
        pass(5_000L)
        assertThat(reads).isEqualTo(readsAtStart)

        move(owner, Lifecycle.State.STARTED)

        assertThat(shownMs).isAtLeast(START_MS + 5_000L)
    }

    @Test
    fun `a new deadline starts the countdown again`() {
        var deadline by mutableStateOf(START_MS + 2_000L)
        show(deadline = { deadline })
        pass(5_000L)
        val readsAfterFirst = reads

        deadline = START_MS + 60_000L
        settle()
        pass(3_000L)

        assertThat(reads).isGreaterThan(readsAfterFirst)
        assertThat(shownMs).isAtLeast(START_MS + 7_000L)
    }

    private companion object {
        const val START_MS = 1_800_000_000_000L
        const val SETTLE_FRAMES = 3
    }
}
