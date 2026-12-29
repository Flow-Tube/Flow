package io.github.aedev.flow.player.renderer

import android.app.Application
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.media3.common.C
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.VideoDelayPreferences
import io.github.aedev.flow.data.local.VideoDelaySettings
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.AudioDeviceInfoBuilder

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class VideoDelayTest {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `positive delays the picture and negative advances it in real milliseconds`() {
        assertThat(videoRenderPositionUs(1_000_000L, 200, 1f)).isEqualTo(800_000L)
        assertThat(videoRenderPositionUs(1_000_000L, 200, 2f)).isEqualTo(600_000L)
        assertThat(videoRenderPositionUs(1_000_000L, -137, 0.5f)).isEqualTo(1_068_500L)
        assertThat(videoRenderPositionUs(10_000L, 200, 1f)).isEqualTo(0L)
    }

    @Test
    fun `no adjustment to disabled timing or invalid positions and rates`() {
        assertThat(videoRenderPositionUs(7_654_321L, 0, 1.5f)).isEqualTo(7_654_321L)
        assertThat(videoRenderPositionUs(C.TIME_UNSET, 500, 1f)).isEqualTo(C.TIME_UNSET)
        assertThat(videoRenderPositionUs(C.TIME_END_OF_SOURCE, -500, 1f)).isEqualTo(C.TIME_END_OF_SOURCE)
        assertThat(videoRenderPositionUs(Long.MAX_VALUE, -500, 1f)).isEqualTo(Long.MAX_VALUE)
        assertThat(videoRenderPositionUs(800_000L, -500, Float.NaN)).isEqualTo(800_000L)
    }

    @Test
    fun `only connected media outputs activate the saved delay and the last disconnect bypasses it`() =
        runTest {
            val audio = shadowOf(context.getSystemService(AudioManager::class.java))
            val headphones = device(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
            val speaker = device(AudioDeviceInfo.TYPE_BLE_SPEAKER)
            audio.addOutputDevice(headphones, false)
            val saved = MutableStateFlow(VideoDelaySettings(217))
            val preferences = mockk<VideoDelayPreferences>()
            every { preferences.timing } returns saved
            val delay = VideoDelay(context, backgroundScope, preferences)
            val applied = mutableListOf<Int>()
            val observer = delay.observe { applied += it }
            runCurrent()
            assertThat(applied.last()).isEqualTo(217)

            audio.addOutputDevice(speaker, true)
            audio.removeOutputDevice(headphones, true)
            runCurrent()
            assertThat(applied.last()).isEqualTo(217)
            audio.removeOutputDevice(speaker, true)
            audio.addOutputDevice(device(AudioDeviceInfo.TYPE_BLUETOOTH_SCO), true)
            audio.addInputDevice(device(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP), true)
            runCurrent()
            assertThat(applied.last()).isEqualTo(0)
            audio.addOutputDevice(device(AudioDeviceInfo.TYPE_HEARING_AID), true)
            runCurrent()
            assertThat(applied.last()).isEqualTo(217)

            delay.preview(-425)
            runCurrent()
            assertThat(applied.last()).isEqualTo(-425)
            delay.preview(null)
            runCurrent()
            assertThat(applied.last()).isEqualTo(217)
            observer.cancel()
        }

    @Test
    fun `no device monitoring for zero or all outputs and no stale delay after cancellation`() =
        runTest {
            val requested = MutableStateFlow(VideoDelaySettings())
            val connected = MutableStateFlow(false)
            val applied = mutableListOf<Int>()
            val observer = effectiveVideoDelay(requested, connected).onEach { applied += it }.launchIn(backgroundScope)
            runCurrent()
            assertThat(connected.subscriptionCount.value).isEqualTo(0)
            requested.value = VideoDelaySettings(-150, bluetoothOnly = false)
            runCurrent()
            assertThat(applied.last()).isEqualTo(-150)
            assertThat(connected.subscriptionCount.value).isEqualTo(0)
            requested.value = VideoDelaySettings(-150)
            runCurrent()
            assertThat(applied.last()).isEqualTo(0)
            assertThat(connected.subscriptionCount.value).isEqualTo(1)
            connected.value = true
            runCurrent()
            assertThat(applied.last()).isEqualTo(-150)
            observer.cancel()
            runCurrent()
            assertThat(connected.subscriptionCount.value).isEqualTo(0)
        }

    @Test
    fun `settings persist precision and gate independently and shortcuts are opt in`() =
        runBlocking {
            val settings = VideoDelayPreferences(context)
            assertThat(settings.timing.first()).isEqualTo(VideoDelaySettings(0, bluetoothOnly = true))
            assertThat(settings.menuDelayMs.first()).isNull()
            assertThat(settings.showButton.first()).isFalse()
            settings.setDelayMs(-137)
            settings.setBluetoothOnly(false)
            settings.setShowInMenu(true)
            val reopened = VideoDelayPreferences(context)
            assertThat(reopened.timing.first()).isEqualTo(VideoDelaySettings(-137, bluetoothOnly = false))
            assertThat(reopened.menuDelayMs.first()).isEqualTo(-137)
            reopened.setDelayMs(7_000)
            assertThat(reopened.timing.first().milliseconds).isEqualTo(5_000)
        }

    private fun device(type: Int): AudioDeviceInfo = AudioDeviceInfoBuilder.newBuilder().setType(type).build()
}
