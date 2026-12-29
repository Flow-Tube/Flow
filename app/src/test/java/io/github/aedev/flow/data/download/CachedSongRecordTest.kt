package io.github.aedev.flow.data.download

import androidx.media3.datasource.cache.DefaultContentMetadata
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CachedSongRecordTest {
    private fun saved(
        record: CachedSongRecord,
        over: DefaultContentMetadata = DefaultContentMetadata.EMPTY,
    ) = over.copyWithMutationsApplied(record.toMutations())

    @Test
    fun `a saved song comes back with its file and gain`() {
        val record = CachedSongRecord("140:1", -6.19f)

        assertThat(CachedSongRecord.from(saved(record))).isEqualTo(record)
    }

    @Test
    fun `a song that needs no gain is told apart from one without a gain`() {
        assertThat(CachedSongRecord.from(saved(CachedSongRecord("140:1", 0f)))?.loudnessGainDb).isEqualTo(0f)
        assertThat(CachedSongRecord.from(saved(CachedSongRecord("140:1", null)))?.loudnessGainDb).isNull()
    }

    @Test
    fun `another file does not keep the last one's gain`() {
        val first = saved(CachedSongRecord("140:1", -6f))

        assertThat(CachedSongRecord.from(saved(CachedSongRecord("251:1", null), over = first)))
            .isEqualTo(CachedSongRecord("251:1", null))
    }

    @Test
    fun `nothing saved is no record`() {
        assertThat(CachedSongRecord.from(DefaultContentMetadata.EMPTY)).isNull()
    }

    @Test
    fun `an account song keeps its size, and another file does not keep the last one's`() {
        val account = CachedSongRecord("141:1", -6f, lengthBytes = 7_490_919L)

        assertThat(CachedSongRecord.from(saved(account))).isEqualTo(account)
        assertThat(CachedSongRecord.from(saved(CachedSongRecord("251:1", null), over = saved(account)))?.lengthBytes).isNull()
    }
}
