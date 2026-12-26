package io.github.aedev.flow.data.recommendation.music

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.localmedia.SongCredit
import io.github.aedev.flow.data.localmedia.artistFor
import org.junit.Test

class LocalListenArtistTest {
    private val known = mapOf("UCaurora" to "Aurora Field", "beyonce" to "Beyoncé", "the band" to "The Band")

    @Test
    fun `a file joins a known artist of the same name, whatever the case or accents`() {
        assertThat(localArtistKey("Aurora Field", known)).isEqualTo("UCaurora")
        assertThat(localArtistKey("aurora field ", known)).isEqualTo("UCaurora")
        assertThat(localArtistKey("Beyonce", known)).isEqualTo("beyonce")
    }

    @Test
    fun `a name only matches whole, so a missing article is another artist`() {
        assertThat(localArtistKey("The Band", known)).isEqualTo("the band")
        assertThat(localArtistKey("Band", known)).isEqualTo("band")
    }

    @Test
    fun `an unknown artist is keyed by name, and a channel wins over a name key`() {
        assertThat(localArtistKey("Nova Coast", known)).isEqualTo("nova coast")
        assertThat(localArtistKey("Aurora Field", mapOf("aurora field" to "Aurora Field", "UCaurora" to "Aurora Field")))
            .isEqualTo("UCaurora")
    }

    @Test
    fun `a tagged song keeps the artist the player showed`() {
        assertThat(SongCredit(artistTag = "Aurora Field", folderName = "Music").artistFor("Aurora Field")).isEqualTo("Aurora Field")
        assertThat(SongCredit(artistTag = "Aurora Field", folderName = "Aurora Field").artistFor("Aurora Field"))
            .isEqualTo("Aurora Field")
    }

    @Test
    fun `a song credited only to its folder has no artist`() {
        assertThat(SongCredit(artistTag = null, folderName = "Download").artistFor("Download")).isNull()
        assertThat(SongCredit(artistTag = null, folderName = "Download").artistFor(" ")).isNull()
    }

    @Test
    fun `an artist read from the file itself counts even when MediaStore has no tag`() {
        assertThat(SongCredit(artistTag = null, folderName = "Download").artistFor("Nova Coast")).isEqualTo("Nova Coast")
    }
}
