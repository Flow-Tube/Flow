package io.github.aedev.flow.player.sabr.integration

import androidx.media3.common.util.UnstableApi
import com.google.common.truth.Truth.assertThat
import org.junit.Test

@UnstableApi
class SabrSeekPositionTest {
    @Test
    fun `a seek point carries its time`() {
        assertThat(SabrSeekPosition.targetMs(SabrSeekPosition.of(55_281))).isEqualTo(55_281)
    }

    @Test
    fun `a seek to the start is still a seek`() {
        assertThat(SabrSeekPosition.targetMs(SabrSeekPosition.of(0))).isEqualTo(0)
    }

    @Test
    fun `opening the stream at its start is not a seek`() {
        assertThat(SabrSeekPosition.targetMs(0)).isNull()
    }

    @Test
    fun `a load resuming partway through a stream is not a seek`() {
        assertThat(SabrSeekPosition.targetMs(3_145_728)).isNull()
        assertThat(SabrSeekPosition.targetMs(SabrSeekPosition.of(55_281) + 3_145_728)).isNull()
    }

    @Test
    fun `ten hours fits`() {
        val tenHoursMs = 10L * 60 * 60 * 1000

        assertThat(SabrSeekPosition.targetMs(SabrSeekPosition.of(tenHoursMs))).isEqualTo(tenHoursMs)
    }
}
