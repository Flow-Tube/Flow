package io.github.aedev.flow.innertube.pages

import io.github.aedev.flow.innertube.models.Album
import io.github.aedev.flow.innertube.models.AlbumItem
import io.github.aedev.flow.innertube.models.Artist
import io.github.aedev.flow.innertube.models.MusicResponsiveHeaderRenderer
import io.github.aedev.flow.innertube.models.MusicResponsiveListItemRenderer
import io.github.aedev.flow.innertube.models.SongItem
import io.github.aedev.flow.innertube.models.getContinuation
import io.github.aedev.flow.innertube.models.getItems
import io.github.aedev.flow.innertube.models.oddElements
import io.github.aedev.flow.innertube.models.response.BrowseResponse
import io.github.aedev.flow.innertube.models.splitBySeparator
import io.github.aedev.flow.innertube.utils.parseTime

data class AlbumPage(
    val album: AlbumItem,
    val songs: List<SongItem>,
    val otherVersions: List<AlbumItem>,
    val durationText: String? = null,
    val description: String? = null,
    val playCounts: Map<String, String> = emptyMap(),
) {
    companion object {
        fun otherVersions(
            response: BrowseResponse,
            album: AlbumItem,
        ): List<AlbumItem> {
            val albumArtistIds =
                album.artists
                    .orEmpty()
                    .mapNotNull { it.id }
                    .toSet()
            if (albumArtistIds.isEmpty()) return emptyList()
            return response.contents
                ?.twoColumnBrowseResultsRenderer
                ?.secondaryContents
                ?.sectionListRenderer
                ?.contents
                .orEmpty()
                .mapNotNull { it.musicCarouselShelfRenderer }
                .map { shelf ->
                    shelf.contents.mapNotNull { it.musicTwoRowItemRenderer }.mapNotNull(NewReleaseAlbumPage::fromMusicTwoRowItemRenderer)
                }.firstOrNull { versions ->
                    versions.isNotEmpty() &&
                        versions.all { version -> version.artists.orEmpty().any { it.id in albumArtistIds } }
                }.orEmpty()
        }

        /** The token after a page of an album's songs, which comes as the last row of that page. */
        fun songsContinuation(response: BrowseResponse): String? =
            response.onResponseReceivedActions
                ?.firstOrNull()
                ?.appendContinuationItemsAction
                ?.continuationItems
                ?.getContinuation()
                ?: response.continuationContents
                    ?.musicPlaylistShelfContinuation
                    ?.continuations
                    ?.getContinuation()

        /**
         * Each song's play count in YouTube's own words ("24M plays"), by song id. Only the album's page
         * has them, while [songs] come from its playlist, so a row counts only for the song with its title.
         */
        fun playCounts(
            response: BrowseResponse,
            songs: List<SongItem>,
        ): Map<String, String> {
            val rows =
                response.contents
                    ?.twoColumnBrowseResultsRenderer
                    ?.secondaryContents
                    ?.sectionListRenderer
                    ?.contents
                    ?.firstOrNull()
                    ?.musicShelfRenderer
                    ?.contents
                    ?.getItems()
                    .orEmpty()
            return songs
                .zip(rows)
                .mapNotNull { (song, row) ->
                    val plays = row.columnText(PLAYS_COLUMN) ?: return@mapNotNull null
                    if (row.columnText(TITLE_COLUMN) == song.title) song.id to plays else null
                }.toMap()
        }

        private const val TITLE_COLUMN = 0
        private const val PLAYS_COLUMN = 2

        private fun MusicResponsiveListItemRenderer.columnText(column: Int): String? =
            flexColumns
                .getOrNull(column)
                ?.musicResponsiveListItemFlexColumnRenderer
                ?.text
                ?.runs
                ?.joinToString("") { it.text }
                ?.takeIf(String::isNotBlank)

        fun durationText(header: MusicResponsiveHeaderRenderer?): String? =
            header
                ?.secondSubtitle
                ?.runs
                ?.splitBySeparator()
                ?.lastOrNull()
                ?.firstOrNull()
                ?.text

        fun isExplicit(header: MusicResponsiveHeaderRenderer?): Boolean =
            header?.subtitleBadge?.any { it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE" } == true

        fun getPlaylistId(response: BrowseResponse): String? {
            var playlistId =
                response.microformat
                    ?.microformatDataRenderer
                    ?.urlCanonical
                    ?.substringAfterLast('=')
            if (playlistId == null) {
                playlistId =
                    response.header
                        ?.musicDetailHeaderRenderer
                        ?.menu
                        ?.menuRenderer
                        ?.topLevelButtons
                        ?.firstOrNull()
                        ?.buttonRenderer
                        ?.navigationEndpoint
                        ?.watchPlaylistEndpoint
                        ?.playlistId
            }
            return playlistId
        }

        fun getTitle(response: BrowseResponse): String? {
            val title = getHeader(response)?.title ?: response.header?.musicDetailHeaderRenderer?.title
            return title?.runs?.firstOrNull()?.text
        }

        fun getYear(response: BrowseResponse): Int? {
            val title = getHeader(response)?.subtitle ?: response.header?.musicDetailHeaderRenderer?.subtitle
            return title
                ?.runs
                ?.lastOrNull()
                ?.text
                ?.toIntOrNull()
        }

        fun getThumbnail(response: BrowseResponse): String? =
            response.background?.musicThumbnailRenderer?.getThumbnailUrl() ?: response.header
                ?.musicDetailHeaderRenderer
                ?.thumbnail
                ?.croppedSquareThumbnailRenderer
                ?.getThumbnailUrl()

        fun getArtists(response: BrowseResponse): List<Artist> {
            val artists =
                getHeader(response)?.straplineTextOne?.runs?.oddElements()?.map {
                    Artist(
                        name = it.text,
                        id = it.navigationEndpoint?.browseEndpoint?.browseId,
                    )
                } ?: response.header?.musicDetailHeaderRenderer?.subtitle?.runs?.splitBySeparator()?.getOrNull(1)?.oddElements()?.map {
                    Artist(
                        name = it.text,
                        id = it.navigationEndpoint?.browseEndpoint?.browseId,
                    )
                } ?: emptyList()

            return artists
        }

        private fun getHeader(response: BrowseResponse): MusicResponsiveHeaderRenderer? {
            val tabs =
                response.contents?.singleColumnBrowseResultsRenderer?.tabs
                    ?: response.contents?.twoColumnBrowseResultsRenderer?.tabs
            val section =
                tabs
                    ?.firstOrNull()
                    ?.tabRenderer
                    ?.content
                    ?.sectionListRenderer
                    ?.contents
                    ?.firstOrNull()
            val header = section?.musicResponsiveHeaderRenderer
            return header
        }

        fun getSongs(
            response: BrowseResponse,
            album: AlbumItem,
        ): List<SongItem> {
            val tabs = response.contents?.singleColumnBrowseResultsRenderer?.tabs ?: response.contents?.twoColumnBrowseResultsRenderer?.tabs
            val shelfRenderer =
                tabs
                    ?.firstOrNull()
                    ?.tabRenderer
                    ?.content
                    ?.sectionListRenderer
                    ?.contents
                    ?.firstOrNull()
                    ?.musicShelfRenderer
                    ?: response.contents
                        ?.twoColumnBrowseResultsRenderer
                        ?.secondaryContents
                        ?.sectionListRenderer
                        ?.contents
                        ?.firstOrNull()
                        ?.musicShelfRenderer

            val songs =
                shelfRenderer?.contents?.getItems()?.mapNotNull {
                    getSong(it, album)
                }
            return songs ?: emptyList()
        }

        fun getSong(
            renderer: MusicResponsiveListItemRenderer,
            album: AlbumItem? = null,
        ): SongItem? {
            return SongItem(
                id = renderer.videoId ?: return null,
                title = PageHelper.extractRuns(renderer.flexColumns, "MUSIC_VIDEO").firstOrNull()?.text ?: return null,
                artists =
                    PageHelper
                        .extractRuns(renderer.flexColumns, "MUSIC_PAGE_TYPE_ARTIST")
                        .map {
                            Artist(
                                name = it.text,
                                id = it.navigationEndpoint?.browseEndpoint?.browseId,
                            )
                        }.ifEmpty {
                            // Fallback to album artists if no artists found in song data
                            album?.artists ?: emptyList()
                        },
                album =
                    album?.let {
                        Album(it.title, it.browseId)
                    } ?: renderer.flexColumns.getOrNull(2)?.musicResponsiveListItemFlexColumnRenderer?.text?.runs?.firstOrNull()?.let {
                        Album(
                            name = it.text,
                            id = it.navigationEndpoint?.browseEndpoint?.browseId!!,
                        )
                    }!!,
                duration =
                    renderer.fixedColumns
                        ?.firstOrNull()
                        ?.musicResponsiveListItemFlexColumnRenderer
                        ?.text
                        ?.runs
                        ?.firstOrNull()
                        ?.text
                        ?.parseTime() ?: return null,
                musicVideoType = renderer.musicVideoType,
                thumbnail = renderer.thumbnail?.musicThumbnailRenderer?.getThumbnailUrl() ?: album?.thumbnail!!,
                explicit =
                    renderer.badges?.find {
                        it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE"
                    } != null,
            )
        }
    }
}
