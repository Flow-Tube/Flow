package io.github.aedev.flow.data.music.moved

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.util.concurrent.TimeUnit

class MovedSongAliasTest {
    private val savedAt = 1_700_000_000_000L
    private val alias = MovedSongAlias("LCIs3JXb5Aw", savedAt)

    @Test
    fun `an alias survives being stored`() {
        assertThat(MovedSongAlias.decode(alias.encoded())).isEqualTo(alias)
    }

    @Test
    fun `an alias is rechecked after thirty days`() {
        assertThat(alias.isFresh(savedAt + TimeUnit.DAYS.toMillis(29))).isTrue()
        assertThat(alias.isFresh(savedAt + TimeUnit.DAYS.toMillis(30))).isFalse()
    }

    @Test
    fun `an alias from the future is rechecked`() {
        assertThat(alias.isFresh(savedAt - 1)).isFalse()
    }

    @Test
    fun `unreadable entries read as nothing saved`() {
        assertThat(MovedSongAlias.decode("")).isNull()
        assertThat(MovedSongAlias.decode("LCIs3JXb5Aw")).isNull()
        assertThat(MovedSongAlias.decode("123|")).isNull()
        assertThat(MovedSongAlias.decode("abc|LCIs3JXb5Aw")).isNull()
    }
}
