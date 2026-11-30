package io.github.aedev.flow.player

import android.view.KeyEvent
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MediaKeyHandOffTest {
    private val empty = SessionLoad(hasMedia = false, wantsToPlay = false)
    private val paused = SessionLoad(hasMedia = true, wantsToPlay = false)
    private val playing = SessionLoad(hasMedia = true, wantsToPlay = true)

    @Test
    fun `an empty video session hands the key to music that is buffering or paused`() {
        assertThat(keyBelongsToOther(receiver = empty, other = playing)).isTrue()
        assertThat(keyBelongsToOther(receiver = empty, other = paused)).isTrue()
    }

    @Test
    fun `a paused video hands the key to music that is playing`() {
        assertThat(keyBelongsToOther(receiver = paused, other = playing)).isTrue()
    }

    @Test
    fun `the session in use keeps its key`() {
        assertThat(keyBelongsToOther(receiver = playing, other = playing)).isFalse()
        assertThat(keyBelongsToOther(receiver = playing, other = paused)).isFalse()
        assertThat(keyBelongsToOther(receiver = paused, other = paused)).isFalse()
    }

    @Test
    fun `nothing to hand to when music has no song`() {
        assertThat(keyBelongsToOther(receiver = empty, other = empty)).isFalse()
        assertThat(keyBelongsToOther(receiver = paused, other = empty)).isFalse()
    }

    @Test
    fun `transport keys map to actions and other keys are left alone`() {
        assertThat(mediaKeyAction(KeyEvent.KEYCODE_MEDIA_NEXT)).isEqualTo(MediaKeyAction.NEXT)
        assertThat(mediaKeyAction(KeyEvent.KEYCODE_MEDIA_PREVIOUS)).isEqualTo(MediaKeyAction.PREVIOUS)
        assertThat(mediaKeyAction(KeyEvent.KEYCODE_HEADSETHOOK)).isEqualTo(MediaKeyAction.PLAY_PAUSE)
        assertThat(mediaKeyAction(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)).isEqualTo(MediaKeyAction.PLAY_PAUSE)
        assertThat(mediaKeyAction(KeyEvent.KEYCODE_MEDIA_PLAY)).isEqualTo(MediaKeyAction.PLAY)
        assertThat(mediaKeyAction(KeyEvent.KEYCODE_MEDIA_PAUSE)).isEqualTo(MediaKeyAction.PAUSE)
        assertThat(mediaKeyAction(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)).isNull()
        assertThat(mediaKeyAction(KeyEvent.KEYCODE_VOLUME_UP)).isNull()
    }
}
