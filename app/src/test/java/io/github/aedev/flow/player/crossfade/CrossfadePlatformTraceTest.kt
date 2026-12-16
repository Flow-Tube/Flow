package io.github.aedev.flow.player.crossfade

import android.media.AudioDeviceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrossfadePlatformTraceTest {
    @Test
    fun `a player is read from the platform's description`() {
        val description =
            "AudioPlaybackConfiguration piid:15 deviceIds:[2] type:android.media.AudioTrack u/pid:10123/4567 state:started " +
                "attr:AudioAttributes: usage=USAGE_MEDIA session:57"

        assertEquals(PlatformPlayer("15", "started", "speaker#2"), CrossfadePlatformTrace.player(description, "speaker#2"))
    }

    @Test
    fun `a description without the fields reads as unknown`() {
        assertEquals(PlatformPlayer("?", "?", null), CrossfadePlatformTrace.player("AudioPlaybackConfiguration", null))
    }

    @Test
    fun `the players line lists each player by id`() {
        val line =
            CrossfadePlatformTrace.playersLine(
                listOf(PlatformPlayer("23", "paused", null), PlatformPlayer("15", "started", "speaker#2")),
            )

        assertEquals("players=2 [p=15 started dev=speaker#2] [p=23 paused]", line)
    }

    @Test
    fun `no players still says so`() {
        assertEquals("players=0", CrossfadePlatformTrace.playersLine(emptyList()))
    }

    @Test
    fun `a route line names each device by type and id`() {
        val devices =
            listOf(
                CrossfadePlatformTrace.deviceName(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, 12),
                CrossfadePlatformTrace.deviceName(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, 2),
                CrossfadePlatformTrace.deviceName(99, 7),
            )

        assertEquals("route added=bt_a2dp#12,speaker#2,type99#7", CrossfadePlatformTrace.routeLine("added", devices))
    }

    @Test
    fun `the window opens once and closes a while after the tail goes`() {
        val clock = FakeHandler()
        var opened = 0
        var closed = 0
        val open = {
            opened++
            val close = { closed++ }
            close
        }
        val window = CrossfadePlatformWindow({ open().let { close -> { close() } } }, clock::post, clock::cancel)

        window.start()
        window.start()
        window.stopLater()
        assertTrue(window.isOpen)
        assertEquals(CrossfadePlatformWindow.LINGER_MS, clock.delayMs)
        clock.run()

        assertFalse(window.isOpen)
        assertEquals(1, opened)
        assertEquals(1, closed)
    }

    @Test
    fun `a new tail before the window closes keeps it open`() {
        val clock = FakeHandler()
        var closed = 0
        val window = CrossfadePlatformWindow({ { closed++ } }, clock::post, clock::cancel)

        window.start()
        window.stopLater()
        window.start()
        clock.run()

        assertTrue(window.isOpen)
        assertEquals(0, closed)
    }

    @Test
    fun `stopping closes at once and only once`() {
        val clock = FakeHandler()
        var closed = 0
        val window = CrossfadePlatformWindow({ { closed++ } }, clock::post, clock::cancel)

        window.stopLater()
        window.stop()
        window.start()
        window.stop()
        window.stop()

        assertFalse(window.isOpen)
        assertEquals(1, closed)
        assertEquals(null, clock.pending)
    }

    private class FakeHandler {
        var pending: Runnable? = null
        var delayMs = 0L

        fun post(
            step: Runnable,
            delay: Long,
        ) {
            pending = step
            delayMs = delay
        }

        fun cancel(step: Runnable) {
            if (pending === step) pending = null
        }

        fun run() {
            val step = pending ?: return
            pending = null
            step.run()
        }
    }
}
