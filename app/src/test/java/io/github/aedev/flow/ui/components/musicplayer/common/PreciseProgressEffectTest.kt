package io.github.aedev.flow.ui.components.musicplayer.common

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
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The player runs its 250 ms position tick, and asks a cast renderer for its position each second, only
 * while a screen holds it. The full player stays composed behind a locked phone, so the hold has to
 * follow the lifecycle and not the composition. Every acquire here must be matched by one release.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class PreciseProgressEffectTest {
    @get:Rule
    val rule = createComposeRule()

    private class TestLifecycleOwner(
        state: Lifecycle.State,
    ) : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = state }

        override val lifecycle: Lifecycle get() = registry
    }

    /** Stands in for the player's own count of holders: the tick runs while it is above zero. */
    private var holders = 0
    private var lowestHolders = 0
    private val wanted get() = holders > 0

    private fun acquire() {
        holders++
    }

    private fun release() {
        holders--
        lowestHolders = minOf(lowestHolders, holders)
    }

    @After
    fun tearDown() {
        // Every acquire was matched by exactly one release, and none came before its acquire.
        assertThat(holders).isEqualTo(0)
        assertThat(lowestHolders).isEqualTo(0)
    }

    private fun move(
        owner: TestLifecycleOwner,
        to: Lifecycle.State,
    ) {
        rule.runOnUiThread { owner.registry.currentState = to }
        rule.waitForIdle()
    }

    @Test
    fun `the tick is held only while the screen is started`() {
        val owner = TestLifecycleOwner(Lifecycle.State.CREATED)
        var shown by mutableStateOf(true)
        rule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                if (shown) PreciseProgressWhileStarted(::acquire, ::release)
            }
        }
        rule.waitForIdle()
        assertThat(wanted).isFalse()

        move(owner, Lifecycle.State.RESUMED)
        assertThat(wanted).isTrue()

        move(owner, Lifecycle.State.STARTED)
        assertThat(wanted).isTrue()

        move(owner, Lifecycle.State.CREATED)
        assertThat(wanted).isFalse()

        move(owner, Lifecycle.State.STARTED)
        assertThat(wanted).isTrue()

        shown = false
        rule.waitForIdle()
        assertThat(wanted).isFalse()
    }

    @Test
    fun `leaving the composition while stopped releases nothing twice`() {
        val owner = TestLifecycleOwner(Lifecycle.State.RESUMED)
        var shown by mutableStateOf(true)
        rule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                if (shown) PreciseProgressWhileStarted(::acquire, ::release)
            }
        }
        rule.waitForIdle()
        // A second screen holding the tick, which a double release would wrongly let go.
        acquire()

        move(owner, Lifecycle.State.CREATED)
        shown = false
        rule.waitForIdle()
        assertThat(wanted).isTrue()

        release()
    }

    @Test
    fun `two screens hold the tick until both have let go`() {
        val first = TestLifecycleOwner(Lifecycle.State.RESUMED)
        val second = TestLifecycleOwner(Lifecycle.State.RESUMED)
        rule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides first) { PreciseProgressWhileStarted(::acquire, ::release) }
            CompositionLocalProvider(LocalLifecycleOwner provides second) { PreciseProgressWhileStarted(::acquire, ::release) }
        }
        rule.waitForIdle()
        assertThat(wanted).isTrue()

        move(first, Lifecycle.State.CREATED)
        assertThat(wanted).isTrue()

        move(second, Lifecycle.State.CREATED)
        assertThat(wanted).isFalse()
    }
}
