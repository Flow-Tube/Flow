package io.github.aedev.flow.data.newmusic

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.innertube.models.AlbumItem
import org.junit.Test

class ArtistLatestReleaseTest {
    private fun release(
        id: String,
        year: Int?,
    ) = AlbumItem(browseId = id, playlistId = "OLAK$id", title = id, artists = null, year = year, thumbnail = "")

    @Test
    fun `the newest year wins across both shelves`() {
        val picked = latestRelease(listOf(release("album", 2025)), listOf(release("single", 2026), release("older", 2024)), 2026)

        assertThat(picked).isEqualTo(release("single", 2026) to true)
    }

    @Test
    fun `an album and a single from the same year give the album`() {
        val picked = latestRelease(listOf(release("album", 2026)), listOf(release("single", 2026)), 2026)

        assertThat(picked?.first?.browseId).isEqualTo("album")
    }

    @Test
    fun `within a shelf the first of the newest year is the latest`() {
        val picked = latestRelease(emptyList(), listOf(release("newest", 2026), release("earlier", 2026)), 2026)

        assertThat(picked?.first?.browseId).isEqualTo("newest")
    }

    @Test
    fun `nothing from this year or last means no latest release`() {
        assertThat(latestRelease(listOf(release("old", 2023)), listOf(release("undated", null)), 2026)).isNull()
    }
}
