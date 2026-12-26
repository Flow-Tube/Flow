package io.github.aedev.flow.notification

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.ChannelSubscription
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test

class BackgroundCheckSchedulerTest {
    @Test
    fun `new video alerts are wanted only while they can be posted`() {
        assertThat(BackgroundCheckScheduler.alertsWanted(notificationsEnabled = true, newVideosEnabled = true)).isTrue()
        assertThat(BackgroundCheckScheduler.alertsWanted(notificationsEnabled = true, newVideosEnabled = false)).isFalse()
        assertThat(BackgroundCheckScheduler.alertsWanted(notificationsEnabled = false, newVideosEnabled = true)).isFalse()
    }

    @Test
    fun `the subscription check runs for alerts, automatic downloads or both`() {
        assertThat(BackgroundCheckScheduler.subscriptionCheckWanted(alertsWanted = true, autoDownloadWanted = false)).isTrue()
        assertThat(BackgroundCheckScheduler.subscriptionCheckWanted(alertsWanted = false, autoDownloadWanted = true)).isTrue()
        assertThat(BackgroundCheckScheduler.subscriptionCheckWanted(alertsWanted = true, autoDownloadWanted = true)).isTrue()
        assertThat(BackgroundCheckScheduler.subscriptionCheckWanted(alertsWanted = false, autoDownloadWanted = false)).isFalse()
    }

    @Test
    fun `automatic downloads want the check only while on with at least one channel`() {
        assertThat(BackgroundCheckScheduler.autoDownloadWanted(enabled = true, channels = setOf("c"))).isTrue()
        assertThat(BackgroundCheckScheduler.autoDownloadWanted(enabled = true, channels = emptySet())).isFalse()
        assertThat(BackgroundCheckScheduler.autoDownloadWanted(enabled = false, channels = setOf("c"))).isFalse()
    }

    @Test
    fun `the update check runs only while update notifications can be posted`() {
        assertThat(BackgroundCheckScheduler.updateCheckWanted(notificationsEnabled = true, updatesEnabled = true)).isTrue()
        assertThat(BackgroundCheckScheduler.updateCheckWanted(notificationsEnabled = true, updatesEnabled = false)).isFalse()
        assertThat(BackgroundCheckScheduler.updateCheckWanted(notificationsEnabled = false, updatesEnabled = true)).isFalse()
    }

    private fun channel(
        id: String,
        belled: Boolean,
    ) = ChannelSubscription(channelId = id, channelName = id, channelThumbnail = "", subscribedAt = 1L, isNotificationEnabled = belled)

    private val notifications = MutableStateFlow(true)
    private val newVideos = MutableStateFlow(true)
    private val belled = MutableStateFlow(true)
    private val interval = MutableStateFlow(360)
    private val autoEnabled = MutableStateFlow(false)
    private val autoChannels = MutableStateFlow(emptySet<String>())

    private fun minutes(): Flow<Int?> =
        BackgroundCheckScheduler.subscriptionCheckMinutes(notifications, newVideos, belled, interval, autoEnabled, autoChannels)

    @Test
    fun `alerts need a belled channel before the check is worth a wake`() {
        assertThat(BackgroundCheckScheduler.alertCheckWanted(alertsWanted = true, anyBelled = true)).isTrue()
        assertThat(BackgroundCheckScheduler.alertCheckWanted(alertsWanted = true, anyBelled = false)).isFalse()
        assertThat(BackgroundCheckScheduler.alertCheckWanted(alertsWanted = false, anyBelled = true)).isFalse()
    }

    @Test
    fun `a bell on any one channel counts`() =
        runTest {
            assertThat(BackgroundCheckScheduler.anyBelled(flowOf(listOf(channel("a", false), channel("b", true)))).first()).isTrue()
            assertThat(BackgroundCheckScheduler.anyBelled(flowOf(listOf(channel("a", false)))).first()).isFalse()
            assertThat(BackgroundCheckScheduler.anyBelled(flowOf(emptyList())).first()).isFalse()
        }

    @Test
    fun `changes that leave the answer alone are not repeated`() =
        runTest {
            val subscriptions = MutableStateFlow(listOf(channel("a", true)))

            BackgroundCheckScheduler.anyBelled(subscriptions).test {
                assertThat(awaitItem()).isTrue()
                subscriptions.value = listOf(channel("a", true), channel("b", true))
                subscriptions.value = listOf(channel("a", false), channel("b", true))
                expectNoEvents()
                subscriptions.value = listOf(channel("a", false), channel("b", false))
                assertThat(awaitItem()).isFalse()
            }
        }

    @Test
    fun `subscriptions that cannot be read keep the check as it was before`() =
        runTest {
            val broken = flow<List<ChannelSubscription>> { error("unreadable") }

            assertThat(BackgroundCheckScheduler.anyBelled(broken).first()).isTrue()
        }

    @Test
    fun `subscriptions that break after a read still count as possibly belled`() =
        runTest {
            val breaking =
                flow {
                    emit(listOf(channel("a", false)))
                    error("unreadable")
                }

            BackgroundCheckScheduler.anyBelled(breaking).test {
                assertThat(awaitItem()).isFalse()
                assertThat(awaitItem()).isTrue()
                awaitComplete()
            }
        }

    @Test
    fun `the default settings with a belled channel run the check at the chosen interval`() =
        runTest {
            assertThat(minutes().first()).isEqualTo(360)
        }

    @Test
    fun `the default settings with no bell on schedule nothing`() =
        runTest {
            belled.value = false

            assertThat(minutes().first()).isNull()
        }

    @Test
    fun `the first bell starts the check and the last one off stops it`() =
        runTest {
            belled.value = false

            minutes().test {
                assertThat(awaitItem()).isNull()
                belled.value = true
                assertThat(awaitItem()).isEqualTo(360)
                belled.value = false
                assertThat(awaitItem()).isNull()
            }
        }

    @Test
    fun `automatic downloads keep the check running with no bell on`() =
        runTest {
            belled.value = false
            autoEnabled.value = true
            autoChannels.value = setOf("c")

            assertThat(minutes().first()).isEqualTo(360)
        }

    @Test
    fun `automatic downloads keep the check running with notifications off`() =
        runTest {
            notifications.value = false
            autoEnabled.value = true
            autoChannels.value = setOf("c")

            assertThat(minutes().first()).isEqualTo(360)
        }

    @Test
    fun `turning notifications or new video alerts off stops the check, as before`() =
        runTest {
            minutes().test {
                assertThat(awaitItem()).isEqualTo(360)
                notifications.value = false
                assertThat(awaitItem()).isNull()
                notifications.value = true
                assertThat(awaitItem()).isEqualTo(360)
                newVideos.value = false
                assertThat(awaitItem()).isNull()
            }
        }

    @Test
    fun `a new interval is passed on while the check is wanted and ignored while it is not`() =
        runTest {
            minutes().test {
                assertThat(awaitItem()).isEqualTo(360)
                interval.value = 60
                assertThat(awaitItem()).isEqualTo(60)
                belled.value = false
                assertThat(awaitItem()).isNull()
                interval.value = 720
                expectNoEvents()
                belled.value = true
                assertThat(awaitItem()).isEqualTo(720)
            }
        }
}
