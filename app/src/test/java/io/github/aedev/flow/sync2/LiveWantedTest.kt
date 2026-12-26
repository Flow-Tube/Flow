package io.github.aedev.flow.sync2

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.sync2.service.liveWanted
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * Live sync runs for a device in a group while the app is in front or playing. Each change of the answer
 * tears the live socket and LAN sessions down and sets them up again, so the answer may only change when
 * it really does.
 */
class LiveWantedTest {
    private val foreground = MutableStateFlow(false)
    private val playing = MutableStateFlow(false)
    private val linked = MutableStateFlow(false)

    private fun wanted() = liveWanted(foreground, playing, linked)

    @Test
    fun `a device in no group never runs live, in front or playing`() =
        runTest {
            wanted().test {
                assertThat(awaitItem()).isFalse()
                foreground.value = true
                playing.value = true
                foreground.value = false
                playing.value = false
                expectNoEvents()
            }
        }

    @Test
    fun `a linked device runs live while the app is in front`() =
        runTest {
            linked.value = true
            wanted().test {
                assertThat(awaitItem()).isFalse()
                foreground.value = true
                assertThat(awaitItem()).isTrue()
                foreground.value = false
                assertThat(awaitItem()).isFalse()
            }
        }

    @Test
    fun `a linked device runs live while it plays in the background`() =
        runTest {
            linked.value = true
            wanted().test {
                assertThat(awaitItem()).isFalse()
                playing.value = true
                assertThat(awaitItem()).isTrue()
                playing.value = false
                assertThat(awaitItem()).isFalse()
            }
        }

    @Test
    fun `live is not restarted when playback starts or stops under an open app`() =
        runTest {
            linked.value = true
            foreground.value = true
            wanted().test {
                assertThat(awaitItem()).isTrue()
                playing.value = true
                playing.value = false
                playing.value = true
                expectNoEvents()
            }
        }

    @Test
    fun `live carries on when the app leaves the front while playing`() =
        runTest {
            linked.value = true
            foreground.value = true
            playing.value = true
            wanted().test {
                assertThat(awaitItem()).isTrue()
                foreground.value = false
                expectNoEvents()
                playing.value = false
                assertThat(awaitItem()).isFalse()
            }
        }

    @Test
    fun `joining a group while the app is open starts live`() =
        runTest {
            foreground.value = true
            wanted().test {
                assertThat(awaitItem()).isFalse()
                linked.value = true
                assertThat(awaitItem()).isTrue()
            }
        }

    @Test
    fun `leaving the group stops live at once`() =
        runTest {
            linked.value = true
            foreground.value = true
            playing.value = true
            wanted().test {
                assertThat(awaitItem()).isTrue()
                linked.value = false
                assertThat(awaitItem()).isFalse()
            }
        }
}
