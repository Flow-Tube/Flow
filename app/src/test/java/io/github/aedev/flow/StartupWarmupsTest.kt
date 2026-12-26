package io.github.aedev.flow

import android.app.Activity
import android.app.Application
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * Work handed to the warm-ups must wait for a screen. A process started for a worker, a widget or a
 * headset button used to run the subscription avatar repair, one channel page per broken avatar,
 * with nobody there to see the result.
 */
class StartupWarmupsTest {
    private val registered = mutableListOf<Application.ActivityLifecycleCallbacks>()
    private val application: Application =
        mockk(relaxed = true) {
            every { registerActivityLifecycleCallbacks(any()) } answers { registered += firstArg<Application.ActivityLifecycleCallbacks>() }
            every { unregisterActivityLifecycleCallbacks(any()) } answers
                { registered -= firstArg<Application.ActivityLifecycleCallbacks>() }
        }
    private val activity: Activity = mockk(relaxed = true)

    @Test
    fun `a process with no activity runs nothing`() =
        runTest {
            var runs = 0
            StartupWarmups(application, backgroundScope) { runs++ }.startWithFirstActivity()

            runCurrent()

            assertThat(runs).isEqualTo(0)
            assertThat(registered).hasSize(1)
        }

    @Test
    fun `creating an activity is not enough, it has to start`() =
        runTest {
            var runs = 0
            StartupWarmups(application, backgroundScope) { runs++ }.startWithFirstActivity()

            registered.single().onActivityCreated(activity, null)
            runCurrent()

            assertThat(runs).isEqualTo(0)
        }

    @Test
    fun `the first started activity runs it once`() =
        runTest {
            var runs = 0
            StartupWarmups(application, backgroundScope) { runs++ }.startWithFirstActivity()

            registered.single().onActivityStarted(activity)
            runCurrent()

            assertThat(runs).isEqualTo(1)
        }

    @Test
    fun `later activities do not run it again`() =
        runTest {
            var runs = 0
            StartupWarmups(application, backgroundScope) { runs++ }.startWithFirstActivity()
            val callbacks = registered.single()

            callbacks.onActivityStarted(activity)
            runCurrent()

            assertThat(registered).isEmpty()
            verify(exactly = 1) { application.unregisterActivityLifecycleCallbacks(callbacks) }
            assertThat(runs).isEqualTo(1)
        }
}
