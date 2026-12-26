package io.github.aedev.flow.data.local

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PlayerRowButtonPrefsTest {
    @Test
    fun `nothing stored gives today's row`() {
        assertThat(parsePlayerRowButtons(null, sleepTimerButton = false))
            .containsExactly(PlayerRowButton.LYRICS, PlayerRowButton.SHUFFLE, PlayerRowButton.REPEAT, PlayerRowButton.QUEUE)
            .inOrder()
    }

    @Test
    fun `the old sleep timer switch adds its button at the end until the user picks their own`() {
        assertThat(parsePlayerRowButtons(null, sleepTimerButton = true))
            .containsExactly(
                PlayerRowButton.LYRICS,
                PlayerRowButton.SHUFFLE,
                PlayerRowButton.REPEAT,
                PlayerRowButton.QUEUE,
                PlayerRowButton.SLEEP_TIMER,
            ).inOrder()
        assertThat(parsePlayerRowButtons("CAST", sleepTimerButton = true)).containsExactly(PlayerRowButton.CAST)
    }

    @Test
    fun `every button switched off stays off`() {
        assertThat(parsePlayerRowButtons("", sleepTimerButton = true)).isEmpty()
    }

    @Test
    fun `stored buttons keep their order, skip unknowns, drop repeats and stop at five`() {
        assertThat(parsePlayerRowButtons("CAST,GONE,QUEUE,CAST,LYRICS,SHUFFLE,REPEAT,SLEEP_TIMER", sleepTimerButton = false))
            .containsExactly(
                PlayerRowButton.CAST,
                PlayerRowButton.QUEUE,
                PlayerRowButton.LYRICS,
                PlayerRowButton.SHUFFLE,
                PlayerRowButton.REPEAT,
            ).inOrder()
    }

    @Test
    fun `the animated artwork button stays out of every row until it is picked`() {
        assertThat(parsePlayerRowButtons(null, sleepTimerButton = true)).doesNotContain(PlayerRowButton.ANIMATED_ARTWORK)
        assertThat(parsePlayerRowButtons("LYRICS,QUEUE", sleepTimerButton = false)).doesNotContain(PlayerRowButton.ANIMATED_ARTWORK)
        assertThat(parsePlayerRowButtons("LYRICS,ANIMATED_ARTWORK", sleepTimerButton = false))
            .containsExactly(PlayerRowButton.LYRICS, PlayerRowButton.ANIMATED_ARTWORK)
            .inOrder()
    }
}
