package io.github.aedev.flow.notification

import com.google.common.truth.Truth.assertThat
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
}
