package io.github.aedev.flow.innertube.pages.explore

/**
 * The surfaces that replaced the Trending page.
 *
 * `FEtrending`, `FEexplore` and `FEshorts` are HTTP 400 on every InnerTube client — WEB, MWEB,
 * ANDROID, IOS, TVHTML5 and WEB_REMIX, with and without the legacy tab tokens, at any `gl`
 * (probed 2026-09-18). Do not try to revive them with a client swap or a params token.
 *
 * charts.youtube.com, which served the music and movie charts, answers 429 to every keyless request
 * since 2026-10-08. Music reads YouTube Music's charts instead; movies have no anonymous source.
 *
 * Only the browse ids live here. Every shelf and tab token is read back out of the response that
 * carried it, so a token rotation cannot strand a destination.
 *
 * @property isRegional YouTube offers the page in some countries only (probed 2026-12-15). Elsewhere it
 *   answers 200 with no contents, so an empty page means "not here" and a retry cannot help.
 * @property hasSubTabs false for Originals, a channel whose tabs (Videos, Posts, Search) hold no shelves.
 */
enum class ExploreDestination(
    val browseId: String,
    val kind: ExploreSectionKind,
    val isRegional: Boolean = false,
    val hasSubTabs: Boolean = true,
) {
    LIVE("UC4R8DWoMoI7CAwX8_LjQHig", ExploreSectionKind.SHELVES),
    GAMING("UCOpNcN46UbXVtpKMrmU4Abg", ExploreSectionKind.GRID),
    MUSIC(MUSIC_CHARTS_BROWSE_ID, ExploreSectionKind.CHART),
    NEWS("FEnews_destination", ExploreSectionKind.SHELVES),
    SPORTS("UCEgdi0XIXXZ-qJOFPf4JSKw", ExploreSectionKind.SHELVES),
    LEARNING("UCtFRv9O2AHqOZjjynzrv-xg", ExploreSectionKind.SHELVES),
    FASHION("UCrpQ4p1Ql_hG8rKXIKM1MOQ", ExploreSectionKind.SHELVES),
    PODCASTS("FEpodcasts_destination", ExploreSectionKind.SHELVES, isRegional = true),
    SHOPPING("UCkYQyvc_i9hXEo4xic9Hh2g", ExploreSectionKind.SHELVES, isRegional = true),
    ORIGINALS("UCqVDpXKLmKeBU_yyt_QkItQ", ExploreSectionKind.SHELVES, hasSubTabs = false),
    COURSES("FEcourses_destination", ExploreSectionKind.SHELVES, isRegional = true),
    ;

    /**
     * The Gaming destination's landing page is a game-card carousel rather than videos, so its
     * Trending tab is browsed directly. Podcasts answers 400 without the token YouTube's own guide
     * link carries. Those are the two tokens not present in a response Flow reads.
     */
    val params: String?
        get() =
            when (this) {
                GAMING -> GAMING_TRENDING_PARAMS
                PODCASTS -> PODCASTS_LANDING_PARAMS
                else -> null
            }
}

/** How a destination's first page is shaped, and therefore how the screen renders it. */
enum class ExploreSectionKind {
    /** A landing page of shelves; each shelf's `moreParams` opens a paginated grid. */
    SHELVES,

    /** A flat grid of videos. */
    GRID,

    /** A ranked, unpaginated chart read from YouTube Music's charts. */
    CHART,
}

internal const val MUSIC_CHARTS_BROWSE_ID = "FEmusic_charts"

private const val GAMING_TRENDING_PARAMS = "Egh0cmVuZGluZw%3D%3D"
private const val PODCASTS_LANDING_PARAMS = "qgcCCAE%3D"
