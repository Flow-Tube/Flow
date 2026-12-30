package io.github.aedev.flow.data.local

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.core.Preferences
import io.github.aedev.flow.applock.AppLockSettings
import io.github.aedev.flow.applock.DEFAULT_APP_LOCK_DELAY_MINUTES
import io.github.aedev.flow.data.account.HomeSource
import io.github.aedev.flow.data.model.SponsorBlockCategories
import io.github.aedev.flow.data.music.artwork.ArtworkLoopQuality
import io.github.aedev.flow.data.music.artwork.ArtworkSourceOrder
import io.github.aedev.flow.data.music.artwork.MusicVideoArtworkLength
import io.github.aedev.flow.data.music.artwork.MusicVideoArtworkOptions
import io.github.aedev.flow.data.music.artwork.MusicVideoArtworkQuality
import io.github.aedev.flow.data.music.artwork.RankedArtworkSource
import io.github.aedev.flow.data.music.artwork.resolveArtworkLoopQuality
import io.github.aedev.flow.data.music.artwork.resolveMusicVideoArtworkLength
import io.github.aedev.flow.data.music.artwork.resolveMusicVideoArtworkQuality
import io.github.aedev.flow.data.music.podcast.MusicPodcasts
import io.github.aedev.flow.data.playlist.PlaylistCardColour
import io.github.aedev.flow.data.playlist.PlaylistListOrder
import io.github.aedev.flow.data.profile.StoreScope
import io.github.aedev.flow.data.translation.TranslationServerType
import io.github.aedev.flow.data.translation.TranslationSettings
import io.github.aedev.flow.data.video.DownloadBatchQuality
import io.github.aedev.flow.data.video.PendingChannelDownload
import io.github.aedev.flow.data.video.PendingChannelDownloads
import io.github.aedev.flow.data.video.downloader.work.RetagResult
import io.github.aedev.flow.data.video.storage.DownloadLocation
import io.github.aedev.flow.network.AppProxyConfig
import io.github.aedev.flow.network.AppProxyType
import io.github.aedev.flow.notification.UpcomingReminder
import io.github.aedev.flow.notification.WaitingVideo
import io.github.aedev.flow.player.musicvideo.MusicVideoQuality
import io.github.aedev.flow.player.musicvideo.resolveMusicVideoQuality
import io.github.aedev.flow.player.stream.CaptionTrackResolver
import io.github.aedev.flow.ui.components.videoplayer.subtitle.SubtitleBoxShape
import io.github.aedev.flow.ui.components.videoplayer.subtitle.SubtitleEdgeType
import io.github.aedev.flow.ui.components.videoplayer.subtitle.SubtitleFont
import io.github.aedev.flow.ui.components.videoplayer.subtitle.SubtitleStyle
import io.github.aedev.flow.utils.AppLanguageManager
import io.github.aedev.flow.utils.DateContextMode
import io.github.aedev.flow.utils.DateDisplayMode
import io.github.aedev.flow.utils.DateFormatStyle
import io.github.aedev.flow.utils.NetworkState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal fun resolveMigratedHideWatchedPreference(
    splitValue: Boolean?,
    legacyValue: Boolean?,
): Boolean = splitValue ?: legacyValue ?: false

/** Music playlists keep their own list or grid choice; until it is made they follow the one both kinds shared. */
internal fun resolveMusicPlaylistsCompactLayout(
    musicValue: Boolean?,
    sharedValue: Boolean?,
): Boolean = musicValue ?: sharedValue ?: false

internal val Context.playerPreferencesDataStore: DataStore<Preferences> by safePreferencesDataStore(
    name = "player_preferences",
    scope = StoreScope.PROFILE_SETTINGS,
    produceMigrations = { listOf(PlayerPreferences.watchActionDefaultsMigration()) },
)

const val DEEP_FLOW_NEVER_EXPIRES_HOURS = 0
private const val PLAYLIST_SORT_SEPARATOR = "|"
private const val CHANNEL_SPEED_SEPARATOR = "|"
const val CONTENT_LANGUAGE_FOLLOW_APP = "app"
const val DEFAULT_PORTRAIT_SEEKBAR_PADDING_DP = 16
const val MAX_PORTRAIT_SEEKBAR_PADDING_DP = 64
const val DEFAULT_FULLSCREEN_SEEKBAR_PADDING_DP = 48
const val MAX_FULLSCREEN_SEEKBAR_PADDING_DP = 120
const val DEFAULT_CONCURRENT_DOWNLOADS = 3
const val MAX_CONCURRENT_DOWNLOADS = 5
const val MAX_DOWNLOAD_THREADS = 8

/** On until turned off, matching NewPipe's default and the Background button (#1298). */
const val DEFAULT_BACKGROUND_PLAY_ENABLED = true

/** On until turned off: a swipe from recents has kept playback going since #1321. */
const val DEFAULT_KEEP_PLAYING_AFTER_SWIPE = true

val DEFAULT_NAV_TAB_ORDER = listOf(0, 1, 2, 3, 4, 5, 6, 7, 8)

private const val MAX_UNPLAYABLE_VIDEO_IDS = 1_000

/**
 * Preferences that never leave the device in a backup: the proxy password and the translation
 * server's API key, SponsorBlock's submission id, which is a private identity for the user's votes
 * and segments, and the app lock, which a restored backup must not be able to turn on or off.
 */
private val BackupExcludedKeys =
    setOf(
        "proxy_password",
        "translation_api_key",
        "sb_user_id",
        "app_lock_enabled",
        "app_lock_delay_minutes",
        "app_lock_hide_in_recents",
        WatchActionDefaultsMigration.UPGRADED.name,
        "recent_share_targets",
    )

private val ReminderJson = Json { ignoreUnknownKeys = true }

private fun String?.decodeUnplayableIds(): Set<String> =
    if (isNullOrBlank()) emptySet() else splitToSequence('\n').filter { it.isNotBlank() }.toCollection(LinkedHashSet())

class PlayerPreferences(
    context: Context,
) {
    private val context: Context = context.applicationContext

    private object Keys {
        val BACKGROUND_PLAY_ENABLED = booleanPreferencesKey("background_play_enabled")
        val KEEP_PLAYING_AFTER_SWIPE = booleanPreferencesKey("keep_playing_after_swipe")
        val AUTOPLAY_ENABLED = booleanPreferencesKey("autoplay_enabled")
        val QUEUE_AUTOPLAY_ENABLED = booleanPreferencesKey("queue_autoplay_enabled")
        val START_VIDEOS_PAUSED = booleanPreferencesKey("start_videos_paused")
        val OPEN_VIDEOS_FULLSCREEN = booleanPreferencesKey("open_videos_fullscreen")
        val MUSIC_ENDLESS_RADIO_ENABLED = booleanPreferencesKey("music_endless_radio_enabled")
        val MUSIC_RADIO_SIMILAR_MIX = booleanPreferencesKey("music_radio_similar_mix")
        val AUTOPLAY_COUNTDOWN_SECONDS = intPreferencesKey("autoplay_countdown_seconds")
        val VIDEO_LOOP_ENABLED = booleanPreferencesKey("video_loop_enabled")
        val VIDEO_AMBIENT_MODE_ENABLED = booleanPreferencesKey("video_ambient_mode_enabled")
        val VIDEO_AMBIENT_GLOW_ENABLED = booleanPreferencesKey("video_ambient_glow_enabled")
        val VIDEO_AMBIENT_IMMERSIVE_ENABLED = booleanPreferencesKey("video_ambient_immersive_enabled")
        val VIDEO_AMBIENT_GLOW_BATTERY_SAVER = booleanPreferencesKey("video_ambient_glow_battery_saver")
        val VIDEO_AMBIENT_RESPONSIVE = booleanPreferencesKey("video_ambient_responsive")
        val VIDEO_AMBIENT_IMMERSIVE_SCROLL_DIM = booleanPreferencesKey("video_ambient_immersive_scroll_dim")
        val PREFERRED_SUBTITLE_LANGUAGE = stringPreferencesKey("preferred_subtitle_language")
        val TRANSCRIPT_LANGUAGE = stringPreferencesKey("transcript_language")
        val SUBTITLE_FONT_SIZE = floatPreferencesKey("subtitle_font_size")
        val SUBTITLE_TEXT_COLOR = intPreferencesKey("subtitle_text_color")
        val SUBTITLE_BACKGROUND_COLOR = intPreferencesKey("subtitle_background_color")
        val SUBTITLE_BOLD = booleanPreferencesKey("subtitle_bold")
        val SUBTITLE_WINDOW_COLOR = intPreferencesKey("subtitle_window_color")
        val SUBTITLE_EDGE_TYPE = stringPreferencesKey("subtitle_edge_type")
        val SUBTITLE_EDGE_COLOR = intPreferencesKey("subtitle_edge_color")
        val SUBTITLE_BOTTOM_PADDING = floatPreferencesKey("subtitle_bottom_padding")
        val SUBTITLE_FULLSCREEN_BOTTOM_PADDING = floatPreferencesKey("subtitle_fullscreen_bottom_padding")
        val SUBTITLE_VERTICAL_FULLSCREEN_BOTTOM_PADDING = floatPreferencesKey("subtitle_vertical_fullscreen_bottom_padding")
        val SUBTITLE_BOX_SHAPE = stringPreferencesKey("subtitle_box_shape")
        val SUBTITLE_CORNER_RADIUS = floatPreferencesKey("subtitle_corner_radius")
        val SUBTITLE_BORDER_WIDTH = floatPreferencesKey("subtitle_border_width")
        val SUBTITLE_BORDER_COLOR = intPreferencesKey("subtitle_border_color")
        val SUBTITLE_FONT = stringPreferencesKey("subtitle_font")
        val PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        val SLEEP_TIMER_CLOSE_APP_ON_EXPIRY = booleanPreferencesKey("sleep_timer_close_app_on_expiry")
        val ORIGINAL_TITLES = booleanPreferencesKey("original_titles")
        val MUSIC_LOUDNESS_NORMALIZATION_ENABLED = booleanPreferencesKey("music_loudness_normalization_enabled")
        val SKIP_SILENCE_ENABLED = booleanPreferencesKey("skip_silence_enabled")
        val SPONSOR_BLOCK_ENABLED = booleanPreferencesKey("sponsor_block_enabled")
        val AUTO_PIP_ENABLED = booleanPreferencesKey("auto_pip_enabled")
        val MANUAL_PIP_BUTTON_ENABLED = booleanPreferencesKey("manual_pip_button_enabled")
        val VIDEO_VOLUME_NORMALIZATION = booleanPreferencesKey("video_volume_normalization")
        val VIDEO_STABLE_VOLUME = booleanPreferencesKey("video_stable_volume")

        // Audio track preference
        val PREFERRED_AUDIO_LANGUAGE = stringPreferencesKey("preferred_audio_language")

        // Subtitle preferences
        val AUTO_ENABLE_SUBTITLES = booleanPreferencesKey("auto_enable_subtitles")

        // UI preferences
        val GRID_ITEM_SIZE = stringPreferencesKey("grid_item_size")
        val SLIDER_STYLE = stringPreferencesKey("slider_style")
        val MUSIC_PLAYER_BACKGROUND_STYLE = stringPreferencesKey("music_player_background_style")
        val HIDE_MUSIC_PLAYER_ARTWORK = booleanPreferencesKey("hide_music_player_artwork")
        val MUSIC_ARTWORK_CONTROL_COLORS = booleanPreferencesKey("music_artwork_control_colors")
        val VIDEO_ARTWORK_COLORS = booleanPreferencesKey("video_artwork_colors")
        val MUSIC_PLAIN_CONTROL_COLORS = stringPreferencesKey("music_plain_control_colors")
        val MUSIC_SLEEP_TIMER_BUTTON = booleanPreferencesKey("music_sleep_timer_button")
        val MINI_COVER_SHAPE = stringPreferencesKey("mini_cover_shape")
        val MINI_COVER_MOTION = stringPreferencesKey("mini_cover_motion")
        val MINI_COVER_SHAPES = stringPreferencesKey("mini_cover_shapes")
        val MINI_COVER_PAUSED_SHAPE = stringPreferencesKey("mini_cover_paused_shape")
        val MINI_BAR_PROGRESS = stringPreferencesKey("mini_bar_progress")
        val MINI_BAR_BACKGROUND = stringPreferencesKey("mini_bar_background")
        val MINI_COVER_RING = booleanPreferencesKey("mini_cover_ring")
        val MINI_BAR_BUTTONS = stringPreferencesKey("mini_bar_buttons")
        val MUSIC_PLAYER_BUTTONS = stringPreferencesKey("music_player_buttons")
        val MINI_COVER_TAP = stringPreferencesKey("mini_cover_tap")
        val MINI_LONG_PRESS = stringPreferencesKey("mini_long_press")
        val MUSIC_SPLIT_TRANSPORT = booleanPreferencesKey("music_split_transport")
        val MUSIC_CLASSIC_PLAIN_PLAY = booleanPreferencesKey("music_classic_plain_play")
        val MUSIC_PLAYER_FOLLOW_LIGHT_THEME = booleanPreferencesKey("music_player_follow_light_theme")
        val SHORTS_PLAYER_UI_MODE = stringPreferencesKey("shorts_player_ui_mode")
        val GESTURE_OVERLAY_STYLE = stringPreferencesKey("gesture_overlay_style")
        val GROUPED_QUALITY_SELECTOR_ENABLED = booleanPreferencesKey("grouped_quality_selector_enabled")
        val QUALITY_SIZES_ENABLED = booleanPreferencesKey("quality_sizes_enabled")
        val PAID_PROMOTION_LABEL = booleanPreferencesKey("paid_promotion_label")
        val SHORTS_CONTENT_ENABLED = booleanPreferencesKey("shorts_content_enabled")
        val CHANNEL_SHORTS_TAB_WHEN_HIDDEN = booleanPreferencesKey("channel_shorts_tab_when_hidden")
        val SEARCH_SHORTS_WHEN_HIDDEN = booleanPreferencesKey("search_shorts_when_hidden")
        val NOTES_ENABLED = booleanPreferencesKey("notes_enabled")
        val CHANNEL_NOTES_ENABLED = booleanPreferencesKey("channel_notes_enabled")
        val VIDEO_NOTES_ENABLED = booleanPreferencesKey("video_notes_enabled")
        val SHORTS_SHELF_ENABLED = booleanPreferencesKey("shorts_shelf_enabled")
        val LIBRARY_SHELF_PREVIEWS_ENABLED = booleanPreferencesKey("library_shelf_previews_enabled")
        val SEPARATE_PLAYLIST_KINDS = booleanPreferencesKey("separate_playlist_kinds")
        val PLAYLIST_LIST_ORDER = stringPreferencesKey("playlist_list_order")
        val PLAYLISTS_COMPACT_LAYOUT = booleanPreferencesKey("playlists_compact_layout")
        val PLAYLISTS_COMPACT_CARDS = booleanPreferencesKey("playlists_compact_cards")
        val PLAYLISTS_COMPACT_LAYOUT_MUSIC = booleanPreferencesKey("playlists_compact_layout_music")
        val PLAYLISTS_CARD_COLOUR = stringPreferencesKey("playlists_card_colour")
        val PLAYLISTS_SHOW_MUSIC = booleanPreferencesKey("playlists_show_music")
        val HOME_SHORTS_SHELF_ENABLED = booleanPreferencesKey("home_shorts_shelf_enabled")
        val HOME_SUBSCRIPTIONS_ENABLED = booleanPreferencesKey("home_subscriptions_enabled")
        val HOME_SNAPSHOT_RECORDING = booleanPreferencesKey("home_snapshot_recording")
        val HOME_TITLE_PHRASES = booleanPreferencesKey("home_title_phrases")
        val HOME_NARROW_TASTE = booleanPreferencesKey("home_narrow_taste")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val SUBSCRIPTION_COLLABORATIONS_ENABLED = booleanPreferencesKey("subscription_collaborations_enabled")
        val NOTES_SORT = stringPreferencesKey("notes_sort")
        val SHOW_WATCH_PROGRESS = booleanPreferencesKey("show_watch_progress")
        val WATCH_HISTORY_PAUSED = booleanPreferencesKey("watch_history_paused")
        val HOME_NAVIGATION_ENABLED = booleanPreferencesKey("home_navigation_enabled")
        val SHORTS_NAVIGATION_ENABLED = booleanPreferencesKey("shorts_navigation_enabled")
        val BOTTOM_NAV_HIDE_ON_SCROLL = booleanPreferencesKey("bottom_nav_hide_on_scroll")
        val TOP_BAR_HIDE_ON_SCROLL = booleanPreferencesKey("top_bar_hide_on_scroll")
        val VIDEO_CARD_STYLE = stringPreferencesKey("video_card_style")
        val THUMBNAIL_SIZE = stringPreferencesKey("thumbnail_size")
        val BOTTOM_NAV_LABELS = stringPreferencesKey("bottom_nav_labels")
        val BOTTOM_NAV_STYLE = stringPreferencesKey("bottom_nav_style")
        val BAR_BLUR = booleanPreferencesKey("bar_blur")
        val BOTTOM_NAV_SCRUB = booleanPreferencesKey("bottom_nav_scrub")
        val BOTTOM_NAV_ICON_POP = booleanPreferencesKey("bottom_nav_icon_pop")
        val BOTTOM_NAV_BOUNCY_PILL = booleanPreferencesKey("bottom_nav_bouncy_pill")
        val BOTTOM_NAV_SCROLL = stringPreferencesKey("bottom_nav_scroll")
        val BOTTOM_NAV_MINI_BESIDE = booleanPreferencesKey("bottom_nav_mini_beside")
        val BOTTOM_NAV_COLOURS = stringPreferencesKey("bottom_nav_colours")
        val SEARCH_SHOWS_NAV_BAR = booleanPreferencesKey("search_shows_nav_bar")
        val SUBS_SEARCH_OPENS_GLOBAL = booleanPreferencesKey("subs_search_opens_global")
        val HIDE_TOP_SEARCH_WITH_TAB = booleanPreferencesKey("hide_top_search_with_tab")
        val CHANNEL_OPENS_ON_VIDEOS = booleanPreferencesKey("channel_opens_on_videos")
        val CHANNEL_WATCH_FILTER = stringPreferencesKey("channel_watch_filter")
        val INNER_PAGES_SHOW_NAV_BAR = booleanPreferencesKey("inner_pages_show_nav_bar")
        val TAB_TAP_GOES_BACK = booleanPreferencesKey("tab_tap_goes_back")
        val MUSIC_NAVIGATION_ENABLED = booleanPreferencesKey("music_navigation_enabled")
        val SEARCH_NAV_TAB_ENABLED = booleanPreferencesKey("search_nav_tab_enabled")
        val CATEGORIES_NAV_TAB_ENABLED = booleanPreferencesKey("categories_nav_tab_enabled")
        val DOWNLOADS_NAV_TAB_ENABLED = booleanPreferencesKey("downloads_nav_tab_enabled")
        val LOCAL_MEDIA_NAV_TAB_ENABLED = booleanPreferencesKey("local_media_nav_tab_enabled")
        val PREFERRED_LYRICS_PROVIDER = stringPreferencesKey("preferred_lyrics_provider")
        val LYRICS_PROVIDER_ORDER = stringPreferencesKey("lyrics_provider_order")
        val LYRICS_TEXT_ALIGN = stringPreferencesKey("lyrics_text_align")
        val LYRICS_SHOW_TRANSLATION = booleanPreferencesKey("lyrics_show_translation")
        val LYRICS_SHOW_ROMANIZATION = booleanPreferencesKey("lyrics_show_romanization")
        val LYRICS_ON_LOCK_SCREEN = booleanPreferencesKey("lyrics_on_lock_screen")
        val LYRICS_IN_MINI_PLAYER = booleanPreferencesKey("lyrics_in_mini_player")
        val IMMERSIVE_LYRICS_ON_COVER = booleanPreferencesKey("immersive_lyrics_on_cover")
        val IMMERSIVE_ARTWORK_LOOK = stringPreferencesKey("immersive_artwork_look")
        val MUSIC_LYRICS_BACKDROP = stringPreferencesKey("music_lyrics_backdrop")
        val MUSIC_LYRICS_COLOUR = stringPreferencesKey("music_lyrics_colour")
        val IMMERSIVE_FULL_ARTWORK = booleanPreferencesKey("immersive_full_artwork")
        val IMMERSIVE_BEHIND_ART = stringPreferencesKey("immersive_behind_art")
        val IMMERSIVE_MOVING_REFLECTION = booleanPreferencesKey("immersive_moving_reflection")
        val IMMERSIVE_REFLECTION_MOTION = stringPreferencesKey("immersive_reflection_motion")
        val IMMERSIVE_REFLECTION_BLUR = booleanPreferencesKey("immersive_reflection_blur")
        val IMMERSIVE_LOOK = stringPreferencesKey("immersive_look")
        val IMMERSIVE_SHADE = booleanPreferencesKey("immersive_shade")
        val MUSIC_PLAYER_LYRIC_LINE = booleanPreferencesKey("music_player_lyric_line")
        val MUSIC_PLAYER_HIDE_TITLE = booleanPreferencesKey("music_player_hide_title")
        val MUSIC_PLAYER_ACCENT_TITLE = booleanPreferencesKey("music_player_accent_title")
        val MUSIC_COVER_TAP = stringPreferencesKey("music_cover_tap")
        val MUSIC_BUTTON_STYLE = stringPreferencesKey("music_button_style")
        val LYRICS_ON_DEMAND = booleanPreferencesKey("lyrics_on_demand")
        val LYRICS_ON_LOCK_SCREEN_DELAY_MS = intPreferencesKey("lyrics_on_lock_screen_delay_ms")
        val LYRICS_SPONSORBLOCK_TIMING = booleanPreferencesKey("lyrics_sponsorblock_timing")
        val LYRICS_AUTO_ROMANIZE = booleanPreferencesKey("lyrics_auto_romanize")
        val LYRICS_ROMANIZATION_ONLY = booleanPreferencesKey("lyrics_romanization_only")
        val MUSIC_KEEP_SCREEN_ON = booleanPreferencesKey("music_keep_screen_on")
        val LYRICS_BLUR_OTHER_LINES = booleanPreferencesKey("lyrics_blur_other_lines")
        val LYRICS_ANIMATION_STYLE = stringPreferencesKey("lyrics_animation_style")
        val LYRICS_GLOW = stringPreferencesKey("lyrics_glow")
        val LYRICS_BACKGROUND = stringPreferencesKey("lyrics_background")
        val LYRICS_PROVIDER_ENABLED_BETTERLYRICS = booleanPreferencesKey("lyrics_provider_enabled_betterlyrics")
        val LYRICS_PROVIDER_ENABLED_SIMPMUSIC = booleanPreferencesKey("lyrics_provider_enabled_simpmusic")
        val LYRICS_PROVIDER_ENABLED_LYRICSPLUS = booleanPreferencesKey("lyrics_provider_enabled_lyricsplus")
        val LYRICS_PROVIDER_ENABLED_LRCLIB = booleanPreferencesKey("lyrics_provider_enabled_lrclib")
        val LYRICS_PROVIDER_ENABLED_YOUTUBE = booleanPreferencesKey("lyrics_provider_enabled_youtube")
        val LYRICS_PROVIDER_ENABLED_KUGOU = booleanPreferencesKey("lyrics_provider_enabled_kugou")
        val LYRICS_PROVIDER_ENABLED_PAXSENIX = booleanPreferencesKey("lyrics_provider_enabled_paxsenix")
        val LYRICS_PROVIDER_ENABLED_YOUTUBESUBTITLE = booleanPreferencesKey("lyrics_provider_enabled_youtubesubtitle")
        val LYRICS_PROVIDER_ENABLED_LRCRED = booleanPreferencesKey("lyrics_provider_enabled_lrcred")
        val LYRICS_PROVIDER_ENABLED_UNISON = booleanPreferencesKey("lyrics_provider_enabled_unison")
        val LYRICS_PROVIDER_ENABLED_NETEASE = booleanPreferencesKey("lyrics_provider_enabled_netease")
        val LYRICS_PROVIDER_ENABLED_AMLL = booleanPreferencesKey("lyrics_provider_enabled_amll")
        val LYRICS_PROVIDER_ENABLED_LIMUSIC = booleanPreferencesKey("lyrics_provider_enabled_limusic")
        val CONTINUE_WATCHING_ENABLED = booleanPreferencesKey("continue_watching_enabled")
        val SHOW_RELATED_VIDEOS = booleanPreferencesKey("show_related_videos")
        val SHOW_RELATED_COLLECTIONS = booleanPreferencesKey("show_related_collections")
        val HOME_VIEW_MODE = stringPreferencesKey("home_view_mode")
        val HOME_FEED_COLUMNS = stringPreferencesKey("home_feed_columns")
        val HOME_FEED_ENABLED = booleanPreferencesKey("home_feed_enabled")
        val REFRESH_HOME_ON_RESELECT = booleanPreferencesKey("refresh_home_on_reselect")
        val SEARCH_AUTO_KEYBOARD = booleanPreferencesKey("search_auto_keyboard")
        val FEED_AUTOPLAY = stringPreferencesKey("feed_autoplay")
        val HOME_SOURCE = stringPreferencesKey("home_source")
        val MUSIC_HOME_SOURCE = stringPreferencesKey("music_home_source")
        val HOME_CHIPS_ENABLED = booleanPreferencesKey("home_chips_enabled")
        val HOME_NEW_VIDEOS_BUTTON_ENABLED = booleanPreferencesKey("home_new_videos_button_enabled")
        val RELATED_CARD_STYLE = stringPreferencesKey("related_card_style")

        // SponsorBlock per-category action keys
        val SB_ACTION_SPONSOR = stringPreferencesKey("sb_action_sponsor")
        val SB_ACTION_INTRO = stringPreferencesKey("sb_action_intro")
        val SB_ACTION_OUTRO = stringPreferencesKey("sb_action_outro")
        val SB_ACTION_SELFPROMO = stringPreferencesKey("sb_action_selfpromo")
        val SB_ACTION_INTERACTION = stringPreferencesKey("sb_action_interaction")
        val SB_ACTION_MUSIC_OFFTOPIC = stringPreferencesKey("sb_action_music_offtopic")
        val SB_ACTION_FILLER = stringPreferencesKey("sb_action_filler")
        val SB_ACTION_PREVIEW = stringPreferencesKey("sb_action_preview")
        val SB_ACTION_EXCLUSIVE_ACCESS = stringPreferencesKey("sb_action_exclusive_access")
        val SB_ACTION_HOOK = stringPreferencesKey("sb_action_hook")
        val SB_ACTION_HIGHLIGHT = stringPreferencesKey("sb_action_poi_highlight")

        // SponsorBlock per-category color keys
        val SB_COLOR_SPONSOR = intPreferencesKey("sb_color_sponsor")
        val SB_COLOR_INTRO = intPreferencesKey("sb_color_intro")
        val SB_COLOR_OUTRO = intPreferencesKey("sb_color_outro")
        val SB_COLOR_SELFPROMO = intPreferencesKey("sb_color_selfpromo")
        val SB_COLOR_INTERACTION = intPreferencesKey("sb_color_interaction")
        val SB_COLOR_MUSIC_OFFTOPIC = intPreferencesKey("sb_color_music_offtopic")
        val SB_COLOR_FILLER = intPreferencesKey("sb_color_filler")
        val SB_COLOR_PREVIEW = intPreferencesKey("sb_color_preview")
        val SB_COLOR_EXCLUSIVE_ACCESS = intPreferencesKey("sb_color_exclusive_access")
        val SB_COLOR_HOOK = intPreferencesKey("sb_color_hook")
        val SB_COLOR_HIGHLIGHT = intPreferencesKey("sb_color_poi_highlight")

        // SponsorBlock submit
        val SB_SUBMIT_ENABLED = booleanPreferencesKey("sb_submit_enabled")
        val SB_USER_ID = stringPreferencesKey("sb_user_id")
        val SB_SKIP_NOTICE_ENABLED = booleanPreferencesKey("sb_skip_notice_enabled")
        val SB_START_OFF = booleanPreferencesKey("sb_start_off")
        val SB_SKIP_BUTTON_STYLE = stringPreferencesKey("sb_skip_button_style")

        // DeArrow
        val DEARROW_ENABLED = booleanPreferencesKey("dearrow_enabled")
        val DEARROW_BADGE_ENABLED = booleanPreferencesKey("dearrow_badge_enabled")
        val DEARROW_RANDOM_FRAME = booleanPreferencesKey("dearrow_random_frame")
        val DEARROW_THUMBNAILS_ONLY = booleanPreferencesKey("dearrow_thumbnails_only")
        val DEARROW_TITLES_ONLY = booleanPreferencesKey("dearrow_titles_only")

        // AI channel list
        val AI_LIST_BLOCK_ENABLED = booleanPreferencesKey("ai_list_block_enabled")
        val AI_LIST_WARN_ENABLED = booleanPreferencesKey("ai_list_warn_enabled")
        val AI_LIST_ALLOWED = stringPreferencesKey("ai_list_allowed")
        val AI_LIST_REPORT_ENABLED = booleanPreferencesKey("ai_list_report_enabled")
        val AI_LIST_REPORT_NAME = stringPreferencesKey("ai_list_report_name")
        val AI_MUSIC_BLOCK_ENABLED = booleanPreferencesKey("ai_music_block_enabled")

        // Notification preferences
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val NOTIF_NEW_VIDEOS_ENABLED = booleanPreferencesKey("notif_new_videos_enabled")
        val NOTIF_SHORTS_ENABLED = booleanPreferencesKey("notif_shorts_enabled")
        val NOTIF_SCHEDULED_ENABLED = booleanPreferencesKey("notif_scheduled_enabled")
        val NOTIF_REMINDERS_ENABLED = booleanPreferencesKey("notif_reminders_enabled")
        val NOTIF_GENERAL_ENABLED = booleanPreferencesKey("notif_general_enabled")

        // Fullscreen Player
        val ADAPTIVE_PLAYER_SIZE_ENABLED = booleanPreferencesKey("adaptive_player_size_enabled")
        val SCRUB_PREVIEW_STYLE = stringPreferencesKey("scrub_preview_style")

        // Mini Player Customizations
        val MINI_PLAYER_SCALE = floatPreferencesKey("mini_player_scale")
        val MINI_PLAYER_SHOW_SKIP_CONTROLS = booleanPreferencesKey("mini_player_show_skip_controls")
        val MINI_PLAYER_SHOW_NEXT_PREV_CONTROLS = booleanPreferencesKey("mini_player_show_next_prev_controls")
        val MINI_PLAYER_QUEUE_BUTTON = booleanPreferencesKey("mini_player_queue_button")
        val MINI_PLAYER_CONTINUE_WATCHING_ENABLED = booleanPreferencesKey("mini_player_continue_watching_enabled")
        val CONTINUE_WATCHING_DISMISSED = stringPreferencesKey("continue_watching_dismissed")
        val MINIMIZE_TO_AUDIO_BAR = booleanPreferencesKey("minimize_to_audio_bar")
        val SHOW_RESTORED_MUSIC_MINI_PLAYER = booleanPreferencesKey("show_restored_music_mini_player")
        val OPEN_MUSIC_PLAYER_ON_PLAY = booleanPreferencesKey("open_music_player_on_play")

        // Subscriptions feed view mode
        val SUBS_FULL_WIDTH_VIEW = booleanPreferencesKey("subs_full_width_view")
        val SUBS_SORT_MODE = stringPreferencesKey("subs_sort_mode")
        val SUBS_SELECTED_GROUP = stringPreferencesKey("subs_selected_group")
        val SUBS_UNGROUPED_ENABLED = booleanPreferencesKey("subs_ungrouped_enabled")
        val SUBS_GROUPS_ENABLED = booleanPreferencesKey("subs_groups_enabled")
        val SUBS_UNGROUPED_POSITION = intPreferencesKey("subs_ungrouped_position")
        val SUBS_POSTS_CHIP = booleanPreferencesKey("subs_posts_chip")
        val SUBS_HIDDEN_GROUPS = stringSetPreferencesKey("subs_hidden_groups")
        val SUBS_GROUPS_OUT_OF_ALL = stringSetPreferencesKey("subs_groups_out_of_all")
        val SUBS_ALL_CHIP = booleanPreferencesKey("subs_all_chip")
        val SUBS_PINNED_CHANNELS = stringPreferencesKey("subs_pinned_channels")
        val SUBS_CHANNEL_SEEN_AT = stringPreferencesKey("subs_channel_seen_at")
        val SUBS_NEW_VIDEOS_SINCE = longPreferencesKey("subs_new_videos_since")
        val SUBS_REFRESH_ON_STARTUP = booleanPreferencesKey("subs_refresh_on_startup")
        val SUBS_REFRESH_WHEN_OPENED = booleanPreferencesKey("subs_refresh_when_opened")
        val SUBS_LAST_REFRESH_TIME = longPreferencesKey("subs_last_refresh_time")
        val INBOX_FEED_SINCE = longPreferencesKey("inbox_feed_since")
        val INBOX_SOURCE = stringPreferencesKey("inbox_source")
        val SUBS_LAST_REFRESHED_COUNT = intPreferencesKey("subs_last_refreshed_count")
        val SUBS_SHOW_CHECKED_VIDEO_COUNT = booleanPreferencesKey("subs_show_checked_video_count")
        val SHOW_CHANNEL_GROUP_BADGES = booleanPreferencesKey("show_channel_group_badges")

        // Navigation tab preferences
        val NAV_TAB_ORDER = stringPreferencesKey("nav_tab_order")
        val DEFAULT_NAV_TAB_INDEX = intPreferencesKey("default_nav_tab_index")

        // Remember playback speed
        val REMEMBER_PLAYBACK_SPEED = booleanPreferencesKey("remember_playback_speed")
        val MUSIC_AT_NORMAL_SPEED = booleanPreferencesKey("music_at_normal_speed")
        val MUSIC_VIDEO_SWITCH = booleanPreferencesKey("music_video_switch")
        val ANIMATED_ARTWORK = booleanPreferencesKey("animated_artwork")

        // Replaced by ANIMATED_ARTWORK_SOURCES and only read until that list is first saved.
        val ANIMATED_ARTWORK_SOURCE = stringPreferencesKey("animated_artwork_source")
        val ANIMATED_ARTWORK_CANVAS_FIRST = booleanPreferencesKey("animated_artwork_canvas_first")
        val ANIMATED_ARTWORK_MUSIC_VIDEO = booleanPreferencesKey("animated_artwork_music_video")
        val ANIMATED_ARTWORK_SOURCES = stringPreferencesKey("animated_artwork_sources")
        val ANIMATED_ARTWORK_VIDEO_QUALITY = stringPreferencesKey("animated_artwork_video_quality")
        val ANIMATED_ARTWORK_VIDEO_LENGTH = stringPreferencesKey("animated_artwork_video_length")
        val MUSIC_REPEAT_MODE = intPreferencesKey("music_repeat_mode")
        val MUSIC_RESUME_LONG_TRACKS = booleanPreferencesKey("music_resume_long_tracks")
        val MUSIC_PODCASTS = stringPreferencesKey("music_podcasts")
        val MUSIC_CROSSFADE_SECONDS = intPreferencesKey("music_crossfade_seconds")
        val MUSIC_CROSSFADE_ENABLED = booleanPreferencesKey("music_crossfade_enabled")
        val MUSIC_CROSSFADE_MS = intPreferencesKey("music_crossfade_ms")
        val MUSIC_CROSSFADE_KEEP_ALBUMS = booleanPreferencesKey("music_crossfade_keep_albums")
        val MUSIC_CROSSFADE_CURVE = stringPreferencesKey("music_crossfade_curve")
        val MUSIC_CROSSFADE_AUTO_ADVANCE = booleanPreferencesKey("music_crossfade_auto_advance")
        val MUSIC_CROSSFADE_MANUAL_SKIP = booleanPreferencesKey("music_crossfade_manual_skip")
        val FADE_PAUSE_RESUME = booleanPreferencesKey("fade_pause_resume")
        val FADE_PAUSE_RESUME_MS = intPreferencesKey("fade_pause_resume_ms")
        val SEEK_CROSSFADE = booleanPreferencesKey("seek_crossfade")
        val SEEK_CROSSFADE_MS = intPreferencesKey("seek_crossfade_ms")
        val MUSIC_TRACK_GAP_MS = intPreferencesKey("music_track_gap_ms")
        val MUSIC_TRACK_GAP_KEEP_ALBUMS = booleanPreferencesKey("music_track_gap_keep_albums")
        val RECAP_SOURCE = stringPreferencesKey("recap_source")
        val HIDDEN_MUSIC_HOME_SHELVES = stringSetPreferencesKey("hidden_music_home_shelves")
        val HIDDEN_LIBRARY_SECTIONS = stringSetPreferencesKey("hidden_library_sections")
        val SPEED_PER_CHANNEL = booleanPreferencesKey("speed_per_channel")
        val CHANNEL_PLAYBACK_SPEEDS = stringSetPreferencesKey("channel_playback_speeds")

        // Subscription check interval
        val SUBSCRIPTION_CHECK_INTERVAL_MINUTES = intPreferencesKey("subscription_check_interval_minutes")

        // Custom playback speeds
        val CUSTOM_SPEEDS_ENABLED = booleanPreferencesKey("custom_speeds_enabled")
        val CUSTOM_SPEED_PRESETS = stringPreferencesKey("custom_speed_presets")
        val SPEED_SLIDER_ENABLED = booleanPreferencesKey("speed_slider_enabled")

        // Content filtering
        val HIDE_WATCHED_VIDEOS = booleanPreferencesKey("hide_watched_videos")
        val HIDE_WATCHED_HOME_FEED = booleanPreferencesKey("hide_watched_home_feed")
        val HIDE_WATCHED_SUBSCRIPTIONS = booleanPreferencesKey("hide_watched_subscriptions")
        val HIDE_WATCHED_SHORTS = booleanPreferencesKey("hide_watched_shorts")
        val HIDE_WATCHED_SUGGESTIONS = booleanPreferencesKey("hide_watched_suggestions")
        val WATCHED_THRESHOLD = stringPreferencesKey("watched_threshold")
        val COUNT_IMPORTED_AS_WATCHED = booleanPreferencesKey("count_imported_as_watched")
        val SHARED_LINK_ACTION = stringPreferencesKey("shared_link_action")
        val DISABLE_SHORTS_PLAYER = booleanPreferencesKey("disable_shorts_player")
        val SHOW_SHORTS_PLAYER_PROMPT = booleanPreferencesKey("show_shorts_player_prompt")
        val SHARE_WITHOUT_TEXT = booleanPreferencesKey("share_without_text")
        val REMOVE_WATCHED_FROM_WATCH_LATER = booleanPreferencesKey("remove_watched_from_watch_later")

        val SHORTS_PIP_ENABLED = booleanPreferencesKey("shorts_pip_enabled")

        // Shorts background playback
        val SHORTS_BACKGROUND_PLAY = booleanPreferencesKey("shorts_background_play")

        // Shorts playback mode: "loop" (default), "auto_next", or "auto_interval"
        val SHORTS_PLAYBACK_MODE = stringPreferencesKey("shorts_playback_mode")
        val SHORTS_AUTO_SCROLL_SECONDS = intPreferencesKey("shorts_auto_scroll_seconds")
        val SHORTS_QUEUE_CONTINUE_INTO_FEED = booleanPreferencesKey("shorts_queue_continue_into_feed")

        // App icon — stores the component suffix of the currently selected launcher icon
        val PLAYLIST_SORT_ORDER = stringPreferencesKey("playlist_sort_order")
        val PLAYLIST_SORT_ORDERS = stringSetPreferencesKey("playlist_sort_orders")

        // Video title display — max lines in the player info section (0 = no limit)
        val VIDEO_TITLE_MAX_LINES = intPreferencesKey("video_title_max_lines")
        val VIDEO_HASHTAGS_ABOVE_TITLE = booleanPreferencesKey("video_hashtags_above_title")
        val WATCH_ACTION_ORDER = stringPreferencesKey("watch_action_order")
        val HIDDEN_WATCH_ACTIONS = stringSetPreferencesKey("hidden_watch_actions")
        val COMBINE_SHARE_ACTIONS = booleanPreferencesKey("combine_share_actions")
        val WATCH_ACTIONS_ICON_ONLY = booleanPreferencesKey("watch_actions_icon_only")

        // Screen-level view mode toggles
        val SEARCH_IS_GRID_MODE = booleanPreferencesKey("search_is_grid_mode")
        val CHANNEL_IS_GRID_VIEW = booleanPreferencesKey("channel_is_grid_view")
        val CATEGORIES_IS_LIST_VIEW = booleanPreferencesKey("categories_is_list_view")
        val EXPLORE_START_CATEGORY = stringPreferencesKey("explore_start_category")
        val EXPLORE_LAST_CATEGORY = stringPreferencesKey("explore_last_category")

        // Video card inline like/dislike action buttons
        val VIDEO_CARD_ACTIONS_ENABLED = booleanPreferencesKey("video_card_actions_enabled")

        // Video card mark-as-watched quick actions
        val VIDEO_CARD_MARK_WATCHED_ENABLED = booleanPreferencesKey("video_card_mark_watched_enabled")

        // Show app logo icon in home screen top bar
        val SHOW_APP_LOGO_ICON = booleanPreferencesKey("show_app_logo_icon")
        val SHOW_PROFILE_IN_TOP_BAR = booleanPreferencesKey("show_profile_in_top_bar")
        val SETTINGS_IN_PROFILE_MENU = booleanPreferencesKey("settings_in_profile_menu")
        val SHOW_NOTIFICATIONS_IN_TOP_BAR = booleanPreferencesKey("show_notifications_in_top_bar")

        // Player comments preview
        val COMMENTS_ENABLED = booleanPreferencesKey("comments_enabled")
        val LIVE_CHAT_ENABLED = booleanPreferencesKey("live_chat_enabled")
        val LIVE_CHAT_IN_BACKGROUND = booleanPreferencesKey("live_chat_in_background")
        val COMMENTS_PREVIEW_ENABLED = booleanPreferencesKey("comments_preview_enabled")
        val COMMENT_PROFILE_TAP = stringPreferencesKey("comment_profile_tap")
        val COMMENT_GIFS_ENABLED = booleanPreferencesKey("comment_gifs_enabled")
        val TIMED_COMMENTS_FOLLOW = booleanPreferencesKey("timed_comments_follow")

        val SUBSCRIPTION_SHOW_VIDEOS = booleanPreferencesKey("subscription_show_videos")
        val SUBSCRIPTION_SHOW_SHORTS = booleanPreferencesKey("subscription_show_shorts")
        val SUBSCRIPTION_SHOW_LIVE = booleanPreferencesKey("subscription_show_live")
        val SUBSCRIPTION_SHOW_UPCOMING = booleanPreferencesKey("subscription_show_upcoming")
        val SUBSCRIPTION_SHORTS_EXCLUDED_CHANNELS = stringSetPreferencesKey("subscription_shorts_excluded_channels")
        val NOTIF_MUTED_SHORTS_CHANNELS = stringSetPreferencesKey("notif_muted_shorts_channels")
        val NOTIF_MUTED_LIVE_CHANNELS = stringSetPreferencesKey("notif_muted_live_channels")
        val AUTO_DOWNLOAD_CHANNELS = stringSetPreferencesKey("auto_download_channels")
        val CHANNEL_AUTO_DOWNLOAD_PENDING = stringSetPreferencesKey("channel_auto_download_pending")
        val UPCOMING_VIDEO_REMINDER_IDS = stringSetPreferencesKey("upcoming_video_reminder_ids")
        val UPCOMING_VIDEO_REMINDERS = stringPreferencesKey("upcoming_video_reminders")
        val NOTIF_WAITING_VIDEOS = stringPreferencesKey("notif_waiting_videos")

        // Newest-first, newline-delimited so the list can be trimmed to a bounded size.
        val HIDE_UNPLAYABLE_SUBSCRIPTIONS = booleanPreferencesKey("hide_unplayable_subscriptions")
        val HIDE_MEMBERS_ONLY = booleanPreferencesKey("hide_members_only")

        // Deep Flow (Incognito / No-Engine) mode
        val DEEP_FLOW_ACTIVE = booleanPreferencesKey("deep_flow_active")
        val DEEP_FLOW_ACTIVATED_AT = longPreferencesKey("deep_flow_activated_at")
        val DEEP_FLOW_EXPIRE_HOURS = intPreferencesKey("deep_flow_expire_hours")
        val DEEP_FLOW_SAVE_HISTORY = booleanPreferencesKey("deep_flow_save_history")
        val DEEP_FLOW_SCROBBLE = booleanPreferencesKey("deep_flow_scrobble")
        val DEEP_FLOW_ON_SEARCH = booleanPreferencesKey("deep_flow_on_search")

        // Home subscription feed rotation cursor
        val HOME_SUBS_ROTATION_CURSOR = intPreferencesKey("home_subs_rotation_cursor")

        // Return YouTube Dislikes
        val RYTD_ENABLED = booleanPreferencesKey("rytd_enabled")

        // Shorts playback speed: remembered across sessions
        val SHORTS_PLAYBACK_SPEED = floatPreferencesKey("shorts_playback_speed")

        // Date & time display
        val DATE_DISPLAY_MODE = stringPreferencesKey("date_display_mode")
        val DATE_FORMAT_STYLE = stringPreferencesKey("date_format_style")
        val DATE_MODE_LISTS = stringPreferencesKey("date_mode_lists")
        val DATE_MODE_WATCH = stringPreferencesKey("date_mode_watch")
        val DATE_MODE_DESCRIPTION = stringPreferencesKey("date_mode_description")
    }

    /** Keys kept in the device store and shared by every profile; see DevicePreferencesStore.kt. */
    private object DeviceKeys {
        private val names = mutableSetOf<String>()

        private fun <T> device(key: Preferences.Key<T>): Preferences.Key<T> = key.also { names += it.name }

        val DEFAULT_QUALITY_WIFI = device(stringPreferencesKey("default_quality_wifi"))
        val RECENT_SHARE_TARGETS = device(stringPreferencesKey("recent_share_targets"))
        val LINKED_AUTO_SYNC = device(booleanPreferencesKey("linked_auto_sync"))
        val LINKED_LEFT_OUT = device(stringSetPreferencesKey("linked_left_out"))
        val LINKED_TAKEN_BACK = device(stringSetPreferencesKey("linked_taken_back"))
        val DEFAULT_QUALITY_CELLULAR = device(stringPreferencesKey("default_quality_cellular"))
        val LIMIT_FRAME_RATE_30 = device(booleanPreferencesKey("limit_frame_rate_30"))
        val METERED_WIFI_AS_MOBILE = device(booleanPreferencesKey("metered_wifi_as_mobile"))
        val REMEMBER_VIDEO_QUALITY = device(booleanPreferencesKey("remember_video_quality"))
        val LOWER_QUALITY_WHEN_SMALL = device(booleanPreferencesKey("lower_quality_when_small"))
        val DEFAULT_VIDEO_CODEC = device(stringPreferencesKey("default_video_codec"))
        val SOFTWARE_AV1 = device(booleanPreferencesKey("software_av1"))
        val STREAM_CLIENT = device(stringPreferencesKey("stream_client"))
        val VIDEO_INSTANCE_URL = device(stringPreferencesKey("video_instance_url"))
        val VIDEO_INSTANCE_KIND = device(stringPreferencesKey("video_instance_kind"))
        val VIDEO_INSTANCE_USE = device(stringPreferencesKey("video_instance_use"))
        val FALLBACK_VIDEO_CODEC = device(stringPreferencesKey("fallback_video_codec"))
        val TILT_FULLSCREEN_ROTATION_LOCKED = device(booleanPreferencesKey("tilt_fullscreen_rotation_locked"))
        val SIDE_PANE_COMMENTS = device(booleanPreferencesKey("side_pane_comments"))
        val SPHERICAL_MOTION_ENABLED = device(booleanPreferencesKey("spherical_motion_enabled"))
        val SPHERICAL_DRAG_SPEED = device(floatPreferencesKey("spherical_drag_speed"))
        val RESUME_FROM_HEADPHONES = device(booleanPreferencesKey("resume_from_headphones"))
        val SHOW_CONTROLS_WHILE_LOADING = device(booleanPreferencesKey("show_controls_while_loading"))
        val TRENDING_REGION = device(stringPreferencesKey("trending_region"))
        val APP_LANGUAGE = device(stringPreferencesKey("app_language"))
        val CONTENT_LANGUAGE = device(stringPreferencesKey("content_language"))
        val MUSIC_AUDIO_OFFLOAD_ENABLED = device(booleanPreferencesKey("music_audio_offload_enabled"))

        // Buffer settings
        val MIN_BUFFER_MS = device(intPreferencesKey("min_buffer_ms"))
        val MAX_BUFFER_MS = device(intPreferencesKey("max_buffer_ms"))
        val BUFFER_FOR_PLAYBACK_MS = device(intPreferencesKey("buffer_for_playback_ms"))
        val BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS = device(intPreferencesKey("buffer_for_playback_after_rebuffer_ms"))

        // Buffer profiles
        val BUFFER_PROFILE = device(stringPreferencesKey("buffer_profile"))
        val DISK_READ_AHEAD_MINUTES = device(intPreferencesKey("disk_read_ahead_minutes"))
        val DISK_READ_AHEAD_UNMETERED_ONLY = device(booleanPreferencesKey("disk_read_ahead_unmetered_only"))
        val BANDWIDTH_SEEDS = device(stringPreferencesKey("bandwidth_seeds"))

        // Download settings
        val DOWNLOAD_THREADS = device(intPreferencesKey("download_threads"))
        val CONCURRENT_DOWNLOADS = device(intPreferencesKey("concurrent_downloads"))
        val DOWNLOAD_OVER_WIFI_ONLY = device(booleanPreferencesKey("download_over_wifi_only"))
        val DEFAULT_DOWNLOAD_QUALITY = device(stringPreferencesKey("default_download_quality"))
        val DEFAULT_DOWNLOAD_CODEC = device(stringPreferencesKey("default_download_codec"))
        val MUSIC_DOWNLOAD_QUALITY = device(stringPreferencesKey("music_download_quality"))
        val VIDEO_DOWNLOAD_AUDIO_QUALITY = device(stringPreferencesKey("video_download_audio_quality"))
        val DOWNLOAD_RETAG_RESULT = device(stringPreferencesKey("download_retag_result"))
        val DOWNLOAD_LOCATION = device(stringPreferencesKey("download_location"))
        val MUSIC_DOWNLOAD_LOCATION = device(stringPreferencesKey("music_download_location"))
        val DOWNLOAD_LOCATION_TREE = device(stringPreferencesKey("download_location_tree"))
        val MUSIC_DOWNLOAD_LOCATION_TREE = device(stringPreferencesKey("music_download_location_tree"))

        // Download dialog style + remembered last-used download options (compact dialog)
        val DOWNLOAD_DIALOG_STYLE = device(stringPreferencesKey("download_dialog_style"))
        val DOWNLOAD_ASK_EVERY_TIME = device(booleanPreferencesKey("download_ask_every_time"))
        val DOWNLOADS_STORAGE_CARD = device(booleanPreferencesKey("downloads_storage_card"))
        val DOWNLOADS_CONFIRM_DELETE = device(booleanPreferencesKey("downloads_confirm_delete"))
        val LAST_DOWNLOAD_TYPE = device(stringPreferencesKey("last_download_type"))
        val LAST_DOWNLOAD_HEIGHT = device(intPreferencesKey("last_download_height"))
        val LAST_DOWNLOAD_CODEC = device(stringPreferencesKey("last_download_codec"))
        val LAST_DOWNLOAD_AUDIO_LABEL = device(stringPreferencesKey("last_download_audio_label"))
        val LAST_DOWNLOAD_SUBTITLE_LANGUAGE = device(stringPreferencesKey("last_download_subtitle_language"))
        val LAST_BATCH_DOWNLOAD_QUALITY = device(stringPreferencesKey("last_batch_download_quality"))
        val DOWNLOAD_SUBTITLE_FILE = device(booleanPreferencesKey("download_subtitle_file"))
        val AUTO_DOWNLOAD_OPENED_VIDEOS = device(stringPreferencesKey("auto_download_opened_videos"))
        val PROXY_ENABLED = device(booleanPreferencesKey("proxy_enabled"))
        val PROXY_TYPE = device(stringPreferencesKey("proxy_type"))
        val PROXY_HOST = device(stringPreferencesKey("proxy_host"))
        val PROXY_PORT = device(intPreferencesKey("proxy_port"))
        val PROXY_USERNAME = device(stringPreferencesKey("proxy_username"))
        val PROXY_PASSWORD = device(stringPreferencesKey("proxy_password"))
        val PROXY_BYPASS_ON_VPN = device(booleanPreferencesKey("proxy_bypass_on_vpn"))
        val SURFACE_READY_TIMEOUT_MS = device(longPreferencesKey("surface_ready_timeout_ms"))

        // Audio track preference
        val MUSIC_AUDIO_QUALITY = device(stringPreferencesKey("music_audio_quality"))
        val VIDEO_AUDIO_QUALITY = device(stringPreferencesKey("video_audio_quality"))

        // Shorts quality preferences
        val SHORTS_QUALITY_WIFI = device(stringPreferencesKey("shorts_quality_wifi"))
        val SHORTS_QUALITY_CELLULAR = device(stringPreferencesKey("shorts_quality_cellular"))
        val THUMBNAIL_QUALITY_WIFI = device(stringPreferencesKey("thumbnail_quality_wifi"))
        val THUMBNAIL_QUALITY_CELLULAR = device(stringPreferencesKey("thumbnail_quality_cellular"))

        // UI preferences
        val PLAYER_HAPTICS_ENABLED = device(booleanPreferencesKey("player_haptics_enabled"))
        val HAPTICS_IGNORE_SYSTEM = device(booleanPreferencesKey("haptics_ignore_system"))
        val ANIMATIONS_IGNORE_SYSTEM = device(booleanPreferencesKey("animations_ignore_system"))
        val SWIPE_GESTURES_ENABLED = device(booleanPreferencesKey("swipe_gestures_enabled"))
        val BRIGHTNESS_SWIPE_GESTURES_ENABLED = device(booleanPreferencesKey("brightness_swipe_gestures_enabled"))
        val REMEMBER_BRIGHTNESS_ENABLED = device(booleanPreferencesKey("remember_brightness_enabled"))
        val REMEMBERED_BRIGHTNESS_LEVEL = device(floatPreferencesKey("remembered_brightness_level"))
        val VOLUME_SWIPE_GESTURES_ENABLED = device(booleanPreferencesKey("volume_swipe_gestures_enabled"))
        val SEEK_SWIPE_GESTURES_ENABLED = device(booleanPreferencesKey("seek_swipe_gestures_enabled"))
        val SEEK_BAR_DRAG = device(stringPreferencesKey("seek_bar_drag"))
        val MORE_VIDEOS_SWIPE_ENABLED = device(booleanPreferencesKey("more_videos_swipe_enabled"))
        val CHAPTER_SKIP_GESTURE_ENABLED = device(booleanPreferencesKey("chapter_skip_gesture_enabled"))
        val DOUBLE_TAP_SEEK_SECONDS = device(intPreferencesKey("double_tap_seek_seconds"))
        val DOUBLE_TAP_SEEK_ZONE = device(stringPreferencesKey("double_tap_seek_zone"))
        val WAIT_FOR_DOUBLE_TAP = device(booleanPreferencesKey("wait_for_double_tap"))
        val CONTROLS_SHOW_DELAY_MS = device(intPreferencesKey("controls_show_delay_ms"))
        val SEEK_INDICATOR_STYLE = device(stringPreferencesKey("seek_indicator_style"))

        // Notification preferences
        val NOTIF_DOWNLOADS_ENABLED = device(booleanPreferencesKey("notif_downloads_enabled"))
        val NOTIF_UPDATES_ENABLED = device(booleanPreferencesKey("notif_updates_enabled"))
        val PIP_SEEK_BUTTONS = device(booleanPreferencesKey("pip_seek_buttons"))
        val NOTIF_SEEK_BUTTONS = device(booleanPreferencesKey("notif_seek_buttons"))
        val NOTIF_VIDEO_BUTTONS = device(stringPreferencesKey("notif_video_buttons"))
        val NOTIF_MUSIC_BUTTONS = device(stringPreferencesKey("notif_music_buttons"))
        val UPDATE_PAGE_ON_LAUNCH = device(booleanPreferencesKey("update_page_on_launch"))

        // Overlay Controls preferences
        val OVERLAY_CAST_ENABLED = device(booleanPreferencesKey("overlay_cast_enabled"))
        val OVERLAY_AUDIO_ONLY_ENABLED = device(booleanPreferencesKey("overlay_audio_only_enabled"))
        val OVERLAY_CC_ENABLED = device(booleanPreferencesKey("overlay_cc_enabled"))
        val OVERLAY_PIP_ENABLED = device(booleanPreferencesKey("overlay_pip_enabled"))
        val OVERLAY_AUTOPLAY_ENABLED = device(booleanPreferencesKey("overlay_autoplay_enabled"))
        val OVERLAY_SLEEPTIMER_ENABLED = device(booleanPreferencesKey("overlay_sleeptimer_enabled"))
        val OVERLAY_SAVE_FRAME_ENABLED = device(booleanPreferencesKey("overlay_save_frame_enabled"))
        val OVERLAY_LOCK_MODE_ENABLED = device(booleanPreferencesKey("overlay_lock_mode_enabled"))
        val OVERLAY_SPEED_INDICATOR_ENABLED = device(booleanPreferencesKey("overlay_speed_indicator_enabled"))
        val OVERLAY_COMMENTS_ENABLED = device(booleanPreferencesKey("overlay_comments_enabled"))
        val OVERLAY_FULLSCREEN_ACTIONS_ENABLED = device(booleanPreferencesKey("overlay_fullscreen_actions_enabled"))
        val OVERLAY_SPONSORBLOCK_ENABLED = device(booleanPreferencesKey("overlay_sponsorblock_enabled"))
        val OVERLAY_NEXT_PREV_ENABLED = device(booleanPreferencesKey("overlay_next_prev_enabled"))

        // Fullscreen Player
        val PORTRAIT_SEEKBAR_PADDING_MODE = device(stringPreferencesKey("portrait_seekbar_padding_mode"))
        val PORTRAIT_SEEKBAR_CUSTOM_PADDING_DP = device(intPreferencesKey("portrait_seekbar_custom_padding_dp"))
        val PORTRAIT_IDLE_PROGRESS_BAR = device(stringPreferencesKey("portrait_idle_progress_bar"))
        val FULLSCREEN_SEEKBAR_PADDING_MODE = device(stringPreferencesKey("fullscreen_seekbar_padding_mode"))
        val FULLSCREEN_SEEKBAR_CUSTOM_PADDING_DP = device(intPreferencesKey("fullscreen_seekbar_custom_padding_dp"))
        val FULLSCREEN_SIDE_PANEL_WIDTH = device(stringPreferencesKey("fullscreen_side_panel_width"))

        // The switch before the picture size choice (#2990), read while no choice was made since.
        val FULLSCREEN_ZOOM_TO_FILL = device(booleanPreferencesKey("fullscreen_zoom_to_fill"))
        val FULLSCREEN_PICTURE_SIZE = device(stringPreferencesKey("fullscreen_picture_size"))
        val FULLSCREEN_LAST_PICTURE_SIZE = device(stringPreferencesKey("fullscreen_last_picture_size"))
        val PLAYER_SCROLL_AWAY_ENABLED = device(booleanPreferencesKey("player_scroll_away_enabled"))
        val FRAME_STEP_BUTTONS_ENABLED = device(booleanPreferencesKey("frame_step_buttons_enabled"))

        // Mini Player Customizations
        val MINI_BAR_SWIPE_LEFT_ACTION = device(stringPreferencesKey("mini_bar_swipe_left_action"))
        val MINI_BAR_SWIPE_RIGHT_ACTION = device(stringPreferencesKey("mini_bar_swipe_right_action"))
        val QUEUE_SWIPE_LEFT_ACTION = device(stringPreferencesKey("queue_swipe_left_action"))
        val QUEUE_SWIPE_RIGHT_ACTION = device(stringPreferencesKey("queue_swipe_right_action"))
        val PLAYLIST_SWIPE_LEFT_ACTION = device(stringPreferencesKey("playlist_swipe_left_action"))
        val PLAYLIST_SWIPE_RIGHT_ACTION = device(stringPreferencesKey("playlist_swipe_right_action"))

        // Audio focus during calls
        val PLAY_DURING_CALLS = device(booleanPreferencesKey("play_during_calls"))

        // Donation / support prompt
        val DONATION_FIRST_LAUNCH_TIME = device(longPreferencesKey("donation_first_launch_time"))
        val DONATION_PROMPT_LAST_SHOWN = device(longPreferencesKey("donation_prompt_last_shown"))
        val DONATION_PROMPT_DISABLED = device(booleanPreferencesKey("donation_prompt_disabled"))

        // Remember playback speed
        val PAUSE_MUSIC_WHEN_MUTED = device(booleanPreferencesKey("pause_music_when_muted"))
        val PAUSE_VIDEO_WHEN_MUTED = device(booleanPreferencesKey("pause_video_when_muted"))
        val RESUME_REWIND_SECONDS = device(intPreferencesKey("resume_rewind_seconds"))
        val RESUME_REWIND_MIN_PAUSE_SECONDS = device(intPreferencesKey("resume_rewind_min_pause_seconds"))
        val MUSIC_SIDE_SWIPES = device(booleanPreferencesKey("music_side_swipes"))
        val MUSIC_SPEED_SWIPE = device(booleanPreferencesKey("music_speed_swipe"))
        val MUSIC_VOLUME_SWIPE = device(booleanPreferencesKey("music_volume_swipe"))
        val LOCK_SCREEN_PLAYER = device(booleanPreferencesKey("lock_screen_player"))
        val APP_LOCK_ENABLED = device(booleanPreferencesKey("app_lock_enabled"))
        val APP_LOCK_DELAY_MINUTES = device(intPreferencesKey("app_lock_delay_minutes"))
        val APP_LOCK_HIDE_IN_RECENTS = device(booleanPreferencesKey("app_lock_hide_in_recents"))
        val ANIMATED_ARTWORK_WIFI_ONLY = device(booleanPreferencesKey("animated_artwork_wifi_only"))
        val ANIMATED_ARTWORK_QUALITY = device(stringPreferencesKey("animated_artwork_quality"))
        val MUSIC_VIDEO_QUALITY = device(stringPreferencesKey("music_video_quality"))
        val SHORTS_CAPTIONS = device(stringPreferencesKey("shorts_captions"))
        val COMMENT_GIFS_WIFI_ONLY = device(booleanPreferencesKey("comment_gifs_wifi_only"))
        val AUTO_DOWNLOAD_LIKED_MUSIC = device(booleanPreferencesKey("auto_download_liked_music"))
        val AUTO_DOWNLOAD_PLAYLIST_ADDITIONS = device(booleanPreferencesKey("auto_download_playlist_additions"))
        val CHANNEL_AUTO_DOWNLOAD_ENABLED = device(booleanPreferencesKey("channel_auto_download_enabled"))
        val CHANNEL_AUTO_DOWNLOAD_QUALITY = device(stringPreferencesKey("channel_auto_download_quality"))
        val CHANNEL_AUTO_DOWNLOAD_SHORTS = device(booleanPreferencesKey("channel_auto_download_shorts"))
        val CHANNEL_AUTO_DOWNLOAD_WIFI_ONLY = device(booleanPreferencesKey("channel_auto_download_wifi_only"))

        // Custom playback speeds
        val LONG_PRESS_PLAYBACK_SPEED = device(floatPreferencesKey("long_press_playback_speed"))
        val SPEED_SWIPE_SIDE = device(stringPreferencesKey("speed_swipe_side"))
        val AUDIO_BAR_TAP = device(stringPreferencesKey("audio_bar_tap"))
        val SPEED_SWIPE_STEP = device(floatPreferencesKey("speed_swipe_step"))
        val TWO_FINGER_SPEED_SWIPE = device(booleanPreferencesKey("speed_two_finger_swipe"))
        val PINCH_ZOOM_MODE = device(stringPreferencesKey("pinch_zoom_mode"))
        val PLAYER_SHEET_SPEED = device(stringPreferencesKey("player_sheet_speed"))
        val HOLD_SPEED_SLIDE = device(booleanPreferencesKey("hold_speed_slide"))

        // Cache size
        val MEDIA_CACHE_SIZE_MB = device(intPreferencesKey("media_cache_size_mb"))
        val MUSIC_CACHE_SIZE_MB = device(intPreferencesKey("music_cache_size_mb"))
        val ARTWORK_CACHE_SIZE_MB = device(intPreferencesKey("artwork_cache_size_mb"))

        // App icon — stores the component suffix of the currently selected launcher icon
        val APP_ICON_SUFFIX = device(stringPreferencesKey("app_icon_suffix"))

        // Newest-first, newline-delimited so the list can be trimmed to a bounded size.
        val UNPLAYABLE_VIDEO_IDS = device(stringPreferencesKey("unplayable_video_ids"))

        // Newest-first "id<TAB>epochMillis" lines; see FailedPlaybackMarks.kt.
        val FAILED_PLAYBACK_VIDEO_IDS = device(stringPreferencesKey("failed_playback_video_ids"))

        // Auto-backup settings
        val AUTO_BACKUP_FREQUENCY = device(stringPreferencesKey("auto_backup_frequency"))
        val AUTO_BACKUP_FOLDER_URI = device(stringPreferencesKey("auto_backup_folder_uri"))
        val AUTO_BACKUP_TYPE = device(stringPreferencesKey("auto_backup_type"))

        // Volume boost: opt-in, default off
        val ALLOW_VOLUME_BOOST = device(booleanPreferencesKey("allow_volume_boost"))

        // New settings (#1676): when each settings key was first seen, and how long it stays marked
        val SETTINGS_FIRST_SEEN = device(stringPreferencesKey("settings_first_seen"))
        val NEW_SETTINGS_HIGHLIGHT = device(booleanPreferencesKey("new_settings_highlight"))
        val NEW_SETTINGS_HIGHLIGHT_DAYS = device(intPreferencesKey("new_settings_highlight_days"))
        val NEW_SETTINGS_HIGHLIGHT_HOURS = device(intPreferencesKey("new_settings_highlight_hours"))

        // AI channel list source: device-wide, like the list file it decides
        val AI_LIST_SOURCE_URL = device(stringPreferencesKey("ai_list_source_url"))
        val AI_LIST_SOURCE_KEY = device(stringPreferencesKey("ai_list_source_key"))

        // Translate (#892): the viewer's own server, device-wide like the AiSList source
        val TRANSLATION_USE_SERVER = device(booleanPreferencesKey("translation_use_server"))
        val TRANSLATION_SERVER_TYPE = device(stringPreferencesKey("translation_server_type"))
        val TRANSLATION_SERVER_URL = device(stringPreferencesKey("translation_server_url"))
        val TRANSLATION_API_KEY = device(stringPreferencesKey("translation_api_key"))
        val TRANSLATION_TARGET = device(stringPreferencesKey("translation_target"))

        val NAMES: Set<String> = names
    }

    companion object {
        /** Names of the keys that moved to the device store, for the one-time copy. */
        internal val DEVICE_KEY_NAMES: Set<String> get() = DeviceKeys.NAMES

        /** On unless the viewer switched it off in Diagnostics. */
        internal fun readsWatchedTitles(preferences: Preferences): Boolean = preferences[Keys.HOME_TITLE_PHRASES] ?: true

        internal fun watchActionDefaultsMigration() = WatchActionDefaultsMigration(Keys.ONBOARDING_DONE, Keys.WATCH_ACTION_ORDER)
    }

    // Grid item size preference
    val gridItemSize: Flow<String> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.GRID_ITEM_SIZE] ?: "BIG"
            }

    suspend fun setGridItemSize(size: String) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.GRID_ITEM_SIZE] = size
        }
    }

    // ── Volume boost (#491): opt-in, default OFF ──
    val allowVolumeBoost: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.ALLOW_VOLUME_BOOST] ?: false
            }

    suspend fun setAllowVolumeBoost(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.ALLOW_VOLUME_BOOST] = enabled
        }
    }

    /**
     * Settings key to when it was first seen on this device, in epoch milliseconds (an epoch day from
     * builds before #2664); null before Settings first opened.
     */
    val settingsFirstSeen: Flow<Map<String, Long>?> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.SETTINGS_FIRST_SEEN]?.let(::decodeFirstSeen) }
            .distinctUntilChanged()

    /** Rewrites the first-seen map with [update], which gets null the first time. */
    suspend fun updateSettingsFirstSeen(update: (Map<String, Long>?) -> Map<String, Long>) {
        context.devicePreferencesDataStore.edit { preferences ->
            val current = preferences[DeviceKeys.SETTINGS_FIRST_SEEN]?.let(::decodeFirstSeen)
            val next = update(current)
            if (next != current) preferences[DeviceKeys.SETTINGS_FIRST_SEEN] = Json.encodeToString(FirstSeenSerializer, next)
        }
    }

    /** Whether settings added in an update get a dot; off unless the user turns it on. */
    val newSettingsHighlight: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.NEW_SETTINGS_HIGHLIGHT] ?: DEFAULT_NEW_SETTINGS_HIGHLIGHT }
            .distinctUntilChanged()

    suspend fun setNewSettingsHighlight(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.NEW_SETTINGS_HIGHLIGHT] = enabled
        }
    }

    /** How many hours a new setting keeps its dot while [newSettingsHighlight] is on; older builds stored days. */
    val newSettingsHighlightHours: Flow<Int> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.NEW_SETTINGS_HIGHLIGHT_HOURS]
                    ?: preferences[DeviceKeys.NEW_SETTINGS_HIGHLIGHT_DAYS]?.let { it * HOURS_PER_DAY }
                    ?: DEFAULT_NEW_SETTINGS_HIGHLIGHT_HOURS
            }.distinctUntilChanged()

    suspend fun setNewSettingsHighlightHours(hours: Int) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.NEW_SETTINGS_HIGHLIGHT_HOURS] = hours
            preferences.remove(DeviceKeys.NEW_SETTINGS_HIGHLIGHT_DAYS)
        }
    }

    private fun decodeFirstSeen(raw: String): Map<String, Long>? =
        runCatching { Json.decodeFromString(FirstSeenSerializer, raw) }.getOrNull()

    // ── Shorts playback speed (#496): remembered across sessions ──
    val shortsPlaybackSpeed: Flow<Float> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.SHORTS_PLAYBACK_SPEED] ?: 1.0f
            }

    suspend fun setShortsPlaybackSpeed(speed: Float) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SHORTS_PLAYBACK_SPEED] = speed
        }
    }

    // ── Date & time display──
    val dateDisplayMode: Flow<DateDisplayMode> =
        context.playerPreferencesDataStore.data
            .map { preferences -> DateDisplayMode.fromString(preferences[Keys.DATE_DISPLAY_MODE]) }

    suspend fun setDateDisplayMode(mode: DateDisplayMode) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.DATE_DISPLAY_MODE] = mode.name
        }
    }

    val dateFormatStyle: Flow<DateFormatStyle> =
        context.playerPreferencesDataStore.data
            .map { preferences -> DateFormatStyle.fromString(preferences[Keys.DATE_FORMAT_STYLE]) }

    suspend fun setDateFormatStyle(style: DateFormatStyle) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.DATE_FORMAT_STYLE] = style.name
        }
    }

    val dateModeLists: Flow<DateContextMode> =
        context.playerPreferencesDataStore.data
            .map { DateContextMode.fromString(it[Keys.DATE_MODE_LISTS]) }
    val dateModeWatch: Flow<DateContextMode> =
        context.playerPreferencesDataStore.data
            .map { DateContextMode.fromString(it[Keys.DATE_MODE_WATCH]) }
    val dateModeDescription: Flow<DateContextMode> =
        context.playerPreferencesDataStore.data
            .map { DateContextMode.fromString(it[Keys.DATE_MODE_DESCRIPTION]) }

    suspend fun setDateModeLists(mode: DateContextMode) {
        context.playerPreferencesDataStore.edit { it[Keys.DATE_MODE_LISTS] = mode.name }
    }

    suspend fun setDateModeWatch(mode: DateContextMode) {
        context.playerPreferencesDataStore.edit { it[Keys.DATE_MODE_WATCH] = mode.name }
    }

    suspend fun setDateModeDescription(mode: DateContextMode) {
        context.playerPreferencesDataStore.edit { it[Keys.DATE_MODE_DESCRIPTION] = mode.name }
    }

    // Swipe gestures (brightness/volume) enabled preference
    val swipeGesturesEnabled: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.SWIPE_GESTURES_ENABLED] ?: true
            }

    val brightnessSwipeGesturesEnabled: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.BRIGHTNESS_SWIPE_GESTURES_ENABLED]
                    ?: preferences[DeviceKeys.SWIPE_GESTURES_ENABLED]
                    ?: true
            }

    val rememberBrightnessEnabled: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.REMEMBER_BRIGHTNESS_ENABLED] ?: false
            }

    val rememberedBrightnessLevel: Flow<Float> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.REMEMBERED_BRIGHTNESS_LEVEL] ?: -1f
            }

    val volumeSwipeGesturesEnabled: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.VOLUME_SWIPE_GESTURES_ENABLED]
                    ?: preferences[DeviceKeys.SWIPE_GESTURES_ENABLED]
                    ?: true
            }

    val seekSwipeGesturesEnabled: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.SEEK_SWIPE_GESTURES_ENABLED]
                    ?: preferences[DeviceKeys.SWIPE_GESTURES_ENABLED]
                    ?: true
            }

    suspend fun setSwipeGesturesEnabled(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.SWIPE_GESTURES_ENABLED] = enabled
        }
    }

    suspend fun setBrightnessSwipeGesturesEnabled(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.BRIGHTNESS_SWIPE_GESTURES_ENABLED] = enabled
        }
    }

    suspend fun setRememberBrightnessEnabled(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.REMEMBER_BRIGHTNESS_ENABLED] = enabled
        }
    }

    suspend fun setRememberedBrightnessLevel(level: Float) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.REMEMBERED_BRIGHTNESS_LEVEL] = if (level < 0f) -1f else level.coerceIn(0f, 1f)
        }
    }

    suspend fun setVolumeSwipeGesturesEnabled(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.VOLUME_SWIPE_GESTURES_ENABLED] = enabled
        }
    }

    suspend fun setSeekSwipeGesturesEnabled(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.SEEK_SWIPE_GESTURES_ENABLED] = enabled
        }
    }

    val moreVideosSwipeEnabled: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.MORE_VIDEOS_SWIPE_ENABLED] ?: true }

    suspend fun setMoreVideosSwipeEnabled(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.MORE_VIDEOS_SWIPE_ENABLED] = enabled
        }
    }

    val chapterSkipGestureEnabled: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.CHAPTER_SKIP_GESTURE_ENABLED] ?: true }

    suspend fun setChapterSkipGestureEnabled(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.CHAPTER_SKIP_GESTURE_ENABLED] = enabled
        }
    }

    // SponsorBlock per-category action preferences
    fun sbActionForCategory(category: String): Flow<SponsorBlockAction> {
        val key =
            when (category) {
                "sponsor" -> Keys.SB_ACTION_SPONSOR
                "intro" -> Keys.SB_ACTION_INTRO
                "outro" -> Keys.SB_ACTION_OUTRO
                "selfpromo" -> Keys.SB_ACTION_SELFPROMO
                "interaction" -> Keys.SB_ACTION_INTERACTION
                "music_offtopic" -> Keys.SB_ACTION_MUSIC_OFFTOPIC
                "filler" -> Keys.SB_ACTION_FILLER
                "preview" -> Keys.SB_ACTION_PREVIEW
                "exclusive_access" -> Keys.SB_ACTION_EXCLUSIVE_ACCESS
                "hook" -> Keys.SB_ACTION_HOOK
                "poi_highlight" -> Keys.SB_ACTION_HIGHLIGHT
                else -> Keys.SB_ACTION_SPONSOR
            }
        return context.playerPreferencesDataStore.data.map { preferences ->
            preferences[key]?.let(SponsorBlockAction::fromString) ?: SponsorBlockCategories.defaultAction(category)
        }
    }

    suspend fun setSbActionForCategory(
        category: String,
        action: SponsorBlockAction,
    ) {
        val key =
            when (category) {
                "sponsor" -> Keys.SB_ACTION_SPONSOR
                "intro" -> Keys.SB_ACTION_INTRO
                "outro" -> Keys.SB_ACTION_OUTRO
                "selfpromo" -> Keys.SB_ACTION_SELFPROMO
                "interaction" -> Keys.SB_ACTION_INTERACTION
                "music_offtopic" -> Keys.SB_ACTION_MUSIC_OFFTOPIC
                "filler" -> Keys.SB_ACTION_FILLER
                "preview" -> Keys.SB_ACTION_PREVIEW
                "exclusive_access" -> Keys.SB_ACTION_EXCLUSIVE_ACCESS
                "hook" -> Keys.SB_ACTION_HOOK
                "poi_highlight" -> Keys.SB_ACTION_HIGHLIGHT
                else -> Keys.SB_ACTION_SPONSOR
            }
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[key] = action.name
        }
    }

    // SponsorBlock per-category color preferences (stored as ARGB Int)
    private val sbColorKeys: Map<String, Preferences.Key<Int>> =
        mapOf(
            "sponsor" to Keys.SB_COLOR_SPONSOR,
            "intro" to Keys.SB_COLOR_INTRO,
            "outro" to Keys.SB_COLOR_OUTRO,
            "selfpromo" to Keys.SB_COLOR_SELFPROMO,
            "interaction" to Keys.SB_COLOR_INTERACTION,
            "music_offtopic" to Keys.SB_COLOR_MUSIC_OFFTOPIC,
            "filler" to Keys.SB_COLOR_FILLER,
            "preview" to Keys.SB_COLOR_PREVIEW,
            "exclusive_access" to Keys.SB_COLOR_EXCLUSIVE_ACCESS,
            "hook" to Keys.SB_COLOR_HOOK,
            "poi_highlight" to Keys.SB_COLOR_HIGHLIGHT,
        )

    private fun sbColorKey(category: String): Preferences.Key<Int> = sbColorKeys[category] ?: Keys.SB_COLOR_SPONSOR

    fun sbColorForCategory(category: String): Flow<Int?> {
        val key = sbColorKey(category)
        return context.playerPreferencesDataStore.data.map { prefs -> prefs[key] }
    }

    /**
     * Every user-chosen category colour in a single read. The seek bar paints all categories at
     * once, so collecting [sbColorForCategory] per category there would mean nine separate
     * collectors over the same DataStore.
     */
    private fun Preferences.readSponsorCategoryColors(): Map<String, Int> {
        val colors = mutableMapOf<String, Int>()
        sbColorKeys.forEach { (category, key) -> this[key]?.let { colors[category] = it } }
        return colors
    }

    private val overlayDefaults = PlayerOverlayPreferences()

    private fun toOverlayPreferences(
        profile: Preferences,
        device: Preferences,
    ): PlayerOverlayPreferences {
        val fullscreenPaddingMode =
            device[DeviceKeys.FULLSCREEN_SEEKBAR_PADDING_MODE]
                ?.let { storedMode -> runCatching { SeekbarPaddingMode.valueOf(storedMode) }.getOrNull() }
                ?: SeekbarPaddingMode.DEFAULT

        return PlayerOverlayPreferences(
            castEnabled = device[DeviceKeys.OVERLAY_CAST_ENABLED] ?: overlayDefaults.castEnabled,
            audioOnlyEnabled = device[DeviceKeys.OVERLAY_AUDIO_ONLY_ENABLED] ?: overlayDefaults.audioOnlyEnabled,
            captionsEnabled = device[DeviceKeys.OVERLAY_CC_ENABLED] ?: overlayDefaults.captionsEnabled,
            pipEnabled = device[DeviceKeys.OVERLAY_PIP_ENABLED] ?: overlayDefaults.pipEnabled,
            autoplayEnabled = device[DeviceKeys.OVERLAY_AUTOPLAY_ENABLED] ?: overlayDefaults.autoplayEnabled,
            sleepTimerEnabled = device[DeviceKeys.OVERLAY_SLEEPTIMER_ENABLED] ?: overlayDefaults.sleepTimerEnabled,
            saveFrameEnabled = device[DeviceKeys.OVERLAY_SAVE_FRAME_ENABLED] ?: overlayDefaults.saveFrameEnabled,
            speedIndicatorEnabled =
                device[DeviceKeys.OVERLAY_SPEED_INDICATOR_ENABLED] ?: overlayDefaults.speedIndicatorEnabled,
            commentsEnabled = device[DeviceKeys.OVERLAY_COMMENTS_ENABLED] ?: overlayDefaults.commentsEnabled,
            fullscreenActionsEnabled =
                device[DeviceKeys.OVERLAY_FULLSCREEN_ACTIONS_ENABLED] ?: overlayDefaults.fullscreenActionsEnabled,
            sponsorBlockEnabled = device[DeviceKeys.OVERLAY_SPONSORBLOCK_ENABLED] ?: overlayDefaults.sponsorBlockEnabled,
            nextPrevButtonsEnabled = device[DeviceKeys.OVERLAY_NEXT_PREV_ENABLED] ?: overlayDefaults.nextPrevButtonsEnabled,
            showControlsWhileLoading =
                device[DeviceKeys.SHOW_CONTROLS_WHILE_LOADING] ?: overlayDefaults.showControlsWhileLoading,
            fullscreenSeekbarHorizontalPaddingDp =
                resolveSeekbarHorizontalPaddingDp(
                    mode = fullscreenPaddingMode,
                    customPaddingDp =
                        (device[DeviceKeys.FULLSCREEN_SEEKBAR_CUSTOM_PADDING_DP] ?: DEFAULT_FULLSCREEN_SEEKBAR_PADDING_DP)
                            .coerceIn(0, MAX_FULLSCREEN_SEEKBAR_PADDING_DP),
                    defaultPaddingDp = DEFAULT_FULLSCREEN_SEEKBAR_PADDING_DP,
                    maxPaddingDp = MAX_FULLSCREEN_SEEKBAR_PADDING_DP,
                ),
            portraitSeekbarHorizontalPaddingDp =
                resolveSeekbarHorizontalPaddingDp(
                    mode = resolvePortraitSeekbarPaddingMode(device[DeviceKeys.PORTRAIT_SEEKBAR_PADDING_MODE]),
                    customPaddingDp =
                        (device[DeviceKeys.PORTRAIT_SEEKBAR_CUSTOM_PADDING_DP] ?: DEFAULT_PORTRAIT_SEEKBAR_PADDING_DP)
                            .coerceIn(0, MAX_PORTRAIT_SEEKBAR_PADDING_DP),
                    defaultPaddingDp = DEFAULT_PORTRAIT_SEEKBAR_PADDING_DP,
                    maxPaddingDp = MAX_PORTRAIT_SEEKBAR_PADDING_DP,
                ),
            idleProgressBar = resolveIdleProgressBar(device[DeviceKeys.PORTRAIT_IDLE_PROGRESS_BAR]),
            seekBarDrag = resolveSeekBarDrag(device[DeviceKeys.SEEK_BAR_DRAG]),
            scrubPreviewStyle = resolveScrubPreviewStyle(profile[Keys.SCRUB_PREVIEW_STYLE]),
            frameStepButtonsEnabled =
                device[DeviceKeys.FRAME_STEP_BUTTONS_ENABLED] ?: overlayDefaults.frameStepButtonsEnabled,
            sponsorCategoryColors = profile.readSponsorCategoryColors(),
        )
    }

    val overlayPreferences: Flow<PlayerOverlayPreferences> =
        combine(context.playerPreferencesDataStore.data, context.devicePreferencesDataStore.data, ::toOverlayPreferences)

    suspend fun setSbColorForCategory(
        category: String,
        colorArgb: Int?,
    ) {
        val key = sbColorKey(category)
        context.playerPreferencesDataStore.edit { prefs ->
            if (colorArgb != null) prefs[key] = colorArgb else prefs.remove(key)
        }
    }

    // Flow for reading the stored SB User ID (may be null)
    val sbUserId: Flow<String?> =
        context.playerPreferencesDataStore.data
            .map { prefs -> prefs[Keys.SB_USER_ID]?.takeIf { it.isNotBlank() } }

    suspend fun setSbUserId(id: String) {
        context.playerPreferencesDataStore.edit { prefs ->
            prefs[Keys.SB_USER_ID] = id
        }
    }

    val sbSubmitEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SB_SUBMIT_ENABLED] ?: false }

    suspend fun setSbSubmitEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SB_SUBMIT_ENABLED] = enabled
        }
    }

    /** Whether an automatic skip shows a message. The Notify action has its own message and ignores this. */
    val sbSkipNoticeEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SB_SKIP_NOTICE_ENABLED] ?: true }

    suspend fun setSbSkipNoticeEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SB_SKIP_NOTICE_ENABLED] = enabled
        }
    }

    val sbStartOff: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SB_START_OFF] ?: false }

    suspend fun setSbStartOff(off: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SB_START_OFF] = off
        }
    }

    val sbSkipButtonStyle: Flow<SponsorBlockSkipButtonStyle> =
        context.playerPreferencesDataStore.data
            .map { preferences -> SponsorBlockSkipButtonStyle.fromStored(preferences[Keys.SB_SKIP_BUTTON_STYLE]) }

    suspend fun setSbSkipButtonStyle(style: SponsorBlockSkipButtonStyle) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SB_SKIP_BUTTON_STYLE] = style.name
        }
    }

    /** Returns the stored SponsorBlock user ID, generating a new UUID if not set. */
    suspend fun getOrCreateSbUserId(): String {
        val prefs = context.playerPreferencesDataStore.data.first()
        val existing = prefs[Keys.SB_USER_ID]
        if (!existing.isNullOrBlank()) return existing
        val newId =
            java.util.UUID
                .randomUUID()
                .toString()
                .replace("-", "")
        context.playerPreferencesDataStore.edit { it[Keys.SB_USER_ID] = newId }
        return newId
    }

    // Slider Style preference.
    val sliderStyle: Flow<SliderStyle> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                when (val stored = preferences[Keys.SLIDER_STYLE]) {
                    null -> SliderStyle.COMPACT
                    "METROLIST" -> SliderStyle.THICK
                    "METROLIST_SLIM" -> SliderStyle.COMPACT
                    else -> runCatching { SliderStyle.valueOf(stored) }.getOrDefault(SliderStyle.COMPACT)
                }
            }

    suspend fun setSliderStyle(style: SliderStyle) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SLIDER_STYLE] = style.name
        }
    }

    val musicPlayerBackgroundStyle: Flow<MusicPlayerBackgroundStyle> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                runCatching {
                    MusicPlayerBackgroundStyle.valueOf(
                        preferences[Keys.MUSIC_PLAYER_BACKGROUND_STYLE]
                            ?: MusicPlayerBackgroundStyle.BLUR_GRADIENT.name,
                    )
                }.getOrDefault(MusicPlayerBackgroundStyle.BLUR_GRADIENT)
            }

    suspend fun setMusicPlayerBackgroundStyle(style: MusicPlayerBackgroundStyle) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MUSIC_PLAYER_BACKGROUND_STYLE] = style.name
        }
    }

    /** Whether the music player's buttons and seek bar take the artwork's colors. */
    val musicArtworkControlColors: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.MUSIC_ARTWORK_CONTROL_COLORS] ?: true }

    suspend fun setMusicArtworkControlColors(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MUSIC_ARTWORK_CONTROL_COLORS] = enabled
        }
    }

    /** Whether the video description, comments, chapters and transcript sheets take the thumbnail's colors. */
    val videoArtworkColors: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.VIDEO_ARTWORK_COLORS] ?: true }

    suspend fun setVideoArtworkColors(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.VIDEO_ARTWORK_COLORS] = enabled
        }
    }

    /** Whether the artwork backgrounds turn light while the app theme is light. */
    val musicPlayerFollowLightTheme: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.MUSIC_PLAYER_FOLLOW_LIGHT_THEME] ?: false }

    suspend fun setMusicPlayerFollowLightTheme(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MUSIC_PLAYER_FOLLOW_LIGHT_THEME] = enabled
        }
    }

    /**
     * The music player's action row, in its order; empty when every button is off. Until the user picks
     * their own, the old sleep timer switch still decides whether the default row ends with it.
     */
    val musicPlayerButtons: Flow<List<PlayerRowButton>> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                parsePlayerRowButtons(preferences[Keys.MUSIC_PLAYER_BUTTONS], preferences[Keys.MUSIC_SLEEP_TIMER_BUTTON] ?: false)
            }

    suspend fun setMusicPlayerButtons(buttons: List<PlayerRowButton>) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MUSIC_PLAYER_BUTTONS] = buttons.joinToString(",") { it.name }
        }
    }

    /** How the music mini player cuts out its cover. */
    val miniCoverShape: Flow<MiniCoverShape> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                runCatching { MiniCoverShape.valueOf(preferences[Keys.MINI_COVER_SHAPE] ?: MiniCoverShape.MORPHING.name) }
                    .getOrDefault(MiniCoverShape.MORPHING)
            }

    suspend fun setMiniCoverShape(shape: MiniCoverShape) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MINI_COVER_SHAPE] = shape.name
        }
    }

    /** When a morphing mini player cover changes shape. */
    val miniCoverMotion: Flow<MiniCoverMotion> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                runCatching { MiniCoverMotion.valueOf(preferences[Keys.MINI_COVER_MOTION] ?: MiniCoverMotion.ON_PLAY.name) }
                    .getOrDefault(MiniCoverMotion.ON_PLAY)
            }

    suspend fun setMiniCoverMotion(motion: MiniCoverMotion) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MINI_COVER_MOTION] = motion.name
        }
    }

    /** The shapes tracks draw their mini player cover from, in the order they were stored. */
    val miniCoverShapes: Flow<List<CoverShape>> =
        context.playerPreferencesDataStore.data
            .map { preferences -> parseCoverShapes(preferences[Keys.MINI_COVER_SHAPES]) }

    suspend fun setMiniCoverShapes(shapes: List<CoverShape>) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MINI_COVER_SHAPES] = shapes.joinToString(",") { it.name }
        }
    }

    /** The shape a paused morphing cover rests in; null keeps the track's own shape. */
    val miniCoverPausedShape: Flow<CoverShape?> =
        context.playerPreferencesDataStore.data
            .map { preferences -> parsePausedCoverShape(preferences[Keys.MINI_COVER_PAUSED_SHAPE]) }

    suspend fun setMiniCoverPausedShape(shape: CoverShape?) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MINI_COVER_PAUSED_SHAPE] = shape?.name ?: KEEP_TRACK_SHAPE
        }
    }

    /** How the music mini player's bar shows how far the song is, beside or instead of the cover's ring. */
    val miniBarProgress: Flow<MiniBarProgress> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                runCatching { MiniBarProgress.valueOf(preferences[Keys.MINI_BAR_PROGRESS] ?: MiniBarProgress.NONE.name) }
                    .getOrDefault(MiniBarProgress.NONE)
            }

    suspend fun setMiniBarProgress(progress: MiniBarProgress) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MINI_BAR_PROGRESS] = progress.name
        }
    }

    /** What the music mini player is painted with. */
    val miniBarBackground: Flow<MiniBarBackground> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                runCatching { MiniBarBackground.valueOf(preferences[Keys.MINI_BAR_BACKGROUND] ?: MiniBarBackground.TINTED.name) }
                    .getOrDefault(MiniBarBackground.TINTED)
            }

    suspend fun setMiniBarBackground(background: MiniBarBackground) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MINI_BAR_BACKGROUND] = background.name
        }
    }

    /** Whether the mini player's cover keeps its progress ring. */
    val miniCoverRing: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.MINI_COVER_RING] ?: true }

    suspend fun setMiniCoverRing(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MINI_COVER_RING] = enabled
        }
    }

    /** The music mini player's buttons, in their order; empty when every one is off. */
    val miniBarButtons: Flow<List<MiniBarButton>> =
        context.playerPreferencesDataStore.data
            .map { preferences -> parseMiniBarButtons(preferences[Keys.MINI_BAR_BUTTONS]) }

    suspend fun setMiniBarButtons(buttons: List<MiniBarButton>) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MINI_BAR_BUTTONS] = buttons.joinToString(",") { it.name }
        }
    }

    /** What a tap on the mini player's cover does. */
    val miniCoverTap: Flow<MiniCoverTap> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                runCatching { MiniCoverTap.valueOf(preferences[Keys.MINI_COVER_TAP] ?: MiniCoverTap.OPEN.name) }
                    .getOrDefault(MiniCoverTap.OPEN)
            }

    suspend fun setMiniCoverTap(tap: MiniCoverTap) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MINI_COVER_TAP] = tap.name
        }
    }

    /** What holding the mini player does. */
    val miniLongPress: Flow<MiniLongPress> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                runCatching { MiniLongPress.valueOf(preferences[Keys.MINI_LONG_PRESS] ?: MiniLongPress.NOTHING.name) }
                    .getOrDefault(MiniLongPress.NOTHING)
            }

    suspend fun setMiniLongPress(press: MiniLongPress) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MINI_LONG_PRESS] = press.name
        }
    }

    /** Whether previous and next sit flat against play/pause as a split button, or stand apart as pills. */
    val musicSplitTransport: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.MUSIC_SPLIT_TRANSPORT] ?: true }

    suspend fun setMusicSplitTransport(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MUSIC_SPLIT_TRANSPORT] = enabled
        }
    }

    /** Whether the Classic style's play button drops its filled shape for a plain icon. */
    val musicClassicPlainPlay: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.MUSIC_CLASSIC_PLAIN_PLAY] ?: false }

    suspend fun setMusicClassicPlainPlay(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MUSIC_CLASSIC_PLAIN_PLAY] = enabled
        }
    }

    /** The colors the controls use when artwork colors are off. */
    val musicPlainControlColors: Flow<MusicPlainControlColors> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                runCatching {
                    MusicPlainControlColors.valueOf(
                        preferences[Keys.MUSIC_PLAIN_CONTROL_COLORS] ?: MusicPlainControlColors.MONOCHROME.name,
                    )
                }.getOrDefault(MusicPlainControlColors.MONOCHROME)
            }

    suspend fun setMusicPlainControlColors(colors: MusicPlainControlColors) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MUSIC_PLAIN_CONTROL_COLORS] = colors.name
        }
    }

    val hideMusicPlayerArtwork: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.HIDE_MUSIC_PLAYER_ARTWORK] ?: false
            }

    suspend fun setHideMusicPlayerArtwork(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.HIDE_MUSIC_PLAYER_ARTWORK] = enabled
        }
    }

    val shortsPlayerUiMode: Flow<ShortsPlayerUiMode> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.SHORTS_PLAYER_UI_MODE]
                    ?.let { storedMode -> runCatching { ShortsPlayerUiMode.valueOf(storedMode) }.getOrNull() }
                    ?: ShortsPlayerUiMode.DEFAULT
            }

    suspend fun setShortsPlayerUiMode(mode: ShortsPlayerUiMode) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SHORTS_PLAYER_UI_MODE] = mode.name
        }
    }

    val gestureOverlayStyle: Flow<GestureOverlayStyle> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.GESTURE_OVERLAY_STYLE]
                    ?.let { stored -> runCatching { GestureOverlayStyle.valueOf(stored) }.getOrNull() }
                    ?: GestureOverlayStyle.CIRCULAR
            }

    /** Whether this device syncs linked devices on its own, or only on Sync now. */
    val linkedAutoSync: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.LINKED_AUTO_SYNC] ?: true }

    suspend fun setLinkedAutoSync(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.LINKED_AUTO_SYNC] = enabled
        }
    }

    /** The linked-devices collections this device leaves out (spec/protocol.md, Leaving collections out). */
    val linkedLeftOut: Flow<Set<String>> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.LINKED_LEFT_OUT].orEmpty() }

    /** Saves what is left out and what was taken back and still has to catch up, together. */
    suspend fun setLinkedLeftOut(
        collections: Set<String>,
        takenBack: Set<String>,
    ) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.LINKED_LEFT_OUT] = collections
            preferences[DeviceKeys.LINKED_TAKEN_BACK] = takenBack
        }
    }

    /** Collections taken back that are still catching up from the links' snapshots. */
    val linkedTakenBack: Flow<Set<String>> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.LINKED_TAKEN_BACK].orEmpty() }

    suspend fun clearLinkedTakenBack(caughtUp: Set<String>) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.LINKED_TAKEN_BACK] = preferences[DeviceKeys.LINKED_TAKEN_BACK].orEmpty() - caughtUp
        }
    }

    val hapticsEnabled: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.PLAYER_HAPTICS_ENABLED] ?: true }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.PLAYER_HAPTICS_ENABLED] = enabled
        }
    }

    val hapticsIgnoreSystem: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.HAPTICS_IGNORE_SYSTEM] ?: false }

    suspend fun setHapticsIgnoreSystem(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.HAPTICS_IGNORE_SYSTEM] = enabled
        }
    }

    /** Flow animates even while the system's animations are turned off (#2643). */
    val animationsIgnoreSystem: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.ANIMATIONS_IGNORE_SYSTEM] ?: false }

    suspend fun setAnimationsIgnoreSystem(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.ANIMATIONS_IGNORE_SYSTEM] = enabled
        }
    }

    suspend fun setGestureOverlayStyle(style: GestureOverlayStyle) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.GESTURE_OVERLAY_STYLE] = style.name
        }
    }

    val groupedQualitySelectorEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.GROUPED_QUALITY_SELECTOR_ENABLED] ?: false
            }

    suspend fun setGroupedQualitySelectorEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.GROUPED_QUALITY_SELECTOR_ENABLED] = enabled
        }
    }

    /** Shows about how much data each quality uses in the player's quality menu (#1519). */
    val qualitySizesEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.QUALITY_SIZES_ENABLED] ?: false }

    suspend fun setQualitySizesEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences -> preferences[Keys.QUALITY_SIZES_ENABLED] = enabled }
    }

    val paidPromotionLabel: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.PAID_PROMOTION_LABEL] ?: false }

    suspend fun setPaidPromotionLabel(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.PAID_PROMOTION_LABEL] = enabled
        }
    }

    // The notes master switch. The two surface switches below are ANDed with it, so turning this off
    // hides both without clearing either of their own settings.
    val notesEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.NOTES_ENABLED] ?: true }

    suspend fun setNotesEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences -> preferences[Keys.NOTES_ENABLED] = enabled }
    }

    val channelNotesEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.CHANNEL_NOTES_ENABLED] ?: true }

    suspend fun setChannelNotesEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences -> preferences[Keys.CHANNEL_NOTES_ENABLED] = enabled }
    }

    val videoNotesEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.VIDEO_NOTES_ENABLED] ?: true }

    suspend fun setVideoNotesEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences -> preferences[Keys.VIDEO_NOTES_ENABLED] = enabled }
    }

    val effectiveChannelNotesEnabled: Flow<Boolean> =
        combine(notesEnabled, channelNotesEnabled) { master, own -> master && own }

    val effectiveVideoNotesEnabled: Flow<Boolean> =
        combine(notesEnabled, videoNotesEnabled) { master, own -> master && own }

    /**
     * Master switch for Shorts (reels) as content. When OFF the app hides every reel surface and the
     * five granular Shorts toggles below are overridden — read the `effective*` flows, never the raw
     * ones, or that surface will silently ignore the master switch.
     *
     * Hiding only. Saved Shorts and Shorts watch history stay in the database untouched.
     */
    val shortsContentEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.SHORTS_CONTENT_ENABLED] ?: true
            }

    suspend fun setShortsContentEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SHORTS_CONTENT_ENABLED] = enabled
        }
    }

    /** Keeps a channel's Shorts tab while the master switch hides Shorts everywhere else. */
    val channelShortsTabWhenHidden: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.CHANNEL_SHORTS_TAB_WHEN_HIDDEN] ?: false
            }

    val effectiveChannelShortsTabEnabled: Flow<Boolean> =
        combine(shortsContentEnabled, channelShortsTabWhenHidden) { master, keep -> master || keep }

    suspend fun setChannelShortsTabWhenHidden(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.CHANNEL_SHORTS_TAB_WHEN_HIDDEN] = enabled
        }
    }

    /** Keeps the Shorts chip in search while the master switch hides Shorts everywhere else. */
    val searchShortsWhenHidden: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.SEARCH_SHORTS_WHEN_HIDDEN] ?: false
            }

    val effectiveSearchShortsChip: Flow<Boolean> =
        combine(shortsContentEnabled, searchShortsWhenHidden) { master, keep -> master || keep }

    suspend fun setSearchShortsWhenHidden(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SEARCH_SHORTS_WHEN_HIDDEN] = enabled
        }
    }

    /**
     * When OFF the Library screen drops the horizontal preview shelves and lists each section as a
     * single navigation row with its item count.
     */
    val libraryShelfPreviewsEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.LIBRARY_SHELF_PREVIEWS_ENABLED] ?: true
            }

    suspend fun setLibraryShelfPreviewsEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.LIBRARY_SHELF_PREVIEWS_ENABLED] = enabled
        }
    }

    /** Library lists video and music playlists as two separate entries instead of one. */
    val separatePlaylistKinds: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SEPARATE_PLAYLIST_KINDS] ?: false }
            .distinctUntilChanged()

    suspend fun setSeparatePlaylistKinds(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SEPARATE_PLAYLIST_KINDS] = enabled
        }
    }

    val playlistListOrder: Flow<PlaylistListOrder> =
        context.playerPreferencesDataStore.data
            .map { preferences -> PlaylistListOrder.fromStorageValue(preferences[Keys.PLAYLIST_LIST_ORDER]) }
            .distinctUntilChanged()

    suspend fun setPlaylistListOrder(order: PlaylistListOrder) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.PLAYLIST_LIST_ORDER] = order.storageValue
        }
    }

    val playlistsCompactLayout: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.PLAYLISTS_COMPACT_LAYOUT] ?: false }
            .distinctUntilChanged()

    suspend fun setPlaylistsCompactLayout(compact: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.PLAYLISTS_COMPACT_LAYOUT] = compact
        }
    }

    /** The list or grid choice for music playlists (#2769); [playlistsCompactLayout] stays the video one. */
    val musicPlaylistsCompactLayout: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                resolveMusicPlaylistsCompactLayout(
                    musicValue = preferences[Keys.PLAYLISTS_COMPACT_LAYOUT_MUSIC],
                    sharedValue = preferences[Keys.PLAYLISTS_COMPACT_LAYOUT],
                )
            }.distinctUntilChanged()

    suspend fun setMusicPlaylistsCompactLayout(compact: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.PLAYLISTS_COMPACT_LAYOUT_MUSIC] = compact
        }
    }

    /** Compact playlists drawn as cards with a Play button instead of plain rows. */
    val playlistsCompactCards: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.PLAYLISTS_COMPACT_CARDS] ?: false }
            .distinctUntilChanged()

    suspend fun setPlaylistsCompactCards(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.PLAYLISTS_COMPACT_CARDS] = enabled
        }
    }

    /** Where the playlist cards take their colour from (#2769). */
    val playlistCardColour: Flow<PlaylistCardColour> =
        context.playerPreferencesDataStore.data
            .map { preferences -> PlaylistCardColour.fromStored(preferences[Keys.PLAYLISTS_CARD_COLOUR]) }
            .distinctUntilChanged()

    suspend fun setPlaylistCardColour(colour: PlaylistCardColour) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.PLAYLISTS_CARD_COLOUR] = colour.name
        }
    }

    /** The Videos/Music choice on the playlists page, kept between visits. */
    val playlistsShowMusic: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.PLAYLISTS_SHOW_MUSIC] ?: false }
            .distinctUntilChanged()

    suspend fun setPlaylistsShowMusic(showMusic: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.PLAYLISTS_SHOW_MUSIC] = showMusic
        }
    }

    // Shorts shelf enabled preference
    val shortsShelfEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.SHORTS_SHELF_ENABLED] ?: true
            }

    val effectiveShortsShelfEnabled: Flow<Boolean> =
        combine(shortsContentEnabled, shortsShelfEnabled) { master, own -> master && own }

    suspend fun setShortsShelfEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SHORTS_SHELF_ENABLED] = enabled
        }
    }

    // Home Shorts shelf enabled preference
    val homeShortsShelfEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.HOME_SHORTS_SHELF_ENABLED] ?: true
            }

    val effectiveHomeShortsShelfEnabled: Flow<Boolean> =
        combine(shortsContentEnabled, homeShortsShelfEnabled) { master, own -> master && own }

    suspend fun setHomeShortsShelfEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.HOME_SHORTS_SHELF_ENABLED] = enabled
        }
    }

    val homeSubscriptionsEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.HOME_SUBSCRIPTIONS_ENABLED] ?: true }

    suspend fun setHomeSubscriptionsEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.HOME_SUBSCRIPTIONS_ENABLED] = enabled
        }
    }

    /**
     * The engine's last answer that this viewer needs no onboarding, so a cold start can pick its
     * first screen without waiting for the recommendation engine to load.
     */
    val onboardingDone: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.ONBOARDING_DONE] ?: false }

    suspend fun setOnboardingDone(done: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.ONBOARDING_DONE] = done
        }
    }

    /** Keeps a copy of each Home load on the device so it can be exported for a recommendation report. */
    val homeSnapshotRecording: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.HOME_SNAPSHOT_RECORDING] ?: false }

    suspend fun setHomeSnapshotRecording(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.HOME_SNAPSHOT_RECORDING] = enabled
        }
    }

    /**
     * Title reading (#907): Home searches for phrases that watched titles share in place of two learned
     * words put together, and leaves out subjects the viewer moved on from.
     */
    val homeTitlePhrases: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map(::readsWatchedTitles)

    suspend fun setHomeTitlePhrases(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.HOME_TITLE_PHRASES] = enabled
        }
    }

    /**
     * The viewer's choice to keep Home close to their interests: fewer videos from channels they do
     * not know that only share a topic, and nothing searched for or placed to try something new.
     */
    val homeNarrowTaste: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.HOME_NARROW_TASTE] ?: false }

    suspend fun setHomeNarrowTaste(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.HOME_NARROW_TASTE] = enabled
        }
    }

    /** Collaborations of followed channels that someone else uploaded, in Subscriptions (#840). */
    val subscriptionCollaborationsEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SUBSCRIPTION_COLLABORATIONS_ENABLED] ?: true }
            .distinctUntilChanged()

    suspend fun setSubscriptionCollaborationsEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SUBSCRIPTION_COLLABORATIONS_ENABLED] = enabled
        }
    }

    /** The Notes page's sort, by enum name; kept so a hand-made order is still there next visit. */
    val notesSort: Flow<String?> = context.playerPreferencesDataStore.data.map { preferences -> preferences[Keys.NOTES_SORT] }

    suspend fun setNotesSort(name: String) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.NOTES_SORT] = name
        }
    }

    val showWatchProgress: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SHOW_WATCH_PROGRESS] ?: true }

    suspend fun setShowWatchProgress(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SHOW_WATCH_PROGRESS] = enabled
        }
    }

    val watchHistoryPaused: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.WATCH_HISTORY_PAUSED] ?: false }

    suspend fun setWatchHistoryPaused(paused: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.WATCH_HISTORY_PAUSED] = paused
        }
    }

    val homeNavigationEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.HOME_NAVIGATION_ENABLED] ?: true }

    suspend fun setHomeNavigationEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.HOME_NAVIGATION_ENABLED] = enabled
        }
    }

    // Shorts navigation enabled preference
    val shortsNavigationEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.SHORTS_NAVIGATION_ENABLED] ?: true
            }

    val effectiveShortsNavigationEnabled: Flow<Boolean> =
        combine(shortsContentEnabled, shortsNavigationEnabled) { master, own -> master && own }

    suspend fun setShortsNavigationEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SHORTS_NAVIGATION_ENABLED] = enabled
        }
    }

    // When OFF, the bottom navigation bar stays pinned instead of hiding/showing on scroll.
    val bottomNavHideOnScroll: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.BOTTOM_NAV_HIDE_ON_SCROLL] ?: true
            }

    suspend fun setBottomNavHideOnScroll(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.BOTTOM_NAV_HIDE_ON_SCROLL] = enabled
        }
    }

    // When OFF, the feed tabs' top bar stays pinned instead of scrolling away with the feed.
    val topBarHideOnScroll: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.TOP_BAR_HIDE_ON_SCROLL] ?: true
            }

    suspend fun setTopBarHideOnScroll(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.TOP_BAR_HIDE_ON_SCROLL] = enabled
        }
    }

    val videoCardStyle: Flow<VideoCardStyle> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.VIDEO_CARD_STYLE]
                    ?.let { stored -> runCatching { VideoCardStyle.valueOf(stored) }.getOrNull() }
                    ?: VideoCardStyle.ROUNDED
            }.distinctUntilChanged()

    suspend fun setVideoCardStyle(style: VideoCardStyle) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.VIDEO_CARD_STYLE] = style.name
        }
    }

    val thumbnailSize: Flow<ThumbnailSize> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.THUMBNAIL_SIZE]
                    ?.let { stored -> runCatching { ThumbnailSize.valueOf(stored) }.getOrNull() }
                    ?: ThumbnailSize.DEFAULT
            }.distinctUntilChanged()

    suspend fun setThumbnailSize(size: ThumbnailSize) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.THUMBNAIL_SIZE] = size.name
        }
    }

    val bottomNavLabels: Flow<NavBarLabels> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.BOTTOM_NAV_LABELS]
                    ?.let { stored -> runCatching { NavBarLabels.valueOf(stored) }.getOrNull() }
                    ?: NavBarLabels.ALWAYS
            }.distinctUntilChanged()

    suspend fun setBottomNavLabels(labels: NavBarLabels) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.BOTTOM_NAV_LABELS] = labels.name
        }
    }

    val bottomNavStyle: Flow<NavBarStyle> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.BOTTOM_NAV_STYLE]
                    ?.let { stored -> runCatching { NavBarStyle.valueOf(stored) }.getOrNull() }
                    ?: NavBarStyle.STANDARD
            }.distinctUntilChanged()

    suspend fun setBottomNavStyle(style: NavBarStyle) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.BOTTOM_NAV_STYLE] = style.name
        }
    }

    // The top and bottom bars show the page behind them, blurred. Off by default.
    val barBlur: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.BAR_BLUR] ?: false }
            .distinctUntilChanged()

    suspend fun setBarBlur(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.BAR_BLUR] = enabled
        }
    }

    // Dragging along the floating bar moves between tabs.
    val bottomNavScrub: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.BOTTOM_NAV_SCRUB] ?: true }
            .distinctUntilChanged()

    suspend fun setBottomNavScrub(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.BOTTOM_NAV_SCRUB] = enabled
        }
    }

    val bottomNavIconPop: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.BOTTOM_NAV_ICON_POP] ?: false }
            .distinctUntilChanged()

    suspend fun setBottomNavIconPop(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.BOTTOM_NAV_ICON_POP] = enabled
        }
    }

    val bottomNavBouncyPill: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.BOTTOM_NAV_BOUNCY_PILL] ?: false }
            .distinctUntilChanged()

    suspend fun setBottomNavBouncyPill(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.BOTTOM_NAV_BOUNCY_PILL] = enabled
        }
    }

    val bottomNavScroll: Flow<NavBarScroll> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.BOTTOM_NAV_SCROLL]
                    ?.let { stored -> runCatching { NavBarScroll.valueOf(stored) }.getOrNull() }
                    ?: NavBarScroll.SHRINK
            }.distinctUntilChanged()

    suspend fun setBottomNavScroll(scroll: NavBarScroll) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.BOTTOM_NAV_SCROLL] = scroll.name
        }
    }

    // Beside the shrunk floating bar, the mini player drops into the bar's row.
    val bottomNavMiniBeside: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.BOTTOM_NAV_MINI_BESIDE] ?: false }
            .distinctUntilChanged()

    suspend fun setBottomNavMiniBeside(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.BOTTOM_NAV_MINI_BESIDE] = enabled
        }
    }

    val bottomNavColours: Flow<NavBarColours> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.BOTTOM_NAV_COLOURS]
                    ?.let { stored -> runCatching { NavBarColours.valueOf(stored) }.getOrNull() }
                    ?: NavBarColours.ACTIVE_THEME
            }.distinctUntilChanged()

    suspend fun setBottomNavColours(colours: NavBarColours) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.BOTTOM_NAV_COLOURS] = colours.name
        }
    }

    val bottomNavLook: Flow<NavBarLook> =
        combine(
            bottomNavStyle,
            bottomNavLabels,
            bottomNavScrub,
            bottomNavIconPop,
            bottomNavScroll,
        ) { style, labels, scrub, iconPop, scroll ->
            NavBarLook(style, labels, scrub, iconPop, scroll)
        }.combine(bottomNavMiniBeside) { look, miniBeside -> look.copy(miniBeside = miniBeside) }
            .combine(bottomNavBouncyPill) { look, bounce -> look.copy(bounce = bounce) }
            .combine(bottomNavColours) { look, colours -> look.copy(colours = colours) }
            .distinctUntilChanged()

    // Search keeps its full-screen layout unless this is on.
    val searchShowsNavBar: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.SEARCH_SHOWS_NAV_BAR] ?: false
            }

    // Channels, playlists and the other pages inside a tab keep the bar only when this is on (#1489).
    val innerPagesShowNavBar: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.INNER_PAGES_SHOW_NAV_BAR] ?: false }
            .distinctUntilChanged()

    suspend fun setInnerPagesShowNavBar(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.INNER_PAGES_SHOW_NAV_BAR] = enabled
        }
    }

    /** Whether tapping the open tab on a page inside it goes back to the tab's first screen (#2678). */
    val tabTapGoesBack: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.TAB_TAP_GOES_BACK] ?: true }
            .distinctUntilChanged()

    suspend fun setTabTapGoesBack(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.TAB_TAP_GOES_BACK] = enabled
        }
    }

    suspend fun setSearchShowsNavBar(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SEARCH_SHOWS_NAV_BAR] = enabled
        }
    }

    val subsSearchOpensGlobal: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SUBS_SEARCH_OPENS_GLOBAL] ?: false }
            .distinctUntilChanged()

    suspend fun setSubsSearchOpensGlobal(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SUBS_SEARCH_OPENS_GLOBAL] = enabled
        }
    }

    val hideTopSearchWithTab: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.HIDE_TOP_SEARCH_WITH_TAB] ?: false }
            .distinctUntilChanged()

    suspend fun setHideTopSearchWithTab(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.HIDE_TOP_SEARCH_WITH_TAB] = enabled
        }
    }

    val channelOpensOnVideos: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.CHANNEL_OPENS_ON_VIDEOS] ?: false }
            .distinctUntilChanged()

    suspend fun setChannelOpensOnVideos(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.CHANNEL_OPENS_ON_VIDEOS] = enabled
        }
    }

    /** The Unwatched or Watched chip last chosen on a channel's video tabs. */
    val channelWatchFilter: Flow<WatchState> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                runCatching { WatchState.valueOf(preferences[Keys.CHANNEL_WATCH_FILTER] ?: WatchState.ANY.name) }
                    .getOrDefault(WatchState.ANY)
            }.distinctUntilChanged()

    suspend fun setChannelWatchFilter(state: WatchState) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.CHANNEL_WATCH_FILTER] = state.name
        }
    }

    // Music navigation enabled preference
    val musicNavigationEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.MUSIC_NAVIGATION_ENABLED] ?: true
            }

    suspend fun setMusicNavigationEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MUSIC_NAVIGATION_ENABLED] = enabled
        }
    }

    // Search nav tab enabled preference
    val searchNavigationEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.SEARCH_NAV_TAB_ENABLED] ?: false
            }

    suspend fun setSearchNavigationEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SEARCH_NAV_TAB_ENABLED] = enabled
        }
    }

    // Categories nav tab enabled preference
    val categoriesNavigationEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.CATEGORIES_NAV_TAB_ENABLED] ?: false
            }

    suspend fun setCategoriesNavigationEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.CATEGORIES_NAV_TAB_ENABLED] = enabled
        }
    }

    val downloadsNavigationEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.DOWNLOADS_NAV_TAB_ENABLED] ?: false }

    suspend fun setDownloadsNavigationEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.DOWNLOADS_NAV_TAB_ENABLED] = enabled
        }
    }

    val localMediaNavigationEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.LOCAL_MEDIA_NAV_TAB_ENABLED] ?: false }

    suspend fun setLocalMediaNavigationEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.LOCAL_MEDIA_NAV_TAB_ENABLED] = enabled
        }
    }

    // Continue Watching shelf enabled preference
    val continueWatchingEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.CONTINUE_WATCHING_ENABLED] ?: true
            }

    suspend fun setContinueWatchingEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.CONTINUE_WATCHING_ENABLED] = enabled
        }
    }

    // Show related videos preference
    val showRelatedVideos: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.SHOW_RELATED_VIDEOS] ?: true
            }

    suspend fun setShowRelatedVideos(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SHOW_RELATED_VIDEOS] = enabled
        }
    }

    /** Playlists, Mixes and the Shorts shelf among related videos. */
    val showRelatedCollections: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SHOW_RELATED_COLLECTIONS] ?: true }

    suspend fun setShowRelatedCollections(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SHOW_RELATED_COLLECTIONS] = enabled
        }
    }

    /** Seconds a double tap on either side jumps; 0 turns double-tap seek off. */
    val doubleTapSeekSeconds: Flow<Int> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                (preferences[DeviceKeys.DOUBLE_TAP_SEEK_SECONDS] ?: 10).coerceAtLeast(0)
            }

    suspend fun setDoubleTapSeekSeconds(seconds: Int) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.DOUBLE_TAP_SEEK_SECONDS] = seconds.coerceAtLeast(0)
        }
    }

    val seekIndicatorStyle: Flow<SeekIndicatorStyle> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.SEEK_INDICATOR_STYLE]
                    ?.let { stored -> runCatching { SeekIndicatorStyle.valueOf(stored) }.getOrNull() }
                    ?: SeekIndicatorStyle.DOME
            }

    suspend fun setSeekIndicatorStyle(style: SeekIndicatorStyle) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.SEEK_INDICATOR_STYLE] = style.name
        }
    }

    val seekBarDrag: Flow<SeekBarDrag> =
        context.devicePreferencesDataStore.data
            .map { preferences -> resolveSeekBarDrag(preferences[DeviceKeys.SEEK_BAR_DRAG]) }
            .distinctUntilChanged()

    suspend fun setSeekBarDrag(drag: SeekBarDrag) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.SEEK_BAR_DRAG] = drag.name
        }
    }

    val doubleTapSeekZone: Flow<DoubleTapSeekZone> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.DOUBLE_TAP_SEEK_ZONE]
                    ?.let { stored -> runCatching { DoubleTapSeekZone.valueOf(stored) }.getOrNull() }
                    ?: DoubleTapSeekZone.NORMAL
            }

    suspend fun setDoubleTapSeekZone(zone: DoubleTapSeekZone) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.DOUBLE_TAP_SEEK_ZONE] = zone.name
        }
    }

    /**
     * How long a tap waits before it shows the player controls (#2254). Until it is set, the switch it
     * replaced decides: on waited for the double-tap window (#2751), off showed them at once.
     */
    val controlsShowDelay: Flow<ControlsShowDelay> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                ControlsShowDelay.resolve(
                    storedMs = preferences[DeviceKeys.CONTROLS_SHOW_DELAY_MS],
                    waitForDoubleTap = preferences[DeviceKeys.WAIT_FOR_DOUBLE_TAP],
                )
            }

    suspend fun setControlsShowDelay(delay: ControlsShowDelay) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.CONTROLS_SHOW_DELAY_MS] = delay.storedMs
        }
    }

    // Home view mode preference
    val homeViewMode: Flow<HomeViewMode> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                HomeViewMode.valueOf(preferences[Keys.HOME_VIEW_MODE] ?: HomeViewMode.GRID.name)
            }

    suspend fun setHomeViewMode(mode: HomeViewMode) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.HOME_VIEW_MODE] = mode.name
        }
    }

    val homeFeedColumns: Flow<HomeFeedColumns> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                runCatching {
                    HomeFeedColumns.valueOf(preferences[Keys.HOME_FEED_COLUMNS] ?: HomeFeedColumns.AUTO.name)
                }.getOrDefault(HomeFeedColumns.AUTO)
            }

    suspend fun setHomeFeedColumns(columns: HomeFeedColumns) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.HOME_FEED_COLUMNS] = columns.name
        }
    }

    // Home feed enabled preference
    val homeFeedEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.HOME_FEED_ENABLED] ?: true
            }

    suspend fun setHomeFeedEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.HOME_FEED_ENABLED] = enabled
        }
    }

    val refreshHomeOnReselect: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.REFRESH_HOME_ON_RESELECT] ?: true }

    suspend fun setRefreshHomeOnReselect(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.REFRESH_HOME_ON_RESELECT] = enabled
        }
    }

    val searchAutoKeyboard: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SEARCH_AUTO_KEYBOARD] ?: true }

    suspend fun setSearchAutoKeyboard(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SEARCH_AUTO_KEYBOARD] = enabled
        }
    }

    val feedAutoplay: Flow<FeedAutoplay> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                runCatching { FeedAutoplay.valueOf(preferences[Keys.FEED_AUTOPLAY] ?: FeedAutoplay.OFF.name) }
                    .getOrDefault(FeedAutoplay.OFF)
            }

    suspend fun setFeedAutoplay(mode: FeedAutoplay) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.FEED_AUTOPLAY] = mode.name
        }
    }

    val homeSource: Flow<HomeSource> = homeSourceOf(Keys.HOME_SOURCE)

    val musicHomeSource: Flow<HomeSource> = homeSourceOf(Keys.MUSIC_HOME_SOURCE)

    private fun homeSourceOf(key: Preferences.Key<String>): Flow<HomeSource> =
        context.playerPreferencesDataStore.data
            .map { preferences -> HomeSource.entries.firstOrNull { it.name == preferences[key] } ?: HomeSource.FLOW }
            .distinctUntilChanged()

    suspend fun setHomeSource(source: HomeSource) {
        context.playerPreferencesDataStore.edit { it[Keys.HOME_SOURCE] = source.name }
    }

    suspend fun setMusicHomeSource(source: HomeSource) {
        context.playerPreferencesDataStore.edit { it[Keys.MUSIC_HOME_SOURCE] = source.name }
    }

    val homeChipsEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.HOME_CHIPS_ENABLED] ?: true }

    suspend fun setHomeChipsEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.HOME_CHIPS_ENABLED] = enabled
        }
    }

    val homeNewVideosButtonEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.HOME_NEW_VIDEOS_BUTTON_ENABLED] ?: true }

    suspend fun setHomeNewVideosButtonEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.HOME_NEW_VIDEOS_BUTTON_ENABLED] = enabled
        }
    }

    // Home subscription rotation cursor
    val homeSubsRotationCursor: Flow<Int> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.HOME_SUBS_ROTATION_CURSOR] ?: 0
            }

    suspend fun setHomeSubsRotationCursor(cursor: Int) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.HOME_SUBS_ROTATION_CURSOR] = cursor.coerceAtLeast(0)
        }
    }

    // Related video card style preference (tablet/player panel)
    val playerRelatedCardStyle: Flow<PlayerRelatedCardStyle> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                try {
                    PlayerRelatedCardStyle.valueOf(preferences[Keys.RELATED_CARD_STYLE] ?: PlayerRelatedCardStyle.FULL_WIDTH.name)
                } catch (_: IllegalArgumentException) {
                    PlayerRelatedCardStyle.FULL_WIDTH
                }
            }

    suspend fun setPlayerRelatedCardStyle(style: PlayerRelatedCardStyle) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.RELATED_CARD_STYLE] = style.name
        }
    }

    val trendingRegion: Flow<String> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.TRENDING_REGION] ?: "US"
            }

    suspend fun setTrendingRegion(region: String) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.TRENDING_REGION] = region
        }
    }

    val appLanguage: Flow<String> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.APP_LANGUAGE] ?: "system"
            }

    suspend fun setAppLanguage(languageTag: String) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.APP_LANGUAGE] = languageTag
        }
    }

    val contentLanguage: Flow<String> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.CONTENT_LANGUAGE] ?: CONTENT_LANGUAGE_FOLLOW_APP
            }

    suspend fun setContentLanguage(languageTag: String) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.CONTENT_LANGUAGE] = languageTag
        }
    }

    /** Titles and descriptions in the video's own language instead of YouTube's translation (#1230). */
    val originalTitles: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.ORIGINAL_TITLES] ?: false }
            .distinctUntilChanged()

    suspend fun setOriginalTitles(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.ORIGINAL_TITLES] = enabled
        }
    }

    val musicLoudnessNormalizationEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.MUSIC_LOUDNESS_NORMALIZATION_ENABLED] ?: DEFAULT_MUSIC_LOUDNESS_NORMALIZATION
            }

    suspend fun setMusicLoudnessNormalizationEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MUSIC_LOUDNESS_NORMALIZATION_ENABLED] = enabled
        }
    }

    val musicAudioOffloadEnabled: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.MUSIC_AUDIO_OFFLOAD_ENABLED] ?: false
            }

    suspend fun setMusicAudioOffloadEnabled(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.MUSIC_AUDIO_OFFLOAD_ENABLED] = enabled
        }
    }

    // Quality preferences
    val defaultQualityWifi: Flow<VideoQuality> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                VideoQuality.fromString(preferences[DeviceKeys.DEFAULT_QUALITY_WIFI] ?: VideoQuality.AUTO.label)
            }

    val defaultQualityCellular: Flow<VideoQuality> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                VideoQuality.fromString(preferences[DeviceKeys.DEFAULT_QUALITY_CELLULAR] ?: VideoQuality.AUTO.label)
            }

    /** Playback keeps to 30 fps streams where a video has them; see FrameRateLimit. */
    val limitFrameRate30: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.LIMIT_FRAME_RATE_30] ?: false }

    suspend fun setLimitFrameRate30(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.LIMIT_FRAME_RATE_30] = enabled
        }
    }

    /** Metered Wi-Fi (a hotspot, or a network marked metered) gets the mobile data quality settings (#2152). */
    val meteredWifiAsMobile: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.METERED_WIFI_AS_MOBILE] ?: DEFAULT_METERED_WIFI_AS_MOBILE }

    suspend fun setMeteredWifiAsMobile(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.METERED_WIFI_AS_MOBILE] = enabled
        }
    }

    suspend fun setDefaultQualityWifi(quality: VideoQuality) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.DEFAULT_QUALITY_WIFI] = quality.label
        }
    }

    suspend fun setDefaultQualityCellular(quality: VideoQuality) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.DEFAULT_QUALITY_CELLULAR] = quality.label
        }
    }

    /** Whether a quality picked in the player becomes the default for the network it was picked on (#2178). */
    val rememberVideoQuality: Flow<Boolean> =
        context.devicePreferencesDataStore.data.map { it[DeviceKeys.REMEMBER_VIDEO_QUALITY] ?: false }

    suspend fun setRememberVideoQuality(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { it[DeviceKeys.REMEMBER_VIDEO_QUALITY] = enabled }
    }

    /** Whether Auto keeps to 480p while the mini player or a PiP window shows the video (#2257). */
    val lowerQualityWhenSmall: Flow<Boolean> =
        context.devicePreferencesDataStore.data.map { it[DeviceKeys.LOWER_QUALITY_WHEN_SMALL] ?: true }

    suspend fun setLowerQualityWhenSmall(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { it[DeviceKeys.LOWER_QUALITY_WHEN_SMALL] = enabled }
    }

    /** Saves an in-player pick ([height] 0 is Auto) as this network's default, when [rememberVideoQuality] is on. */
    suspend fun rememberPickedQuality(
        height: Int,
        onWifi: Boolean,
    ) {
        if (!rememberVideoQuality.first()) return
        val quality = if (height <= 0) VideoQuality.AUTO else VideoQuality.fromHeight(height)
        if (onWifi) setDefaultQualityWifi(quality) else setDefaultQualityCellular(quality)
    }

    /** The client the video ladder asks first; Automatic keeps the built-in order (#2235). */
    val streamClient: Flow<StreamClient> =
        context.devicePreferencesDataStore.data
            .map { preferences -> StreamClient.fromKey(preferences[DeviceKeys.STREAM_CLIENT]) }

    suspend fun setStreamClient(client: StreamClient) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.STREAM_CLIENT] = client.key
        }
    }

    /** The user's own Invidious or Piped server, or null when none is set (#2739). */
    val videoInstance: Flow<VideoInstance?> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.VIDEO_INSTANCE_URL]?.let(VideoInstance::normalizeUrl)?.let { url ->
                    VideoInstance(
                        url = url,
                        kind = VideoInstanceKind.fromKey(preferences[DeviceKeys.VIDEO_INSTANCE_KIND]),
                        use = VideoInstanceUse.fromKey(preferences[DeviceKeys.VIDEO_INSTANCE_USE]),
                    )
                }
            }

    suspend fun setVideoInstance(instance: VideoInstance?) {
        context.devicePreferencesDataStore.edit { preferences ->
            if (instance == null) {
                preferences.remove(DeviceKeys.VIDEO_INSTANCE_URL)
                preferences.remove(DeviceKeys.VIDEO_INSTANCE_KIND)
                preferences.remove(DeviceKeys.VIDEO_INSTANCE_USE)
            } else {
                preferences[DeviceKeys.VIDEO_INSTANCE_URL] = instance.url
                preferences[DeviceKeys.VIDEO_INSTANCE_KIND] = instance.kind.key
                preferences[DeviceKeys.VIDEO_INSTANCE_USE] = instance.use.key
            }
        }
    }

    val defaultVideoCodec: Flow<VideoCodec> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                VideoCodec.fromString(preferences[DeviceKeys.DEFAULT_VIDEO_CODEC] ?: VideoCodec.H264.label)
            }

    suspend fun setDefaultVideoCodec(codec: VideoCodec) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.DEFAULT_VIDEO_CODEC] = codec.label
        }
    }

    /** Whether AV1 may play on a device that only decodes it in software. */
    val softwareAv1: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.SOFTWARE_AV1] ?: false }

    suspend fun setSoftwareAv1(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.SOFTWARE_AV1] = enabled
        }
    }

    /** Codec to use when a video carries no [defaultVideoCodec] variant. AUTO keeps the built-in order. */
    val fallbackVideoCodec: Flow<VideoCodec> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                VideoCodec.fromString(preferences[DeviceKeys.FALLBACK_VIDEO_CODEC] ?: VideoCodec.AUTO.label)
            }

    suspend fun setFallbackVideoCodec(codec: VideoCodec) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.FALLBACK_VIDEO_CODEC] = codec.label
        }
    }

    /**
     * Both codec preferences as one comma-separated priority string ("av1,vp9"), which is what every
     * stream selector ranks against. "auto" means no preference, leaving the built-in codec order.
     * A fallback without a preferred codec is meaningless, so AUTO on the primary wins outright.
     */
    val videoCodecPriority: Flow<String> =
        combine(defaultVideoCodec, fallbackVideoCodec) { preferred, fallback ->
            if (preferred == VideoCodec.AUTO) {
                VideoCodec.AUTO.codecKey
            } else {
                listOf(preferred, fallback)
                    .filter { it != VideoCodec.AUTO }
                    .map { it.codecKey }
                    .distinct()
                    .joinToString(",")
            }
        }.distinctUntilChanged()

    // Shorts quality preferences (default to 720p WiFi, 480p Cellular)
    val shortsQualityWifi: Flow<VideoQuality> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                VideoQuality.fromString(preferences[DeviceKeys.SHORTS_QUALITY_WIFI] ?: "720p")
            }

    val shortsQualityCellular: Flow<VideoQuality> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                VideoQuality.fromString(preferences[DeviceKeys.SHORTS_QUALITY_CELLULAR] ?: "480p")
            }

    suspend fun setShortsQualityWifi(quality: VideoQuality) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.SHORTS_QUALITY_WIFI] = quality.label
        }
    }

    suspend fun setShortsQualityCellular(quality: VideoQuality) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.SHORTS_QUALITY_CELLULAR] = quality.label
        }
    }

    val thumbnailQualityWifi: Flow<ThumbnailQuality> =
        context.devicePreferencesDataStore.data
            .map { preferences -> ThumbnailQuality.fromName(preferences[DeviceKeys.THUMBNAIL_QUALITY_WIFI]) }

    val thumbnailQualityCellular: Flow<ThumbnailQuality> =
        context.devicePreferencesDataStore.data
            .map { preferences -> ThumbnailQuality.fromName(preferences[DeviceKeys.THUMBNAIL_QUALITY_CELLULAR]) }

    suspend fun setThumbnailQualityWifi(quality: ThumbnailQuality) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.THUMBNAIL_QUALITY_WIFI] = quality.name
        }
    }

    suspend fun setThumbnailQualityCellular(quality: ThumbnailQuality) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.THUMBNAIL_QUALITY_CELLULAR] = quality.name
        }
    }

    /** The level for the network the device is on now, for work that has no composition to read it from. */
    suspend fun currentThumbnailQuality(): ThumbnailQuality =
        ThumbnailQuality.effective(NetworkState.isOnWifi(context), thumbnailQualityWifi.first(), thumbnailQualityCellular.first())

    val musicAudioQuality: Flow<MusicAudioQuality> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                MusicAudioQuality.fromString(preferences[DeviceKeys.MUSIC_AUDIO_QUALITY] ?: MusicAudioQuality.AUTO.label)
            }

    suspend fun setMusicAudioQuality(quality: MusicAudioQuality) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.MUSIC_AUDIO_QUALITY] = quality.label
        }
    }

    /** The sound of regular videos (#3020). Shorts, live streams and downloads keep their own. */
    val videoAudioQuality: Flow<MusicAudioQuality> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.VIDEO_AUDIO_QUALITY]?.let(MusicAudioQuality::fromString) ?: MusicAudioQuality.HIGH
            }

    suspend fun setVideoAudioQuality(quality: MusicAudioQuality) {
        context.devicePreferencesDataStore.edit { it[DeviceKeys.VIDEO_AUDIO_QUALITY] = quality.label }
    }

    // Background play
    val backgroundPlayEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.BACKGROUND_PLAY_ENABLED] ?: DEFAULT_BACKGROUND_PLAY_ENABLED
            }

    suspend fun setBackgroundPlayEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.BACKGROUND_PLAY_ENABLED] = enabled
        }
    }

    /** Whether swiping Flow away from recent apps leaves a playing video or song going (#1468). */
    val keepPlayingAfterSwipe: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.KEEP_PLAYING_AFTER_SWIPE] ?: DEFAULT_KEEP_PLAYING_AFTER_SWIPE
            }

    suspend fun setKeepPlayingAfterSwipe(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.KEEP_PLAYING_AFTER_SWIPE] = enabled
        }
    }

    // Autoplay
    val autoplayEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.AUTOPLAY_ENABLED] ?: true
            }

    suspend fun setAutoplayEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.AUTOPLAY_ENABLED] = enabled
        }
    }

    /** A video the viewer opens loads and waits for play; what plays after it is the autoplay settings' call. */
    val startVideosPaused: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.START_VIDEOS_PAUSED] ?: false }

    suspend fun setStartVideosPaused(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.START_VIDEOS_PAUSED] = enabled
        }
    }

    /** A video the viewer opens goes straight to fullscreen; what plays after it stays where the viewer is. */
    val openVideosFullscreen: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.OPEN_VIDEOS_FULLSCREEN] ?: false }

    suspend fun setOpenVideosFullscreen(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.OPEN_VIDEOS_FULLSCREEN] = enabled
        }
    }

    /** With related videos off, whether the wide player's side pane rests on the comments, as last left there. */
    val sidePaneComments: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.SIDE_PANE_COMMENTS] ?: false }

    suspend fun setSidePaneComments(shown: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.SIDE_PANE_COMMENTS] = shown
        }
    }

    /** Turning the phone sideways enters fullscreen even while the system rotation lock is on. */
    val tiltFullscreenRotationLocked: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.TILT_FULLSCREEN_ROTATION_LOCKED] ?: false }

    suspend fun setTiltFullscreenRotationLocked(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.TILT_FULLSCREEN_ROTATION_LOCKED] = enabled
        }
    }

    /** Turning the phone looks around a 360 video (#1295). Dragging always does. */
    val sphericalMotionEnabled: Flow<Boolean> =
        context.devicePreferencesDataStore.data.map { it[DeviceKeys.SPHERICAL_MOTION_ENABLED] ?: true }

    suspend fun setSphericalMotionEnabled(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { it[DeviceKeys.SPHERICAL_MOTION_ENABLED] = enabled }
    }

    /** How far a drag turns a 360 video, as a multiple of Media3's own rate (#2001). */
    val sphericalDragSpeed: Flow<Float> =
        context.devicePreferencesDataStore.data.map { it[DeviceKeys.SPHERICAL_DRAG_SPEED] ?: DEFAULT_SPHERICAL_DRAG_SPEED }

    suspend fun setSphericalDragSpeed(speed: Float) {
        context.devicePreferencesDataStore.edit { it[DeviceKeys.SPHERICAL_DRAG_SPEED] = speed }
    }

    /** A Play button on headphones may start the last songs after Flow was closed. */
    val resumeFromHeadphones: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.RESUME_FROM_HEADPHONES] ?: true }

    suspend fun setResumeFromHeadphones(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.RESUME_FROM_HEADPHONES] = enabled
        }
    }

    // Music endless radio — its own switch, independent of the VIDEO autoplay toggles.
    val musicEndlessRadioEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.MUSIC_ENDLESS_RADIO_ENABLED] ?: true
            }

    suspend fun setMusicEndlessRadioEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MUSIC_ENDLESS_RADIO_ENABLED] = enabled
        }
    }

    val musicRadioSimilarMix: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.MUSIC_RADIO_SIMILAR_MIX] ?: true }

    suspend fun setMusicRadioSimilarMix(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MUSIC_RADIO_SIMILAR_MIX] = enabled
        }
    }

    // Autoplay for the playback queue (playlists / watch later) — independent of related-video autoplay.
    val queueAutoplayEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.QUEUE_AUTOPLAY_ENABLED] ?: true
            }

    suspend fun setQueueAutoplayEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.QUEUE_AUTOPLAY_ENABLED] = enabled
        }
    }

    val autoplayCountdownSeconds: Flow<Int> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                (preferences[Keys.AUTOPLAY_COUNTDOWN_SECONDS] ?: 0).coerceIn(0, 30)
            }

    suspend fun setAutoplayCountdownSeconds(seconds: Int) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.AUTOPLAY_COUNTDOWN_SECONDS] = seconds.coerceIn(0, 30)
        }
    }

    val showControlsWhileLoading: Flow<Boolean> =
        overlayPreferences.map { it.showControlsWhileLoading }.distinctUntilChanged()

    suspend fun setShowControlsWhileLoading(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.SHOW_CONTROLS_WHILE_LOADING] = enabled
        }
    }

    // Video Ambient Mode
    val videoAmbientModeEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.VIDEO_AMBIENT_MODE_ENABLED] ?: false
            }

    suspend fun setVideoAmbientModeEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.VIDEO_AMBIENT_MODE_ENABLED] = enabled
        }
    }

    val videoAmbientGlowEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.VIDEO_AMBIENT_GLOW_ENABLED] ?: false
            }

    suspend fun setVideoAmbientGlowEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.VIDEO_AMBIENT_GLOW_ENABLED] = enabled
        }
    }

    val videoAmbientImmersiveEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.VIDEO_AMBIENT_IMMERSIVE_ENABLED] ?: false
            }

    suspend fun setVideoAmbientImmersiveEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.VIDEO_AMBIENT_IMMERSIVE_ENABLED] = enabled
        }
    }

    val videoAmbientImmersiveScrollDim: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.VIDEO_AMBIENT_IMMERSIVE_SCROLL_DIM] ?: true
            }

    suspend fun setVideoAmbientImmersiveScrollDim(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.VIDEO_AMBIENT_IMMERSIVE_SCROLL_DIM] = enabled
        }
    }

    val videoAmbientGlowInBatterySaver: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.VIDEO_AMBIENT_GLOW_BATTERY_SAVER] ?: false
            }

    suspend fun setVideoAmbientGlowInBatterySaver(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.VIDEO_AMBIENT_GLOW_BATTERY_SAVER] = enabled
        }
    }

    /** Whether the ambient light follows the picture quickly instead of gliding (#2234). */
    val videoAmbientResponsive: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.VIDEO_AMBIENT_RESPONSIVE] ?: false
            }

    suspend fun setVideoAmbientResponsive(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.VIDEO_AMBIENT_RESPONSIVE] = enabled
        }
    }

    // Video Loop
    val videoLoopEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.VIDEO_LOOP_ENABLED] ?: false
            }

    suspend fun setVideoLoopEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.VIDEO_LOOP_ENABLED] = enabled
            if (enabled) {
                preferences[Keys.AUTOPLAY_ENABLED] = false
            }
        }
    }

    // Skip Silence
    val skipSilenceEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.SKIP_SILENCE_ENABLED] ?: false
            }

    suspend fun setSkipSilenceEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SKIP_SILENCE_ENABLED] = enabled
        }
    }

    /** Videos and Shorts are turned down to YouTube's loudness level, as on youtube.com (#1641). */
    val videoVolumeNormalizationEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.VIDEO_VOLUME_NORMALIZATION] ?: DEFAULT_VIDEO_VOLUME_NORMALIZATION }
            .distinctUntilChanged()

    suspend fun setVideoVolumeNormalizationEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.VIDEO_VOLUME_NORMALIZATION] = enabled
        }
    }

    /** Videos and Shorts play YouTube's dynamic-range-compressed copy of their audio when it has one. */
    val videoStableVolume: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.VIDEO_STABLE_VOLUME] ?: DEFAULT_VIDEO_STABLE_VOLUME }
            .distinctUntilChanged()

    suspend fun setVideoStableVolume(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.VIDEO_STABLE_VOLUME] = enabled
        }
    }

    // SponsorBlock
    val sponsorBlockEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.SPONSOR_BLOCK_ENABLED] ?: false
            }

    suspend fun setSponsorBlockEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SPONSOR_BLOCK_ENABLED] = enabled
        }
    }

    // DeArrow
    val deArrowEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.DEARROW_ENABLED] ?: false
            }

    suspend fun setDeArrowEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.DEARROW_ENABLED] = enabled
        }
    }

    val deArrowBadgeEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.DEARROW_BADGE_ENABLED] ?: false }

    suspend fun setDeArrowBadgeEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.DEARROW_BADGE_ENABLED] = enabled
        }
    }

    /** DeArrow's own default: a video with no thumbnail submission shows a frame from the video. */
    val deArrowRandomFrame: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.DEARROW_RANDOM_FRAME] ?: true }

    suspend fun setDeArrowRandomFrame(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.DEARROW_RANDOM_FRAME] = enabled
        }
    }

    /** Never load the uploader's thumbnail: DeArrow's, or else a frame YouTube takes from the video (#1633). */
    val deArrowThumbnailsOnly: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.DEARROW_THUMBNAILS_ONLY] ?: false }

    suspend fun setDeArrowThumbnailsOnly(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.DEARROW_THUMBNAILS_ONLY] = enabled
        }
    }

    /** Swap titles only and keep the uploader's thumbnail (#2841). */
    val deArrowTitlesOnly: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.DEARROW_TITLES_ONLY] ?: false }

    suspend fun setDeArrowTitlesOnly(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.DEARROW_TITLES_ONLY] = enabled
        }
    }

    // AI channel list
    val aiListBlockEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.AI_LIST_BLOCK_ENABLED] ?: false }

    suspend fun setAiListBlockEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.AI_LIST_BLOCK_ENABLED] = enabled
        }
    }

    val aiMusicBlockEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.AI_MUSIC_BLOCK_ENABLED] ?: false }

    suspend fun setAiMusicBlockEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.AI_MUSIC_BLOCK_ENABLED] = enabled
        }
    }

    val aiListWarnEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.AI_LIST_WARN_ENABLED] ?: false }

    suspend fun setAiListWarnEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.AI_LIST_WARN_ENABLED] = enabled
        }
    }

    /** The channels shown despite the AI list, as the JSON its repository writes. */
    val aiListAllowed: Flow<String?> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.AI_LIST_ALLOWED] }

    suspend fun updateAiListAllowed(transform: (String?) -> String) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.AI_LIST_ALLOWED] = transform(preferences[Keys.AI_LIST_ALLOWED])
        }
    }

    /** The custom list source as entered, URL then public key; both null means Flow's own mirror. */
    val aiListSource: Flow<Pair<String?, String?>> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.AI_LIST_SOURCE_URL] to preferences[DeviceKeys.AI_LIST_SOURCE_KEY] }
            .distinctUntilChanged()

    suspend fun setAiListSource(
        url: String?,
        key: String?,
    ) {
        context.devicePreferencesDataStore.edit { preferences ->
            if (url.isNullOrBlank()) preferences.remove(DeviceKeys.AI_LIST_SOURCE_URL) else preferences[DeviceKeys.AI_LIST_SOURCE_URL] = url
            if (key.isNullOrBlank()) preferences.remove(DeviceKeys.AI_LIST_SOURCE_KEY) else preferences[DeviceKeys.AI_LIST_SOURCE_KEY] = key
        }
    }

    val translationSettings: Flow<TranslationSettings> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                TranslationSettings(
                    useServer = preferences[DeviceKeys.TRANSLATION_USE_SERVER] ?: false,
                    serverType = TranslationServerType.fromKey(preferences[DeviceKeys.TRANSLATION_SERVER_TYPE]),
                    serverUrl = preferences[DeviceKeys.TRANSLATION_SERVER_URL],
                    apiKey = preferences[DeviceKeys.TRANSLATION_API_KEY],
                    target = preferences[DeviceKeys.TRANSLATION_TARGET].orEmpty(),
                )
            }.distinctUntilChanged()

    suspend fun setTranslationUseServer(useServer: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.TRANSLATION_USE_SERVER] = useServer
        }
    }

    /** Saving a server also switches Translate to it. */
    suspend fun setTranslationServer(
        type: TranslationServerType,
        url: String,
        apiKey: String?,
    ) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.TRANSLATION_SERVER_TYPE] = type.key
            preferences[DeviceKeys.TRANSLATION_SERVER_URL] = url
            if (apiKey.isNullOrBlank()) {
                preferences.remove(DeviceKeys.TRANSLATION_API_KEY)
            } else {
                preferences[DeviceKeys.TRANSLATION_API_KEY] =
                    apiKey.trim()
            }
            preferences[DeviceKeys.TRANSLATION_USE_SERVER] = true
        }
    }

    suspend fun setTranslationTarget(languageTag: String) {
        context.devicePreferencesDataStore.edit { preferences ->
            if (languageTag.isBlank()) {
                preferences.remove(DeviceKeys.TRANSLATION_TARGET)
            } else {
                preferences[DeviceKeys.TRANSLATION_TARGET] =
                    languageTag
            }
        }
    }

    val aiListReportEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.AI_LIST_REPORT_ENABLED] ?: false }

    suspend fun setAiListReportEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.AI_LIST_REPORT_ENABLED] = enabled
        }
    }

    /** The name AiSList shows beside this viewer's reports on its public leaderboard. */
    val aiListReportName: Flow<String> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.AI_LIST_REPORT_NAME].orEmpty() }

    suspend fun setAiListReportName(name: String) {
        context.playerPreferencesDataStore.edit { preferences ->
            if (name.isBlank()) preferences.remove(Keys.AI_LIST_REPORT_NAME) else preferences[Keys.AI_LIST_REPORT_NAME] = name.trim()
        }
    }

    // ========== NOTIFICATION PREFERENCES ==========

    val notificationsEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.NOTIFICATIONS_ENABLED] ?: true }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.NOTIFICATIONS_ENABLED] = enabled
        }
    }

    val notifNewVideosEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.NOTIF_NEW_VIDEOS_ENABLED] ?: true }

    suspend fun setNotifNewVideosEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.NOTIF_NEW_VIDEOS_ENABLED] = enabled
        }
    }

    val notifShortsEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.NOTIF_SHORTS_ENABLED] ?: true }

    suspend fun setNotifShortsEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.NOTIF_SHORTS_ENABLED] = enabled
        }
    }

    /** Alerts for streams and premieres when they are announced; off, they alert once, at their start (#3073). */
    val notifScheduledEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.NOTIF_SCHEDULED_ENABLED] ?: true }

    suspend fun setNotifScheduledEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.NOTIF_SCHEDULED_ENABLED] = enabled
        }
    }

    /** Channels whose bell leaves Shorts out (#3072). */
    val mutedShortsChannels: Flow<Set<String>> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.NOTIF_MUTED_SHORTS_CHANNELS].orEmpty() }

    suspend fun setChannelShortsMuted(
        channelId: String,
        muted: Boolean,
    ) {
        if (channelId.isBlank()) return
        context.playerPreferencesDataStore.edit { preferences ->
            val current = preferences[Keys.NOTIF_MUTED_SHORTS_CHANNELS].orEmpty()
            preferences[Keys.NOTIF_MUTED_SHORTS_CHANNELS] = if (muted) current + channelId else current - channelId
        }
    }

    /** Channels whose bell leaves streams out: scheduled, running and finished ones (#3072). */
    val mutedLiveChannels: Flow<Set<String>> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.NOTIF_MUTED_LIVE_CHANNELS].orEmpty() }

    suspend fun setChannelLiveMuted(
        channelId: String,
        muted: Boolean,
    ) {
        if (channelId.isBlank()) return
        context.playerPreferencesDataStore.edit { preferences ->
            val current = preferences[Keys.NOTIF_MUTED_LIVE_CHANNELS].orEmpty()
            preferences[Keys.NOTIF_MUTED_LIVE_CHANNELS] = if (muted) current + channelId else current - channelId
        }
    }

    val notifDownloadsEnabled: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.NOTIF_DOWNLOADS_ENABLED] ?: true }

    suspend fun setNotifDownloadsEnabled(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.NOTIF_DOWNLOADS_ENABLED] = enabled
        }
    }

    /** Picture-in-picture shows rewind and forward in place of background and next. */
    val pipSeekButtons: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.PIP_SEEK_BUTTONS] ?: false }

    suspend fun setPipSeekButtons(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.PIP_SEEK_BUTTONS] = enabled
        }
    }

    /** The video media card shows rewind and forward in place of previous and next. */
    val notificationSeekButtons: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.NOTIF_SEEK_BUTTONS] ?: false }

    suspend fun setNotificationSeekButtons(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.NOTIF_SEEK_BUTTONS] = enabled
        }
    }

    val videoNotificationButtons: Flow<NotificationButtonPair> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                NotificationButtonPair.parse(
                    preferences[DeviceKeys.NOTIF_VIDEO_BUTTONS],
                    allowed = NotificationButtonPair.forVideo,
                    default = NotificationButtonPair.videoDefault(),
                )
            }

    suspend fun setVideoNotificationButtons(buttons: NotificationButtonPair) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.NOTIF_VIDEO_BUTTONS] = buttons.name
        }
    }

    val musicNotificationButtons: Flow<NotificationButtonPair> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                NotificationButtonPair.parse(
                    preferences[DeviceKeys.NOTIF_MUSIC_BUTTONS],
                    allowed = NotificationButtonPair.entries,
                    default = NotificationButtonPair.musicDefault(),
                )
            }

    suspend fun setMusicNotificationButtons(buttons: NotificationButtonPair) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.NOTIF_MUSIC_BUTTONS] = buttons.name
        }
    }

    val notifRemindersEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.NOTIF_REMINDERS_ENABLED] ?: true }

    suspend fun setNotifRemindersEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.NOTIF_REMINDERS_ENABLED] = enabled
        }
    }

    val notifUpdatesEnabled: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.NOTIF_UPDATES_ENABLED] ?: true }

    suspend fun setNotifUpdatesEnabled(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.NOTIF_UPDATES_ENABLED] = enabled
        }
    }

    val updatePageOnLaunch: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.UPDATE_PAGE_ON_LAUNCH] ?: true }

    suspend fun setUpdatePageOnLaunch(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.UPDATE_PAGE_ON_LAUNCH] = enabled
        }
    }

    val notifGeneralEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.NOTIF_GENERAL_ENABLED] ?: true }

    suspend fun setNotifGeneralEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.NOTIF_GENERAL_ENABLED] = enabled
        }
    }

    // ========== OVERLAY CONTROLS PREFERENCES ==========

    val overlayCastEnabled: Flow<Boolean> =
        overlayPreferences.map { it.castEnabled }.distinctUntilChanged()

    suspend fun setOverlayCastEnabled(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.OVERLAY_CAST_ENABLED] = enabled
        }
    }

    val overlayAudioOnlyEnabled: Flow<Boolean> =
        overlayPreferences.map { it.audioOnlyEnabled }.distinctUntilChanged()

    suspend fun setOverlayAudioOnlyEnabled(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.OVERLAY_AUDIO_ONLY_ENABLED] = enabled
        }
    }

    val overlayCommentsEnabled: Flow<Boolean> =
        overlayPreferences.map { it.commentsEnabled }.distinctUntilChanged()

    suspend fun setOverlayCommentsEnabled(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.OVERLAY_COMMENTS_ENABLED] = enabled
        }
    }

    val overlayFullscreenActionsEnabled: Flow<Boolean> =
        overlayPreferences.map { it.fullscreenActionsEnabled }.distinctUntilChanged()

    suspend fun setOverlayFullscreenActionsEnabled(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.OVERLAY_FULLSCREEN_ACTIONS_ENABLED] = enabled
        }
    }

    val overlaySponsorBlockEnabled: Flow<Boolean> =
        overlayPreferences.map { it.sponsorBlockEnabled }.distinctUntilChanged()

    suspend fun setOverlaySponsorBlockEnabled(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.OVERLAY_SPONSORBLOCK_ENABLED] = enabled
        }
    }

    val overlayNextPrevEnabled: Flow<Boolean> =
        overlayPreferences.map { it.nextPrevButtonsEnabled }.distinctUntilChanged()

    suspend fun setOverlayNextPrevEnabled(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.OVERLAY_NEXT_PREV_ENABLED] = enabled
        }
    }

    val overlayCcEnabled: Flow<Boolean> =
        overlayPreferences.map { it.captionsEnabled }.distinctUntilChanged()

    suspend fun setOverlayCcEnabled(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.OVERLAY_CC_ENABLED] = enabled
        }
    }

    val overlayPipEnabled: Flow<Boolean> =
        overlayPreferences.map { it.pipEnabled }.distinctUntilChanged()

    suspend fun setOverlayPipEnabled(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.OVERLAY_PIP_ENABLED] = enabled
        }
    }

    val overlayAutoplayEnabled: Flow<Boolean> =
        overlayPreferences.map { it.autoplayEnabled }.distinctUntilChanged()

    suspend fun setOverlayAutoplayEnabled(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.OVERLAY_AUTOPLAY_ENABLED] = enabled
        }
    }

    val overlaySleepTimerEnabled: Flow<Boolean> =
        overlayPreferences.map { it.sleepTimerEnabled }.distinctUntilChanged()

    suspend fun setOverlaySleepTimerEnabled(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.OVERLAY_SLEEPTIMER_ENABLED] = enabled
        }
    }

    val overlaySaveFrameEnabled: Flow<Boolean> =
        overlayPreferences.map { it.saveFrameEnabled }.distinctUntilChanged()

    suspend fun setOverlaySaveFrameEnabled(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.OVERLAY_SAVE_FRAME_ENABLED] = enabled
        }
    }

    val overlayLockModeEnabled: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.OVERLAY_LOCK_MODE_ENABLED] ?: false }

    suspend fun setOverlayLockModeEnabled(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.OVERLAY_LOCK_MODE_ENABLED] = enabled
        }
    }

    val overlaySpeedIndicatorEnabled: Flow<Boolean> =
        overlayPreferences.map { it.speedIndicatorEnabled }.distinctUntilChanged()

    suspend fun setOverlaySpeedIndicatorEnabled(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.OVERLAY_SPEED_INDICATOR_ENABLED] = enabled
        }
    }

    val adaptivePlayerSizeEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.ADAPTIVE_PLAYER_SIZE_ENABLED] ?: true }

    suspend fun setAdaptivePlayerSizeEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.ADAPTIVE_PLAYER_SIZE_ENABLED] = enabled
        }
    }

    val playerScrollAwayEnabled: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.PLAYER_SCROLL_AWAY_ENABLED] ?: false }

    suspend fun setPlayerScrollAwayEnabled(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.PLAYER_SCROLL_AWAY_ENABLED] = enabled
        }
    }

    val portraitSeekbarPaddingMode: Flow<SeekbarPaddingMode> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                resolvePortraitSeekbarPaddingMode(preferences[DeviceKeys.PORTRAIT_SEEKBAR_PADDING_MODE])
            }

    suspend fun setPortraitSeekbarPaddingMode(mode: SeekbarPaddingMode) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.PORTRAIT_SEEKBAR_PADDING_MODE] = mode.name
        }
    }

    val portraitSeekbarCustomPaddingDp: Flow<Int> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                (preferences[DeviceKeys.PORTRAIT_SEEKBAR_CUSTOM_PADDING_DP] ?: DEFAULT_PORTRAIT_SEEKBAR_PADDING_DP)
                    .coerceIn(0, MAX_PORTRAIT_SEEKBAR_PADDING_DP)
            }

    suspend fun setPortraitSeekbarCustomPaddingDp(paddingDp: Int) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.PORTRAIT_SEEKBAR_CUSTOM_PADDING_DP] =
                paddingDp.coerceIn(0, MAX_PORTRAIT_SEEKBAR_PADDING_DP)
        }
    }

    val idleProgressBar: Flow<IdleProgressBar> =
        context.devicePreferencesDataStore.data
            .map { preferences -> resolveIdleProgressBar(preferences[DeviceKeys.PORTRAIT_IDLE_PROGRESS_BAR]) }

    suspend fun setIdleProgressBar(position: IdleProgressBar) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.PORTRAIT_IDLE_PROGRESS_BAR] = position.name
        }
    }

    val fullscreenSeekbarPaddingMode: Flow<SeekbarPaddingMode> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.FULLSCREEN_SEEKBAR_PADDING_MODE]
                    ?.let { storedMode -> runCatching { SeekbarPaddingMode.valueOf(storedMode) }.getOrNull() }
                    ?: SeekbarPaddingMode.DEFAULT
            }

    suspend fun setFullscreenSeekbarPaddingMode(mode: SeekbarPaddingMode) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.FULLSCREEN_SEEKBAR_PADDING_MODE] = mode.name
        }
    }

    val fullscreenSeekbarCustomPaddingDp: Flow<Int> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                (preferences[DeviceKeys.FULLSCREEN_SEEKBAR_CUSTOM_PADDING_DP] ?: DEFAULT_FULLSCREEN_SEEKBAR_PADDING_DP)
                    .coerceIn(0, MAX_FULLSCREEN_SEEKBAR_PADDING_DP)
            }

    suspend fun setFullscreenSeekbarCustomPaddingDp(paddingDp: Int) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.FULLSCREEN_SEEKBAR_CUSTOM_PADDING_DP] =
                paddingDp.coerceIn(0, MAX_FULLSCREEN_SEEKBAR_PADDING_DP)
        }
    }

    val fullscreenSidePanelWidth: Flow<FullscreenSidePanelWidth> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.FULLSCREEN_SIDE_PANEL_WIDTH]
                    ?.let { stored -> runCatching { FullscreenSidePanelWidth.valueOf(stored) }.getOrNull() }
                    ?: FullscreenSidePanelWidth.DEFAULT
            }

    suspend fun setFullscreenSidePanelWidth(width: FullscreenSidePanelWidth) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.FULLSCREEN_SIDE_PANEL_WIDTH] = width.name
        }
    }

    val fullscreenPictureSize: Flow<FullscreenPictureSize> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                resolveFullscreenPictureSize(
                    stored = preferences[DeviceKeys.FULLSCREEN_PICTURE_SIZE],
                    zoomToFill = preferences[DeviceKeys.FULLSCREEN_ZOOM_TO_FILL] ?: false,
                )
            }.distinctUntilChanged()

    suspend fun setFullscreenPictureSize(size: FullscreenPictureSize) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.FULLSCREEN_PICTURE_SIZE] = size.name
        }
    }

    /** The size a fullscreen video starts with: the one picked in Settings, or with Last used the one picked last. */
    val fullscreenStartSize: Flow<FullscreenPictureSize> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                fullscreenStartSize(
                    chosen =
                        resolveFullscreenPictureSize(
                            stored = preferences[DeviceKeys.FULLSCREEN_PICTURE_SIZE],
                            zoomToFill = preferences[DeviceKeys.FULLSCREEN_ZOOM_TO_FILL] ?: false,
                        ),
                    lastUsed = preferences[DeviceKeys.FULLSCREEN_LAST_PICTURE_SIZE],
                )
            }.distinctUntilChanged()

    suspend fun setFullscreenLastPictureSize(size: FullscreenPictureSize) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.FULLSCREEN_LAST_PICTURE_SIZE] = size.name
        }
    }

    val scrubPreviewStyle: Flow<ScrubPreviewStyle> =
        context.playerPreferencesDataStore.data
            .map { preferences -> resolveScrubPreviewStyle(preferences[Keys.SCRUB_PREVIEW_STYLE]) }

    suspend fun setScrubPreviewStyle(style: ScrubPreviewStyle) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SCRUB_PREVIEW_STYLE] = style.name
        }
    }

    val frameStepButtonsEnabled: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.FRAME_STEP_BUTTONS_ENABLED] ?: false }

    suspend fun setFrameStepButtonsEnabled(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.FRAME_STEP_BUTTONS_ENABLED] = enabled
        }
    }

    // Subtitles
    val subtitleStyle: Flow<SubtitleStyle> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                val bottomPadding = preferences[Keys.SUBTITLE_BOTTOM_PADDING] ?: SubtitleStyle.DEFAULT_BOTTOM_PADDING
                val fullscreenBottomPadding = preferences[Keys.SUBTITLE_FULLSCREEN_BOTTOM_PADDING] ?: bottomPadding
                SubtitleStyle(
                    fontSize = preferences[Keys.SUBTITLE_FONT_SIZE] ?: 14f,
                    textColor = Color(preferences[Keys.SUBTITLE_TEXT_COLOR] ?: Color.White.toArgb()),
                    backgroundColor =
                        Color(
                            preferences[Keys.SUBTITLE_BACKGROUND_COLOR]
                                ?: Color.Black.copy(alpha = 0.6f).toArgb(),
                        ),
                    windowColor = preferences[Keys.SUBTITLE_WINDOW_COLOR]?.let(::Color) ?: Color.Transparent,
                    edgeType =
                        preferences[Keys.SUBTITLE_EDGE_TYPE]
                            ?.let { stored -> SubtitleEdgeType.entries.firstOrNull { it.name == stored } }
                            ?: SubtitleEdgeType.NONE,
                    edgeColor = preferences[Keys.SUBTITLE_EDGE_COLOR]?.let(::Color) ?: Color.Black,
                    isBold = preferences[Keys.SUBTITLE_BOLD] ?: true,
                    bottomPadding = bottomPadding,
                    // Each starts at the value it would have used, so nobody's captions move until they set it.
                    fullscreenBottomPadding = fullscreenBottomPadding,
                    verticalFullscreenBottomPadding =
                        preferences[Keys.SUBTITLE_VERTICAL_FULLSCREEN_BOTTOM_PADDING] ?: fullscreenBottomPadding,
                    boxShape =
                        preferences[Keys.SUBTITLE_BOX_SHAPE]
                            ?.let { stored -> SubtitleBoxShape.entries.firstOrNull { it.name == stored } }
                            ?: SubtitleBoxShape.LINES,
                    cornerRadius = preferences[Keys.SUBTITLE_CORNER_RADIUS] ?: 0f,
                    borderWidth = preferences[Keys.SUBTITLE_BORDER_WIDTH] ?: 0f,
                    borderColor = preferences[Keys.SUBTITLE_BORDER_COLOR]?.let(::Color) ?: Color.White,
                    font =
                        preferences[Keys.SUBTITLE_FONT]
                            ?.let { stored -> SubtitleFont.entries.firstOrNull { it.name == stored } }
                            ?: SubtitleFont.APP,
                )
            }

    suspend fun setSubtitleStyle(style: SubtitleStyle) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SUBTITLE_FONT_SIZE] = style.fontSize
            preferences[Keys.SUBTITLE_TEXT_COLOR] = style.textColor.toArgb()
            preferences[Keys.SUBTITLE_BACKGROUND_COLOR] = style.backgroundColor.toArgb()
            preferences[Keys.SUBTITLE_BOLD] = style.isBold
            preferences[Keys.SUBTITLE_WINDOW_COLOR] = style.windowColor.toArgb()
            preferences[Keys.SUBTITLE_EDGE_TYPE] = style.edgeType.name
            preferences[Keys.SUBTITLE_EDGE_COLOR] = style.edgeColor.toArgb()
            preferences[Keys.SUBTITLE_BOTTOM_PADDING] = style.bottomPadding
            preferences[Keys.SUBTITLE_FULLSCREEN_BOTTOM_PADDING] = style.fullscreenBottomPadding
            preferences[Keys.SUBTITLE_VERTICAL_FULLSCREEN_BOTTOM_PADDING] = style.verticalFullscreenBottomPadding
            preferences[Keys.SUBTITLE_BOX_SHAPE] = style.boxShape.name
            preferences[Keys.SUBTITLE_CORNER_RADIUS] = style.cornerRadius
            preferences[Keys.SUBTITLE_BORDER_WIDTH] = style.borderWidth
            preferences[Keys.SUBTITLE_BORDER_COLOR] = style.borderColor.toArgb()
            preferences[Keys.SUBTITLE_FONT] = style.font.name
        }
    }

    // Audio Language Preference
    val preferredAudioLanguage: Flow<String> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.PREFERRED_AUDIO_LANGUAGE] ?: "original" // Default to original/native
            }

    suspend fun setPreferredAudioLanguage(language: String) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.PREFERRED_AUDIO_LANGUAGE] = language
        }
    }

    /**
     * Caption language the player reaches for, as a BCP-47 tag or
     * [CaptionTrackResolver.NO_PREFERRED_LANGUAGE]. Written from the player whenever a caption
     * track is picked, so turning captions off and on again returns to the same language.
     */
    val preferredSubtitleLanguage: Flow<String> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.PREFERRED_SUBTITLE_LANGUAGE] ?: CaptionTrackResolver.NO_PREFERRED_LANGUAGE
            }.distinctUntilChanged()

    suspend fun setPreferredSubtitleLanguage(language: String) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.PREFERRED_SUBTITLE_LANGUAGE] = language
        }
    }

    /**
     * Base language of the transcript track picked last, or
     * [CaptionTrackResolver.NO_PREFERRED_LANGUAGE]. Kept apart from the subtitle language, which
     * also decides which caption tracks load and when captions turn on.
     */
    val transcriptLanguage: Flow<String> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.TRANSCRIPT_LANGUAGE] ?: CaptionTrackResolver.NO_PREFERRED_LANGUAGE
            }.distinctUntilChanged()

    suspend fun setTranscriptLanguage(language: String) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.TRANSCRIPT_LANGUAGE] = language
        }
    }

    /**
     * Captions in Shorts: empty follows [autoEnableSubtitles] and [preferredSubtitleLanguage],
     * "off" keeps them off, anything else is the language picked last for a reel.
     */
    val shortsCaptions: Flow<String> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.SHORTS_CAPTIONS].orEmpty() }
            .distinctUntilChanged()

    suspend fun setShortsCaptions(choice: String) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.SHORTS_CAPTIONS] = choice
        }
    }

    /** Turn captions on by themselves whenever the preferred language is available. */
    val autoEnableSubtitles: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.AUTO_ENABLE_SUBTITLES] ?: false
            }.distinctUntilChanged()

    /** True only once the viewer switched automatic captions off; unset is not a choice. */
    val autoSubtitlesTurnedOff: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.AUTO_ENABLE_SUBTITLES] == false }
            .distinctUntilChanged()

    suspend fun setAutoEnableSubtitles(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.AUTO_ENABLE_SUBTITLES] = enabled
        }
    }

    // Playback speed
    val playbackSpeed: Flow<Float> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.PLAYBACK_SPEED] ?: 1.0f
            }

    suspend fun setPlaybackSpeed(speed: Float) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
            context.playerPreferencesDataStore.edit { preferences ->
                preferences[Keys.PLAYBACK_SPEED] = speed
            }
        }
    }

    val sleepTimerCloseAppOnExpiry: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.SLEEP_TIMER_CLOSE_APP_ON_EXPIRY] ?: false
            }

    suspend fun setSleepTimerCloseAppOnExpiry(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SLEEP_TIMER_CLOSE_APP_ON_EXPIRY] = enabled
        }
    }

    // Remember playback speed
    val rememberPlaybackSpeed: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.REMEMBER_PLAYBACK_SPEED] ?: false
            }

    suspend fun setRememberPlaybackSpeed(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.REMEMBER_PLAYBACK_SPEED] = enabled
        }
    }

    val hiddenMusicHomeShelves: Flow<Set<String>> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.HIDDEN_MUSIC_HOME_SHELVES].orEmpty() }
            .distinctUntilChanged()

    suspend fun setMusicHomeShelfHidden(
        shelf: String,
        hidden: Boolean,
    ) {
        context.playerPreferencesDataStore.edit { preferences ->
            val current = preferences[Keys.HIDDEN_MUSIC_HOME_SHELVES].orEmpty()
            preferences[Keys.HIDDEN_MUSIC_HOME_SHELVES] = if (hidden) current + shelf else current - shelf
        }
    }

    val hiddenLibrarySections: Flow<Set<String>> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.HIDDEN_LIBRARY_SECTIONS].orEmpty() }
            .distinctUntilChanged()

    suspend fun setLibrarySectionHidden(
        section: String,
        hidden: Boolean,
    ) {
        context.playerPreferencesDataStore.edit { preferences ->
            val current = preferences[Keys.HIDDEN_LIBRARY_SECTIONS].orEmpty()
            preferences[Keys.HIDDEN_LIBRARY_SECTIONS] = if (hidden) current + section else current - section
        }
    }

    /** The Everything, Videos or Music tab the recap was last left on. */
    val recapSource: Flow<String?> = context.playerPreferencesDataStore.data.map { preferences -> preferences[Keys.RECAP_SOURCE] }

    suspend fun setRecapSource(source: String) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.RECAP_SOURCE] = source
        }
    }

    val autoDownloadLikedMusic: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.AUTO_DOWNLOAD_LIKED_MUSIC] ?: false }
            .distinctUntilChanged()

    suspend fun setAutoDownloadLikedMusic(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.AUTO_DOWNLOAD_LIKED_MUSIC] = enabled
        }
    }

    val autoDownloadPlaylistAdditions: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.AUTO_DOWNLOAD_PLAYLIST_ADDITIONS] ?: false }
            .distinctUntilChanged()

    suspend fun setAutoDownloadPlaylistAdditions(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.AUTO_DOWNLOAD_PLAYLIST_ADDITIONS] = enabled
        }
    }

    /** Music videos start at 1x whatever speed would otherwise apply. */
    val musicAtNormalSpeed: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.MUSIC_AT_NORMAL_SPEED] ?: false }
            .distinctUntilChanged()

    suspend fun setMusicAtNormalSpeed(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MUSIC_AT_NORMAL_SPEED] = enabled
        }
    }

    /** The tallest picture the song and video switch plays, on this device. */
    val musicVideoQuality: Flow<MusicVideoQuality> =
        context.devicePreferencesDataStore.data
            .map { preferences -> resolveMusicVideoQuality(preferences[DeviceKeys.MUSIC_VIDEO_QUALITY]) }
            .distinctUntilChanged()

    suspend fun setMusicVideoQuality(quality: MusicVideoQuality) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.MUSIC_VIDEO_QUALITY] = quality.name
        }
    }

    val musicVideoSwitch: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.MUSIC_VIDEO_SWITCH] ?: false }
            .distinctUntilChanged()

    suspend fun setMusicVideoSwitch(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MUSIC_VIDEO_SWITCH] = enabled
        }
    }

    val pauseMusicWhenMuted: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.PAUSE_MUSIC_WHEN_MUTED] ?: false }
            .distinctUntilChanged()

    suspend fun setPauseMusicWhenMuted(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.PAUSE_MUSIC_WHEN_MUTED] = enabled
        }
    }

    val pauseVideoWhenMuted: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.PAUSE_VIDEO_WHEN_MUTED] ?: false }
            .distinctUntilChanged()

    suspend fun setPauseVideoWhenMuted(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.PAUSE_VIDEO_WHEN_MUTED] = enabled
        }
    }

    /** Seconds a video jumps back when it plays again after a pause; 0 turns it off (#2731). */
    val resumeRewindSeconds: Flow<Int> =
        context.devicePreferencesDataStore.data
            .map { preferences -> (preferences[DeviceKeys.RESUME_REWIND_SECONDS] ?: 0).coerceAtLeast(0) }
            .distinctUntilChanged()

    suspend fun setResumeRewindSeconds(seconds: Int) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.RESUME_REWIND_SECONDS] = seconds.coerceAtLeast(0)
        }
    }

    /** How long the pause must have lasted before [resumeRewindSeconds] applies. */
    val resumeRewindMinPauseSeconds: Flow<Int> =
        context.devicePreferencesDataStore.data
            .map { preferences -> (preferences[DeviceKeys.RESUME_REWIND_MIN_PAUSE_SECONDS] ?: 30).coerceAtLeast(0) }
            .distinctUntilChanged()

    suspend fun setResumeRewindMinPauseSeconds(seconds: Int) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.RESUME_REWIND_MIN_PAUSE_SECONDS] = seconds.coerceAtLeast(0)
        }
    }

    /** Whether a song blends into the next (#1675). Before the switch, a length above 0 seconds meant on. */
    val musicCrossfadeEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.MUSIC_CROSSFADE_ENABLED] ?: ((preferences[Keys.MUSIC_CROSSFADE_SECONDS] ?: 0) > 0)
            }.distinctUntilChanged()

    suspend fun setMusicCrossfadeEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MUSIC_CROSSFADE_ENABLED] = enabled
        }
    }

    /** How long a crossfade lasts, carried over from the length in seconds that settings saved before. */
    val musicCrossfadeMs: Flow<Int> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.MUSIC_CROSSFADE_MS]
                    ?: preferences[Keys.MUSIC_CROSSFADE_SECONDS]?.takeIf { it > 0 }?.times(MS_PER_CROSSFADE_SECOND)
                    ?: DEFAULT_CROSSFADE_MS
            }.distinctUntilChanged()

    suspend fun setMusicCrossfadeMs(ms: Int) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MUSIC_CROSSFADE_MS] = ms
        }
    }

    /** Tracks of one album play gapless even with crossfade on. */
    val musicCrossfadeKeepAlbums: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.MUSIC_CROSSFADE_KEEP_ALBUMS] ?: true }
            .distinctUntilChanged()

    suspend fun setMusicCrossfadeKeepAlbums(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MUSIC_CROSSFADE_KEEP_ALBUMS] = enabled
        }
    }

    /** Whether a song blends into the next when it ends by itself. */
    val musicCrossfadeOnAutoAdvance: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.MUSIC_CROSSFADE_AUTO_ADVANCE] ?: true }
            .distinctUntilChanged()

    suspend fun setMusicCrossfadeOnAutoAdvance(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MUSIC_CROSSFADE_AUTO_ADVANCE] = enabled
        }
    }

    /** Whether a song blends into the one the user skips to; off keeps Next immediate. */
    val musicCrossfadeOnManualSkip: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.MUSIC_CROSSFADE_MANUAL_SKIP] ?: true }
            .distinctUntilChanged()

    suspend fun setMusicCrossfadeOnManualSkip(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MUSIC_CROSSFADE_MANUAL_SKIP] = enabled
        }
    }

    /** Whether music fades out when paused and back in when played (#2552). */
    val musicPauseFadeEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.FADE_PAUSE_RESUME] ?: false }
            .distinctUntilChanged()

    suspend fun setMusicPauseFadeEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.FADE_PAUSE_RESUME] = enabled
        }
    }

    val musicPauseFadeMs: Flow<Int> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.FADE_PAUSE_RESUME_MS] ?: DEFAULT_PAUSE_FADE_MS }
            .distinctUntilChanged()

    suspend fun setMusicPauseFadeMs(ms: Int) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.FADE_PAUSE_RESUME_MS] = ms
        }
    }

    /** Whether a seek inside a song crossfades from the old position to the new one (#2775). */
    val musicSeekCrossfadeEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SEEK_CROSSFADE] ?: false }
            .distinctUntilChanged()

    suspend fun setMusicSeekCrossfadeEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SEEK_CROSSFADE] = enabled
        }
    }

    val musicSeekCrossfadeMs: Flow<Int> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SEEK_CROSSFADE_MS] ?: DEFAULT_SEEK_CROSSFADE_MS }
            .distinctUntilChanged()

    suspend fun setMusicSeekCrossfadeMs(ms: Int) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SEEK_CROSSFADE_MS] = ms
        }
    }

    /** A pause between songs, 0 for none (#2291). */
    val musicTrackGapMs: Flow<Int> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.MUSIC_TRACK_GAP_MS] ?: 0 }
            .distinctUntilChanged()

    suspend fun setMusicTrackGapMs(ms: Int) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MUSIC_TRACK_GAP_MS] = ms
        }
    }

    /** Songs of one album played in order skip the pause between songs. */
    val musicTrackGapKeepAlbums: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.MUSIC_TRACK_GAP_KEEP_ALBUMS] ?: true }
            .distinctUntilChanged()

    suspend fun setMusicTrackGapKeepAlbums(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MUSIC_TRACK_GAP_KEEP_ALBUMS] = enabled
        }
    }

    /** How the two songs' volumes move during a crossfade. */
    val musicCrossfadeCurve: Flow<CrossfadeCurve> =
        context.playerPreferencesDataStore.data
            .map { preferences -> CrossfadeCurve.fromString(preferences[Keys.MUSIC_CROSSFADE_CURVE]) }
            .distinctUntilChanged()

    suspend fun setMusicCrossfadeCurve(curve: CrossfadeCurve) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MUSIC_CROSSFADE_CURVE] = curve.name
        }
    }

    val musicPodcasts: Flow<MusicPodcasts> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences.musicPodcasts() }
            .distinctUntilChanged()

    suspend fun updateMusicPodcasts(change: (MusicPodcasts) -> MusicPodcasts) {
        context.playerPreferencesDataStore.edit { preferences ->
            val current = preferences.musicPodcasts()
            val next = change(current)
            if (next != current) preferences[Keys.MUSIC_PODCASTS] = ReminderJson.encodeToString(MusicPodcasts.serializer(), next)
        }
    }

    private fun Preferences.musicPodcasts(): MusicPodcasts =
        this[Keys.MUSIC_PODCASTS]
            ?.let { runCatching { ReminderJson.decodeFromString(MusicPodcasts.serializer(), it) }.getOrNull() }
            ?: MusicPodcasts()

    /** Long tracks other than podcast episodes, which always do, pick up where they stopped when played again. */
    val musicResumeLongTracks: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.MUSIC_RESUME_LONG_TRACKS] ?: false }
            .distinctUntilChanged()

    suspend fun setMusicResumeLongTracks(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MUSIC_RESUME_LONG_TRACKS] = enabled
        }
    }

    // Both switches replace the one music_side_swipes switch (#2517), so each starts from its value.

    /** Vertical swipes on the music player's left third change the speed. */
    val musicSpeedSwipe: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.MUSIC_SPEED_SWIPE] ?: preferences[DeviceKeys.MUSIC_SIDE_SWIPES] ?: false }
            .distinctUntilChanged()

    suspend fun setMusicSpeedSwipe(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.MUSIC_SPEED_SWIPE] = enabled
        }
    }

    /** Vertical swipes on the music player's right third change the volume. */
    val musicVolumeSwipe: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.MUSIC_VOLUME_SWIPE] ?: preferences[DeviceKeys.MUSIC_SIDE_SWIPES] ?: false }
            .distinctUntilChanged()

    suspend fun setMusicVolumeSwipe(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.MUSIC_VOLUME_SWIPE] = enabled
        }
    }

    /** Whether a player with the cover and controls opens over the lock screen when the screen turns off during music. */
    val lockScreenPlayer: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.LOCK_SCREEN_PLAYER] ?: false }
            .distinctUntilChanged()

    suspend fun setLockScreenPlayer(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.LOCK_SCREEN_PLAYER] = enabled
        }
    }

    /** The app lock, for the whole device: a profile switch must not be a way past it. */
    val appLockSettings: Flow<AppLockSettings> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                AppLockSettings(
                    enabled = preferences[DeviceKeys.APP_LOCK_ENABLED] ?: false,
                    delayMinutes = preferences[DeviceKeys.APP_LOCK_DELAY_MINUTES] ?: DEFAULT_APP_LOCK_DELAY_MINUTES,
                    hideInRecents = preferences[DeviceKeys.APP_LOCK_HIDE_IN_RECENTS] ?: false,
                )
            }.distinctUntilChanged()

    suspend fun setAppLockEnabled(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.APP_LOCK_ENABLED] = enabled
        }
    }

    suspend fun setAppLockDelayMinutes(minutes: Int) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.APP_LOCK_DELAY_MINUTES] = minutes
        }
    }

    suspend fun setAppLockHideInRecents(hide: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.APP_LOCK_HIDE_IN_RECENTS] = hide
        }
    }

    /** The music player's repeat mode, as Media3's own Player.REPEAT_MODE_* value. */
    val musicRepeatMode: Flow<Int> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.MUSIC_REPEAT_MODE] ?: 0 }
            .distinctUntilChanged()

    suspend fun setMusicRepeatMode(mode: Int) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MUSIC_REPEAT_MODE] = mode
        }
    }

    val animatedArtwork: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.ANIMATED_ARTWORK] ?: false }
            .distinctUntilChanged()

    suspend fun setAnimatedArtwork(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.ANIMATED_ARTWORK] = enabled
        }
    }

    /**
     * The animated artwork sources in the order they are asked, each on or off. Until the list is first saved it
     * is read from the single source choice, Canvas-first and music video switches it replaced.
     */
    val animatedArtworkSources: Flow<List<RankedArtworkSource>> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                ArtworkSourceOrder.resolve(
                    stored = preferences[Keys.ANIMATED_ARTWORK_SOURCES],
                    legacySource = preferences[Keys.ANIMATED_ARTWORK_SOURCE],
                    legacyCanvasFirst = preferences[Keys.ANIMATED_ARTWORK_CANVAS_FIRST] ?: false,
                    legacyMusicVideo = preferences[Keys.ANIMATED_ARTWORK_MUSIC_VIDEO] ?: false,
                )
            }.distinctUntilChanged()

    suspend fun setAnimatedArtworkSources(sources: List<RankedArtworkSource>) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.ANIMATED_ARTWORK_SOURCES] = ArtworkSourceOrder.encode(sources)
        }
    }

    /** How a music video plays as animated artwork: its quality, and short clips or the whole video. */
    val musicVideoArtworkOptions: Flow<MusicVideoArtworkOptions> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                MusicVideoArtworkOptions(
                    quality = resolveMusicVideoArtworkQuality(preferences[Keys.ANIMATED_ARTWORK_VIDEO_QUALITY]),
                    length = resolveMusicVideoArtworkLength(preferences[Keys.ANIMATED_ARTWORK_VIDEO_LENGTH]),
                )
            }.distinctUntilChanged()

    suspend fun setMusicVideoArtworkQuality(quality: MusicVideoArtworkQuality) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.ANIMATED_ARTWORK_VIDEO_QUALITY] = quality.name
        }
    }

    suspend fun setMusicVideoArtworkLength(length: MusicVideoArtworkLength) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.ANIMATED_ARTWORK_VIDEO_LENGTH] = length.name
        }
    }

    val animatedArtworkWifiOnly: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.ANIMATED_ARTWORK_WIFI_ONLY] ?: true }
            .distinctUntilChanged()

    suspend fun setAnimatedArtworkWifiOnly(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.ANIMATED_ARTWORK_WIFI_ONLY] = enabled
        }
    }

    val animatedArtworkQuality: Flow<ArtworkLoopQuality> =
        context.devicePreferencesDataStore.data
            .map { preferences -> resolveArtworkLoopQuality(preferences[DeviceKeys.ANIMATED_ARTWORK_QUALITY]) }
            .distinctUntilChanged()

    suspend fun setAnimatedArtworkQuality(quality: ArtworkLoopQuality) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.ANIMATED_ARTWORK_QUALITY] = quality.name
        }
    }

    val speedPerChannel: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SPEED_PER_CHANNEL] ?: false }
            .distinctUntilChanged()

    suspend fun setSpeedPerChannel(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SPEED_PER_CHANNEL] = enabled
        }
    }

    suspend fun channelPlaybackSpeed(channelId: String): Float? =
        context.playerPreferencesDataStore.data
            .first()[Keys.CHANNEL_PLAYBACK_SPEEDS]
            .orEmpty()
            .firstOrNull { it.startsWith("$channelId$CHANNEL_SPEED_SEPARATOR") }
            ?.substringAfter(CHANNEL_SPEED_SEPARATOR)
            ?.toFloatOrNull()

    suspend fun setChannelPlaybackSpeed(
        channelId: String,
        speed: Float,
    ) {
        withContext(kotlinx.coroutines.NonCancellable) {
            context.playerPreferencesDataStore.edit { preferences ->
                val others =
                    preferences[Keys.CHANNEL_PLAYBACK_SPEEDS]
                        .orEmpty()
                        .filterNot { it.startsWith("$channelId$CHANNEL_SPEED_SEPARATOR") }
                preferences[Keys.CHANNEL_PLAYBACK_SPEEDS] = others.toSet() + "$channelId$CHANNEL_SPEED_SEPARATOR$speed"
            }
        }
    }

    // Subscription check interval (default: 360 minutes / 6 hours)
    val subscriptionCheckIntervalMinutes: Flow<Int> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.SUBSCRIPTION_CHECK_INTERVAL_MINUTES] ?: 360
            }

    suspend fun setSubscriptionCheckIntervalMinutes(minutes: Int) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SUBSCRIPTION_CHECK_INTERVAL_MINUTES] = minutes
        }
    }

    // Custom playback speeds
    val customSpeedsEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.CUSTOM_SPEEDS_ENABLED] ?: false
            }

    suspend fun setCustomSpeedsEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.CUSTOM_SPEEDS_ENABLED] = enabled
        }
    }

    val customSpeedPresets: Flow<String> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.CUSTOM_SPEED_PRESETS] ?: ""
            }

    suspend fun setCustomSpeedPresets(presets: String) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.CUSTOM_SPEED_PRESETS] = presets
        }
    }

    val speedSliderEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.SPEED_SLIDER_ENABLED] ?: false
            }

    suspend fun setSpeedSliderEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SPEED_SLIDER_ENABLED] = enabled
        }
    }

    val longPressPlaybackSpeed: Flow<Float> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                (preferences[DeviceKeys.LONG_PRESS_PLAYBACK_SPEED] ?: 2.0f)
                    .let { if (it <= 0f) 0f else it.coerceIn(0.1f, 4.0f) }
            }

    suspend fun setLongPressPlaybackSpeed(speed: Float) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.LONG_PRESS_PLAYBACK_SPEED] =
                if (speed <= 0f) 0f else speed.coerceIn(0.1f, 4.0f)
        }
    }

    val speedSwipeSide: Flow<SpeedSwipeSide> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.SPEED_SWIPE_SIDE]
                    ?.let { stored -> runCatching { SpeedSwipeSide.valueOf(stored) }.getOrNull() }
                    ?: SpeedSwipeSide.OFF
            }

    val audioBarTap: Flow<AudioBarTap> =
        context.devicePreferencesDataStore.data
            .map { preferences -> AudioBarTap.fromStored(preferences[DeviceKeys.AUDIO_BAR_TAP]) }

    suspend fun setAudioBarTap(tap: AudioBarTap) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.AUDIO_BAR_TAP] = tap.name
        }
    }

    suspend fun setSpeedSwipeSide(side: SpeedSwipeSide) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.SPEED_SWIPE_SIDE] = side.name
        }
    }

    val speedSwipeStep: Flow<Float> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.SPEED_SWIPE_STEP]?.takeIf { it in SPEED_SWIPE_STEPS } ?: DEFAULT_SPEED_SWIPE_STEP
            }

    suspend fun setSpeedSwipeStep(step: Float) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.SPEED_SWIPE_STEP] = step.takeIf { it in SPEED_SWIPE_STEPS } ?: DEFAULT_SPEED_SWIPE_STEP
        }
    }

    /** A two-finger vertical swipe in fullscreen changes the speed, leaving both screen halves to brightness and volume. */
    val twoFingerSpeedSwipe: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.TWO_FINGER_SPEED_SWIPE] ?: false }

    suspend fun setTwoFingerSpeedSwipe(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.TWO_FINGER_SPEED_SWIPE] = enabled
        }
    }

    val pinchZoomMode: Flow<PinchZoomMode> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.PINCH_ZOOM_MODE]
                    ?.let { stored -> runCatching { PinchZoomMode.valueOf(stored) }.getOrNull() }
                    ?: PinchZoomMode.ZOOM_IN_OUT
            }

    suspend fun setPinchZoomMode(mode: PinchZoomMode) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.PINCH_ZOOM_MODE] = mode.name
        }
    }

    /** How quickly the video and music players settle when they open or close (#2068). */
    val playerSheetSpeed: Flow<PlayerSheetSpeed> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.PLAYER_SHEET_SPEED]
                    ?.let { stored -> runCatching { PlayerSheetSpeed.valueOf(stored) }.getOrNull() }
                    ?: PlayerSheetSpeed.STANDARD
            }

    suspend fun setPlayerSheetSpeed(speed: PlayerSheetSpeed) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.PLAYER_SHEET_SPEED] = speed.name
        }
    }

    /** A sideways slide during a press-and-hold steps the held speed. */
    val holdSpeedSlide: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.HOLD_SPEED_SLIDE] ?: true }

    suspend fun setHoldSpeedSlide(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.HOLD_SPEED_SLIDE] = enabled
        }
    }

    // Subscriptions feed view mode
    val subsFullWidthView: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                screenLayoutFlag(preferences[Keys.SUBS_FULL_WIDTH_VIEW], preferences[Keys.HOME_VIEW_MODE], flagMeansList = false)
            }

    suspend fun setSubsFullWidthView(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SUBS_FULL_WIDTH_VIEW] = enabled
        }
    }

    // Subscriptions channel sort mode (persisted as the enum name)
    val subsSortMode: Flow<String> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SUBS_SORT_MODE] ?: "" }

    suspend fun setSubsSortMode(mode: String) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SUBS_SORT_MODE] = mode
        }
    }

    val selectedSubscriptionGroup: Flow<String?> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SUBS_SELECTED_GROUP]?.takeIf { it.isNotBlank() } }

    suspend fun setSelectedSubscriptionGroup(groupName: String?) {
        context.playerPreferencesDataStore.edit { preferences ->
            if (groupName.isNullOrBlank()) {
                preferences.remove(Keys.SUBS_SELECTED_GROUP)
            } else {
                preferences[Keys.SUBS_SELECTED_GROUP] = groupName
            }
        }
    }

    /** Off takes channel groups out of Subscriptions without deleting them; the feed then covers every channel. */
    val subscriptionGroupsEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SUBS_GROUPS_ENABLED] ?: true }

    suspend fun setSubscriptionGroupsEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences -> preferences[Keys.SUBS_GROUPS_ENABLED] = enabled }
    }

    val subscriptionUngroupedEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SUBS_UNGROUPED_ENABLED] ?: false }

    suspend fun setSubscriptionUngroupedEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences -> preferences[Keys.SUBS_UNGROUPED_ENABLED] = enabled }
    }

    /** Ungrouped's index among the group chips; -1 keeps it after every group. */
    val subscriptionUngroupedPosition: Flow<Int> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SUBS_UNGROUPED_POSITION] ?: -1 }

    suspend fun setSubscriptionUngroupedPosition(position: Int) {
        context.playerPreferencesDataStore.edit { preferences -> preferences[Keys.SUBS_UNGROUPED_POSITION] = position }
    }

    val subscriptionPostsChip: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SUBS_POSTS_CHIP] ?: true }

    suspend fun setSubscriptionPostsChip(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences -> preferences[Keys.SUBS_POSTS_CHIP] = enabled }
    }

    val subscriptionAllChip: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SUBS_ALL_CHIP] ?: true }

    suspend fun setSubscriptionAllChip(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences -> preferences[Keys.SUBS_ALL_CHIP] = enabled }
    }

    /** Group names whose chip is hidden; their channels are left out of All and its refreshes (#1387). */
    val subscriptionHiddenGroups: Flow<Set<String>> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SUBS_HIDDEN_GROUPS].orEmpty() }

    /** Group names that keep their chip but whose channels All leaves out (#1387). */
    val subscriptionGroupsOutOfAll: Flow<Set<String>> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SUBS_GROUPS_OUT_OF_ALL].orEmpty() }

    suspend fun setSubscriptionGroupHidden(
        name: String,
        hidden: Boolean,
    ) = editGroupNames(Keys.SUBS_HIDDEN_GROUPS) { if (hidden) it + name else it - name }

    suspend fun setSubscriptionGroupInAll(
        name: String,
        inAll: Boolean,
    ) = editGroupNames(Keys.SUBS_GROUPS_OUT_OF_ALL) { if (inAll) it - name else it + name }

    /** Carries a group's hidden and out-of-All flags over to [newName], or drops them when [newName] is null. */
    suspend fun moveSubscriptionGroupFlags(
        oldName: String,
        newName: String?,
    ) {
        context.playerPreferencesDataStore.edit { preferences ->
            listOf(Keys.SUBS_HIDDEN_GROUPS, Keys.SUBS_GROUPS_OUT_OF_ALL).forEach { key ->
                val names = preferences[key].orEmpty()
                if (oldName in names) preferences[key] = names - oldName + listOfNotNull(newName)
            }
        }
    }

    private suspend fun editGroupNames(
        key: Preferences.Key<Set<String>>,
        change: (Set<String>) -> Set<String>,
    ) {
        context.playerPreferencesDataStore.edit { preferences -> preferences[key] = change(preferences[key].orEmpty()) }
    }

    /** Pinned channel ids in pin order, comma separated. */
    val subscriptionPinnedChannels: Flow<String> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SUBS_PINNED_CHANNELS].orEmpty() }

    suspend fun setSubscriptionPinnedChannels(stored: String) {
        context.playerPreferencesDataStore.edit { preferences -> preferences[Keys.SUBS_PINNED_CHANNELS] = stored }
    }

    /** When each subscribed channel's page was last opened, for the Quick access dots (#1755). */
    val subscriptionChannelSeenAt: Flow<String> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SUBS_CHANNEL_SEEN_AT].orEmpty() }

    suspend fun updateSubscriptionChannelSeenAt(transform: (String) -> String) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SUBS_CHANNEL_SEEN_AT] = transform(preferences[Keys.SUBS_CHANNEL_SEEN_AT].orEmpty())
        }
    }

    /** Uploads before this time never get a Quick access dot; 0 until the dots first run. */
    val subscriptionNewVideosSince: Flow<Long> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SUBS_NEW_VIDEOS_SINCE] ?: 0L }

    /** Starts the dots at [now] on their first run, so channels don't all light up at once after the update. */
    suspend fun startSubscriptionNewVideosSince(now: Long) {
        context.playerPreferencesDataStore.edit { preferences ->
            if (preferences[Keys.SUBS_NEW_VIDEOS_SINCE] == null) preferences[Keys.SUBS_NEW_VIDEOS_SINCE] = now
        }
    }

    val subscriptionRefreshOnStartup: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SUBS_REFRESH_ON_STARTUP] ?: false }

    suspend fun setSubscriptionRefreshOnStartup(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SUBS_REFRESH_ON_STARTUP] = enabled
        }
    }

    /** Off: Subscriptions refreshes only on a pull, a tab tap or Retry, and new uploads wait behind New videos (#2574). */
    val subscriptionRefreshWhenOpened: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SUBS_REFRESH_WHEN_OPENED] ?: true }

    suspend fun setSubscriptionRefreshWhenOpened(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SUBS_REFRESH_WHEN_OPENED] = enabled
        }
    }

    val subscriptionLastRefreshTime: Flow<Long> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SUBS_LAST_REFRESH_TIME] ?: 0L }

    val subscriptionLastRefreshedCount: Flow<Int> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SUBS_LAST_REFRESHED_COUNT] ?: 0 }

    val showChannelGroupBadges: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SHOW_CHANNEL_GROUP_BADGES] ?: false }

    suspend fun setShowChannelGroupBadges(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SHOW_CHANNEL_GROUP_BADGES] = enabled
        }
    }

    val subscriptionShowCheckedVideoCount: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SUBS_SHOW_CHECKED_VIDEO_COUNT] ?: true }

    suspend fun setSubscriptionShowCheckedVideoCount(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SUBS_SHOW_CHECKED_VIDEO_COUNT] = enabled
        }
    }

    /** Where the inbox starts listing feed uploads: [initial] on first use, kept from then on. */
    suspend fun inboxFeedSince(initial: Long): Long {
        context.playerPreferencesDataStore.data
            .first()[Keys.INBOX_FEED_SINCE]
            ?.let { return it }
        var since = initial
        context.playerPreferencesDataStore.edit { preferences ->
            since = preferences[Keys.INBOX_FEED_SINCE] ?: initial.also { preferences[Keys.INBOX_FEED_SINCE] = it }
        }
        return since
    }

    /** Which followed channels the inbox lists new uploads from; the phone notifications always follow the bell. */
    val inboxSource: Flow<InboxSource> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.INBOX_SOURCE]
                    ?.let { stored -> InboxSource.entries.firstOrNull { it.name == stored } }
                    ?: InboxSource.ALL
            }.distinctUntilChanged()

    suspend fun setInboxSource(source: InboxSource) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.INBOX_SOURCE] = source.name
        }
    }

    suspend fun setSubscriptionLastRefresh(
        timeMillis: Long,
        count: Int,
    ) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SUBS_LAST_REFRESH_TIME] = timeMillis
            preferences[Keys.SUBS_LAST_REFRESHED_COUNT] = count
        }
    }

    // ── Donation / support prompt ───────────────────────────────────────────
    val donationFirstLaunchTime: Flow<Long> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.DONATION_FIRST_LAUNCH_TIME] ?: 0L }

    val donationPromptLastShownTime: Flow<Long> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.DONATION_PROMPT_LAST_SHOWN] ?: 0L }

    val donationPromptDisabled: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.DONATION_PROMPT_DISABLED] ?: false }

    suspend fun setDonationFirstLaunchTime(timeMillis: Long) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.DONATION_FIRST_LAUNCH_TIME] = timeMillis
        }
    }

    suspend fun setDonationPromptShown(timeMillis: Long) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.DONATION_PROMPT_LAST_SHOWN] = timeMillis
        }
    }

    suspend fun setDonationPromptDisabled(disabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.DONATION_PROMPT_DISABLED] = disabled
        }
    }

    val navTabOrder: Flow<List<Int>> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.NAV_TAB_ORDER]
                    ?.split(",")
                    ?.mapNotNull { it.toIntOrNull() }
                    ?.takeIf { it.isNotEmpty() }
                    ?: DEFAULT_NAV_TAB_ORDER
            }

    suspend fun setNavTabOrder(order: List<Int>) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.NAV_TAB_ORDER] = order.distinct().joinToString(",")
        }
    }

    val defaultNavTabIndex: Flow<Int> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.DEFAULT_NAV_TAB_INDEX] ?: 0 }

    suspend fun setDefaultNavTabIndex(index: Int) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.DEFAULT_NAV_TAB_INDEX] = index
        }
    }

    val commentsPreviewEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.COMMENTS_PREVIEW_ENABLED] ?: true }

    suspend fun setCommentsPreviewEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.COMMENTS_PREVIEW_ENABLED] = enabled
        }
    }

    val commentProfileTap: Flow<CommentProfileTap> =
        context.playerPreferencesDataStore.data
            .map { preferences -> CommentProfileTap.fromStored(preferences[Keys.COMMENT_PROFILE_TAP]) }
            .distinctUntilChanged()

    suspend fun setCommentProfileTap(value: CommentProfileTap) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.COMMENT_PROFILE_TAP] = value.name
        }
    }

    val commentGifsEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.COMMENT_GIFS_ENABLED] ?: true }
            .distinctUntilChanged()

    suspend fun setCommentGifsEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.COMMENT_GIFS_ENABLED] = enabled
        }
    }

    val commentGifsWifiOnly: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.COMMENT_GIFS_WIFI_ONLY] ?: false }
            .distinctUntilChanged()

    suspend fun setCommentGifsWifiOnly(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.COMMENT_GIFS_WIFI_ONLY] = enabled
        }
    }

    val timedCommentsFollow: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.TIMED_COMMENTS_FOLLOW] ?: true }

    suspend fun setTimedCommentsFollow(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.TIMED_COMMENTS_FOLLOW] = enabled
        }
    }

    val commentsEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.COMMENTS_ENABLED] ?: true }

    suspend fun setCommentsEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.COMMENTS_ENABLED] = enabled
        }
    }

    val liveChatEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.LIVE_CHAT_ENABLED] ?: true }
            .distinctUntilChanged()

    suspend fun setLiveChatEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.LIVE_CHAT_ENABLED] = enabled
        }
    }

    val liveChatInBackground: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.LIVE_CHAT_IN_BACKGROUND] ?: false }
            .distinctUntilChanged()

    suspend fun setLiveChatInBackground(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.LIVE_CHAT_IN_BACKGROUND] = enabled
        }
    }

    val subscriptionShowVideos: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SUBSCRIPTION_SHOW_VIDEOS] ?: true }

    suspend fun setSubscriptionShowVideos(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SUBSCRIPTION_SHOW_VIDEOS] = enabled
        }
    }

    val subscriptionShowShorts: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SUBSCRIPTION_SHOW_SHORTS] ?: true }

    val effectiveSubscriptionShowShorts: Flow<Boolean> =
        combine(shortsContentEnabled, subscriptionShowShorts) { master, own -> master && own }

    suspend fun setSubscriptionShowShorts(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SUBSCRIPTION_SHOW_SHORTS] = enabled
        }
    }

    val subscriptionShowLive: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SUBSCRIPTION_SHOW_LIVE] ?: true }

    suspend fun setSubscriptionShowLive(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SUBSCRIPTION_SHOW_LIVE] = enabled
        }
    }

    val subscriptionShowUpcoming: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SUBSCRIPTION_SHOW_UPCOMING] ?: true }

    suspend fun setSubscriptionShowUpcoming(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SUBSCRIPTION_SHOW_UPCOMING] = enabled
        }
    }

    // PiP Preferences
    val autoPipEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.AUTO_PIP_ENABLED] ?: true
            }

    suspend fun setAutoPipEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.AUTO_PIP_ENABLED] = enabled
        }
    }

    val manualPipButtonEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.MANUAL_PIP_BUTTON_ENABLED] ?: true // Default ON
            }

    suspend fun setManualPipButtonEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MANUAL_PIP_BUTTON_ENABLED] = enabled
        }
    }

    // Content filtering
    val hideWatchedVideosFromHome: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                resolveMigratedHideWatchedPreference(
                    splitValue = preferences[Keys.HIDE_WATCHED_HOME_FEED],
                    legacyValue = preferences[Keys.HIDE_WATCHED_VIDEOS],
                )
            }

    suspend fun setHideWatchedVideosFromHome(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.HIDE_WATCHED_HOME_FEED] = enabled
        }
    }

    val hideWatchedVideosFromSubscriptions: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                resolveMigratedHideWatchedPreference(
                    splitValue = preferences[Keys.HIDE_WATCHED_SUBSCRIPTIONS],
                    legacyValue = preferences[Keys.HIDE_WATCHED_VIDEOS],
                )
            }

    suspend fun setHideWatchedVideosFromSubscriptions(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.HIDE_WATCHED_SUBSCRIPTIONS] = enabled
        }
    }

    /** Watched Shorts leave the Home and Subscriptions shelves and every Shorts queue, whatever the video settings say. */
    val hideWatchedShorts: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.HIDE_WATCHED_SHORTS] ?: true }

    suspend fun setHideWatchedShorts(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.HIDE_WATCHED_SHORTS] = enabled
        }
    }

    /** Watched videos leave the suggestions under the player, and with them autoplay and the queue. */
    val hideWatchedSuggestions: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.HIDE_WATCHED_SUGGESTIONS] ?: false }

    suspend fun setHideWatchedSuggestions(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.HIDE_WATCHED_SUGGESTIONS] = enabled
        }
    }

    // Defaults to ALMOST_FINISHED so long videos only disappear in their final minute instead of at a flat 90%.
    val watchedThreshold: Flow<WatchedThreshold> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                runCatching { WatchedThreshold.valueOf(preferences[Keys.WATCHED_THRESHOLD] ?: WatchedThreshold.ALMOST_FINISHED.name) }
                    .getOrDefault(WatchedThreshold.ALMOST_FINISHED)
            }

    suspend fun setWatchedThreshold(threshold: WatchedThreshold) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.WATCHED_THRESHOLD] = threshold.name
        }
    }

    /** Rows from a YouTube history import count as watched, though Takeout doesn't say how far they were watched (#2060). */
    val countImportedAsWatched: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.COUNT_IMPORTED_AS_WATCHED] ?: false }

    suspend fun setCountImportedAsWatched(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.COUNT_IMPORTED_AS_WATCHED] = enabled
        }
    }

    /** What a video link shared to Flow from another app does; links tapped elsewhere always play. */
    val sharedLinkAction: Flow<SharedLinkAction> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                runCatching { SharedLinkAction.valueOf(preferences[Keys.SHARED_LINK_ACTION] ?: SharedLinkAction.ASK_WHILE_PLAYING.name) }
                    .getOrDefault(SharedLinkAction.ASK_WHILE_PLAYING)
            }

    suspend fun setSharedLinkAction(action: SharedLinkAction) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SHARED_LINK_ACTION] = action.name
        }
    }

    /** When ON, sharing a video link sends only the bare URL, without the "Check out this video" text. */
    val shareWithoutText: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.SHARE_WITHOUT_TEXT] ?: false
            }

    suspend fun setShareWithoutText(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SHARE_WITHOUT_TEXT] = enabled
        }
    }

    /** When ON, a video leaves Watch later once it counts as watched under [watchedThreshold]. */
    val removeWatchedFromWatchLater: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.REMOVE_WATCHED_FROM_WATCH_LATER] ?: false
            }

    suspend fun setRemoveWatchedFromWatchLater(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.REMOVE_WATCHED_FROM_WATCH_LATER] = enabled
        }
    }

    val disableShortsPlayer: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.DISABLE_SHORTS_PLAYER] ?: false
            }

    val effectiveDisableShortsPlayer: Flow<Boolean> =
        combine(shortsContentEnabled, disableShortsPlayer) { master, own -> !master || own }

    suspend fun setDisableShortsPlayer(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.DISABLE_SHORTS_PLAYER] = enabled
        }
    }

    val showShortsPlayerPrompt: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.SHOW_SHORTS_PLAYER_PROMPT] ?: true
            }

    suspend fun setShowShortsPlayerPrompt(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SHOW_SHORTS_PLAYER_PROMPT] = enabled
        }
    }

    // Shorts background playback (default OFF — pauses when app goes to background)
    val shortsBackgroundPlay: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.SHORTS_BACKGROUND_PLAY] ?: false
            }

    suspend fun setShortsBackgroundPlay(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SHORTS_BACKGROUND_PLAY] = enabled
        }
    }

    val shortsPipEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.SHORTS_PIP_ENABLED] ?: false
            }

    suspend fun setShortsPipEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SHORTS_PIP_ENABLED] = enabled
        }
    }

    // Shorts playback mode (default LOOP — repeats the current short)
    val shortsPlaybackMode: Flow<String> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.SHORTS_PLAYBACK_MODE] ?: "loop"
            }

    suspend fun setShortsPlaybackMode(mode: String) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SHORTS_PLAYBACK_MODE] = mode
        }
    }

    val shortsAutoScrollSeconds: Flow<Int> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                (preferences[Keys.SHORTS_AUTO_SCROLL_SECONDS] ?: 10).coerceIn(5, 20)
            }

    suspend fun setShortsAutoScrollSeconds(seconds: Int) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SHORTS_AUTO_SCROLL_SECONDS] = seconds.coerceIn(5, 20)
        }
    }

    val shortsQueueContinuesIntoFeed: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.SHORTS_QUEUE_CONTINUE_INTO_FEED] ?: true
            }

    suspend fun setShortsQueueContinuesIntoFeed(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SHORTS_QUEUE_CONTINUE_INTO_FEED] = enabled
        }
    }

    val subscriptionShortsExcludedChannels: Flow<Set<String>> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.SUBSCRIPTION_SHORTS_EXCLUDED_CHANNELS].orEmpty()
            }

    suspend fun setSubscriptionShortsChannelExcluded(
        channelId: String,
        excluded: Boolean,
    ) {
        if (channelId.isBlank()) return
        context.playerPreferencesDataStore.edit { preferences ->
            val current = preferences[Keys.SUBSCRIPTION_SHORTS_EXCLUDED_CHANNELS].orEmpty()
            preferences[Keys.SUBSCRIPTION_SHORTS_EXCLUDED_CHANNELS] =
                if (excluded) current + channelId else current - channelId
        }
    }

    val channelAutoDownloadEnabled: Flow<Boolean> =
        context.devicePreferencesDataStore.data.map { it[DeviceKeys.CHANNEL_AUTO_DOWNLOAD_ENABLED] ?: false }

    suspend fun setChannelAutoDownloadEnabled(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { it[DeviceKeys.CHANNEL_AUTO_DOWNLOAD_ENABLED] = enabled }
    }

    val channelAutoDownloadQuality: Flow<DownloadBatchQuality> =
        context.devicePreferencesDataStore.data.map {
            DownloadBatchQuality.fromStorage(it[DeviceKeys.CHANNEL_AUTO_DOWNLOAD_QUALITY])
        }

    suspend fun setChannelAutoDownloadQuality(quality: DownloadBatchQuality) {
        context.devicePreferencesDataStore.edit { it[DeviceKeys.CHANNEL_AUTO_DOWNLOAD_QUALITY] = quality.name }
    }

    /** The quality a playlist download sheet last downloaded at, which it opens on next time. */
    val lastBatchDownloadQuality: Flow<DownloadBatchQuality> =
        context.devicePreferencesDataStore.data.map {
            DownloadBatchQuality.fromStorage(it[DeviceKeys.LAST_BATCH_DOWNLOAD_QUALITY])
        }

    suspend fun setLastBatchDownloadQuality(quality: DownloadBatchQuality) {
        context.devicePreferencesDataStore.edit { it[DeviceKeys.LAST_BATCH_DOWNLOAD_QUALITY] = quality.name }
    }

    val channelAutoDownloadShorts: Flow<Boolean> =
        context.devicePreferencesDataStore.data.map { it[DeviceKeys.CHANNEL_AUTO_DOWNLOAD_SHORTS] ?: false }

    suspend fun setChannelAutoDownloadShorts(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { it[DeviceKeys.CHANNEL_AUTO_DOWNLOAD_SHORTS] = enabled }
    }

    val channelAutoDownloadWifiOnly: Flow<Boolean> =
        context.devicePreferencesDataStore.data.map { it[DeviceKeys.CHANNEL_AUTO_DOWNLOAD_WIFI_ONLY] ?: true }

    suspend fun setChannelAutoDownloadWifiOnly(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { it[DeviceKeys.CHANNEL_AUTO_DOWNLOAD_WIFI_ONLY] = enabled }
    }

    /** Channels whose new uploads download on their own while [channelAutoDownloadEnabled] is on. */
    val autoDownloadChannels: Flow<Set<String>> =
        context.playerPreferencesDataStore.data.map { it[Keys.AUTO_DOWNLOAD_CHANNELS].orEmpty() }

    suspend fun setChannelAutoDownload(
        channelId: String,
        enabled: Boolean,
    ) {
        if (channelId.isBlank()) return
        context.playerPreferencesDataStore.edit { preferences ->
            val current = preferences[Keys.AUTO_DOWNLOAD_CHANNELS].orEmpty()
            preferences[Keys.AUTO_DOWNLOAD_CHANNELS] = if (enabled) current + channelId else current - channelId
        }
    }

    /** New uploads waiting for Wi-Fi, each stored as [PendingChannelDownloads] encodes it. */
    internal val channelAutoDownloadPending: Flow<Set<String>> =
        context.playerPreferencesDataStore.data.map { it[Keys.CHANNEL_AUTO_DOWNLOAD_PENDING].orEmpty() }

    internal suspend fun addChannelAutoDownloadPending(entries: List<PendingChannelDownload>) {
        if (entries.isEmpty()) return
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.CHANNEL_AUTO_DOWNLOAD_PENDING] =
                PendingChannelDownloads.add(preferences[Keys.CHANNEL_AUTO_DOWNLOAD_PENDING].orEmpty(), entries)
        }
    }

    internal suspend fun removeChannelAutoDownloadPending(videoIds: Set<String>) {
        if (videoIds.isEmpty()) return
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.CHANNEL_AUTO_DOWNLOAD_PENDING] =
                PendingChannelDownloads.remove(preferences[Keys.CHANNEL_AUTO_DOWNLOAD_PENDING].orEmpty(), videoIds)
        }
    }

    val upcomingVideoReminderIds: Flow<Set<String>> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.UPCOMING_VIDEO_REMINDER_IDS].orEmpty()
            }

    suspend fun setUpcomingVideoReminder(
        videoId: String,
        enabled: Boolean,
    ) {
        if (videoId.isBlank()) return
        context.playerPreferencesDataStore.edit { preferences ->
            val current = preferences[Keys.UPCOMING_VIDEO_REMINDER_IDS].orEmpty()
            preferences[Keys.UPCOMING_VIDEO_REMINDER_IDS] =
                if (enabled) current + videoId else current - videoId
            if (!enabled) preferences.writeReminders(preferences.readReminders().filterNot { it.videoId == videoId })
        }
    }

    /** The premiere reminders this profile set, with what it takes to queue them again. */
    val upcomingReminders: Flow<List<UpcomingReminder>> =
        context.playerPreferencesDataStore.data.map { preferences -> preferences.readReminders() }

    suspend fun saveUpcomingReminder(reminder: UpcomingReminder) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences.writeReminders(preferences.readReminders().filterNot { it.videoId == reminder.videoId } + reminder)
        }
    }

    /** New videos whose alert waits until the next check can tell what they are. */
    internal val waitingVideos: Flow<List<WaitingVideo>> =
        context.playerPreferencesDataStore.data.map { preferences ->
            preferences[Keys.NOTIF_WAITING_VIDEOS]
                ?.let { runCatching { ReminderJson.decodeFromString<List<WaitingVideo>>(it) }.getOrNull() }
                .orEmpty()
        }

    internal suspend fun setWaitingVideos(videos: List<WaitingVideo>) {
        context.playerPreferencesDataStore.edit { preferences ->
            if (videos.isEmpty()) {
                preferences.remove(Keys.NOTIF_WAITING_VIDEOS)
            } else {
                preferences[Keys.NOTIF_WAITING_VIDEOS] = ReminderJson.encodeToString(videos)
            }
        }
    }

    private fun Preferences.readReminders(): List<UpcomingReminder> =
        this[Keys.UPCOMING_VIDEO_REMINDERS]
            ?.let { runCatching { ReminderJson.decodeFromString<List<UpcomingReminder>>(it) }.getOrNull() }
            .orEmpty()

    private fun MutablePreferences.writeReminders(reminders: List<UpcomingReminder>) {
        if (reminders.isEmpty()) {
            remove(Keys.UPCOMING_VIDEO_REMINDERS)
        } else {
            this[Keys.UPCOMING_VIDEO_REMINDERS] =
                ReminderJson.encodeToString(reminders)
        }
    }

    /** Opt-in: off by default, so the feed never hides anything unless the user asks for it. */
    val hideUnplayableVideosFromSubscriptions: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.HIDE_UNPLAYABLE_SUBSCRIPTIONS] ?: false
            }

    suspend fun setHideUnplayableVideosFromSubscriptions(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.HIDE_UNPLAYABLE_SUBSCRIPTIONS] = enabled
        }
    }

    val hideMembersOnly: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.HIDE_MEMBERS_ONLY] ?: false }

    suspend fun setHideMembersOnly(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.HIDE_MEMBERS_ONLY] = enabled
        }
    }

    /**
     * Videos the player has permanently given up on (restricted, removed, or otherwise
     * unplayable). Recorded regardless of the filter toggle so that enabling
     * [hideUnplayableVideosFromSubscriptions] takes effect retroactively.
     */
    val unplayableVideoIds: Flow<Set<String>> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.UNPLAYABLE_VIDEO_IDS].decodeUnplayableIds()
            }

    suspend fun markVideoUnplayable(videoId: String) {
        if (videoId.isBlank()) return
        context.devicePreferencesDataStore.edit { preferences ->
            val current = preferences[DeviceKeys.UNPLAYABLE_VIDEO_IDS].decodeUnplayableIds()
            if (current.firstOrNull() == videoId) return@edit
            val updated =
                LinkedHashSet<String>(current.size + 1)
                    .apply {
                        add(videoId)
                        addAll(current)
                    }.take(MAX_UNPLAYABLE_VIDEO_IDS)
            preferences[DeviceKeys.UNPLAYABLE_VIDEO_IDS] = updated.joinToString("\n")
        }
    }

    /** When each recently failed playback gave up, by video id; see [markPlaybackFailed]. */
    val failedPlaybackMarks: Flow<Map<String, Long>> =
        context.devicePreferencesDataStore.data
            .map { preferences -> decodeFailedPlaybackMarks(preferences[DeviceKeys.FAILED_PLAYBACK_VIDEO_IDS]) }

    /**
     * Records that playback of [videoId] gave up for a reason that may pass, such as a bot wall or a
     * network drop. It hides the video from Subscriptions only for a day, unlike [markVideoUnplayable].
     */
    suspend fun markPlaybackFailed(videoId: String) {
        if (videoId.isBlank()) return
        context.devicePreferencesDataStore.edit { preferences ->
            val current = decodeFailedPlaybackMarks(preferences[DeviceKeys.FAILED_PLAYBACK_VIDEO_IDS])
            preferences[DeviceKeys.FAILED_PLAYBACK_VIDEO_IDS] =
                encodeFailedPlaybackMarks(withFailedPlayback(current, videoId, System.currentTimeMillis()))
        }
    }

    /**
     * Clears the flags when a video turns out to play fine after all. Reads before writing so the
     * common case (video was never flagged) costs no disk write — this runs on every playback start.
     */
    suspend fun clearVideoUnplayable(videoId: String) {
        if (videoId.isBlank()) return
        val stored = context.devicePreferencesDataStore.data.first()
        val current = stored[DeviceKeys.UNPLAYABLE_VIDEO_IDS].decodeUnplayableIds()
        val failed = decodeFailedPlaybackMarks(stored[DeviceKeys.FAILED_PLAYBACK_VIDEO_IDS])
        if (videoId !in current && videoId !in failed) return
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.UNPLAYABLE_VIDEO_IDS] =
                current.asSequence().filter { it != videoId }.joinToString("\n")
            preferences[DeviceKeys.FAILED_PLAYBACK_VIDEO_IDS] = encodeFailedPlaybackMarks(failed - videoId)
        }
    }

    /** The video and Shorts cache size in MB; 0 means unlimited. Stored under the original single-cache key. */
    val mediaCacheSizeMb: Flow<Int> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.MEDIA_CACHE_SIZE_MB] ?: MediaCacheSizes.DEFAULT_MEDIA_MB
            }

    suspend fun setMediaCacheSizeMb(sizeMb: Int) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.MEDIA_CACHE_SIZE_MB] = sizeMb
        }
    }

    /** The song cache size in MB; 0 means unlimited. */
    val musicCacheSizeMb: Flow<Int> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.MUSIC_CACHE_SIZE_MB] ?: MediaCacheSizes.DEFAULT_MEDIA_MB }

    suspend fun setMusicCacheSizeMb(sizeMb: Int) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.MUSIC_CACHE_SIZE_MB] = sizeMb
        }
    }

    /** The image cache size in MB; [MediaCacheSizes.ARTWORK_AUTOMATIC_MB] leaves it to Coil. */
    val artworkCacheSizeMb: Flow<Int> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.ARTWORK_CACHE_SIZE_MB] ?: MediaCacheSizes.ARTWORK_AUTOMATIC_MB }

    suspend fun setArtworkCacheSizeMb(sizeMb: Int) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.ARTWORK_CACHE_SIZE_MB] = sizeMb
        }
    }

    // Show region picker globe icon in CategoriesScreen top bar
    // Selected app icon — component suffix string saved on each icon switch so it can be backed up/restored
    val selectedAppIcon: Flow<String?> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.APP_ICON_SUFFIX]
            }

    suspend fun setSelectedAppIcon(suffix: String) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.APP_ICON_SUFFIX] = suffix
        }
    }

    // Video title max lines in the player info section — 0 means no limit (Int.MAX_VALUE)

    /**
     * [playlistId]'s own sort order. A playlist never sorted falls back to the single order older
     * versions kept for every playlist, so nothing changes until the person picks one.
     */
    fun playlistSortOrder(playlistId: String): Flow<String> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.PLAYLIST_SORT_ORDERS]
                    .orEmpty()
                    .firstOrNull { it.startsWith("$playlistId$PLAYLIST_SORT_SEPARATOR") }
                    ?.substringAfter(PLAYLIST_SORT_SEPARATOR)
                    ?: preferences[Keys.PLAYLIST_SORT_ORDER]
                    ?: "manual"
            }.distinctUntilChanged()

    suspend fun setPlaylistSortOrder(
        playlistId: String,
        order: String,
    ) {
        context.playerPreferencesDataStore.edit { preferences ->
            val others =
                preferences[Keys.PLAYLIST_SORT_ORDERS]
                    .orEmpty()
                    .filterNot { it.startsWith("$playlistId$PLAYLIST_SORT_SEPARATOR") }
            preferences[Keys.PLAYLIST_SORT_ORDERS] = others.toSet() + "$playlistId$PLAYLIST_SORT_SEPARATOR$order"
        }
    }

    val videoTitleMaxLines: Flow<Int> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.VIDEO_TITLE_MAX_LINES] ?: 1
            }

    suspend fun setVideoTitleMaxLines(lines: Int) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.VIDEO_TITLE_MAX_LINES] = lines
        }
    }

    /** The hashtags, or the place, YouTube prints above a video's title (#2665). */
    val videoHashtagsAboveTitle: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.VIDEO_HASHTAGS_ABOVE_TITLE] ?: true }

    suspend fun setVideoHashtagsAboveTitle(show: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.VIDEO_HASHTAGS_ABOVE_TITLE] = show
        }
    }

    /** The buttons under a video in the user's order, as comma-joined names; empty keeps the default order. */
    val watchActionOrder: Flow<String> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.WATCH_ACTION_ORDER] ?: "" }

    val hiddenWatchActions: Flow<Set<String>> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.HIDDEN_WATCH_ACTIONS] ?: emptySet() }

    suspend fun setWatchActionOrder(order: String) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.WATCH_ACTION_ORDER] = order
        }
    }

    suspend fun setWatchActionHidden(
        name: String,
        hidden: Boolean,
    ) {
        context.playerPreferencesDataStore.edit { preferences ->
            val current = preferences[Keys.HIDDEN_WATCH_ACTIONS].orEmpty()
            preferences[Keys.HIDDEN_WATCH_ACTIONS] = if (hidden) current + name else current - name
        }
    }

    /**
     * Share also covers both copy buttons, which leave the row. On by default only for a profile made
     * after sharing moved up, so nobody's row changes under them.
     */
    val combineShareActions: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.COMBINE_SHARE_ACTIONS] ?: (preferences[WatchActionDefaultsMigration.UPGRADED] != true) }

    suspend fun setCombineShareActions(combine: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.COMBINE_SHARE_ACTIONS] = combine
        }
    }

    /** The action row shows icons alone, its labels in tooltips, so more buttons fit on screen. */
    val iconOnlyWatchActions: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.WATCH_ACTIONS_ICON_ONLY] ?: false }

    suspend fun setIconOnlyWatchActions(iconOnly: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.WATCH_ACTIONS_ICON_ONLY] = iconOnly
        }
    }

    /** Apps a link was shared to from this device, newest first, as flattened component names. */
    val recentShareTargets: Flow<List<String>> =
        context.devicePreferencesDataStore.data
            .map { preferences -> RecentShareTargets.decode(preferences[DeviceKeys.RECENT_SHARE_TARGETS]) }

    suspend fun recordShareTarget(component: String) {
        context.devicePreferencesDataStore.edit { preferences ->
            val current = RecentShareTargets.decode(preferences[DeviceKeys.RECENT_SHARE_TARGETS])
            preferences[DeviceKeys.RECENT_SHARE_TARGETS] = RecentShareTargets.encode(RecentShareTargets.after(current, component))
        }
    }

    suspend fun forgetShareTargets(components: Collection<String>) {
        context.devicePreferencesDataStore.edit { preferences ->
            val current = RecentShareTargets.decode(preferences[DeviceKeys.RECENT_SHARE_TARGETS])
            preferences[DeviceKeys.RECENT_SHARE_TARGETS] = RecentShareTargets.encode(current - components.toSet())
        }
    }

    suspend fun resetWatchActions() {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences.remove(Keys.WATCH_ACTION_ORDER)
            preferences.remove(Keys.HIDDEN_WATCH_ACTIONS)
        }
    }

    // Video card inline like/dislike action buttons (default off)
    val videoCardActionsEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.VIDEO_CARD_ACTIONS_ENABLED] ?: false }

    suspend fun setVideoCardActionsEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.VIDEO_CARD_ACTIONS_ENABLED] = enabled
        }
    }

    // Video card inline mark-as-watched action controls (default off)
    val videoCardMarkWatchedEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.VIDEO_CARD_MARK_WATCHED_ENABLED] ?: false }

    suspend fun setVideoCardMarkWatchedEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.VIDEO_CARD_MARK_WATCHED_ENABLED] = enabled
        }
    }

    // Show app logo icon in home screen top bar (default on)
    val showAppLogoIcon: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SHOW_APP_LOGO_ICON] ?: true }

    suspend fun setShowAppLogoIcon(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SHOW_APP_LOGO_ICON] = enabled
        }
    }

    val showProfileInTopBar: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SHOW_PROFILE_IN_TOP_BAR] ?: true }

    suspend fun setShowProfileInTopBar(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SHOW_PROFILE_IN_TOP_BAR] = enabled
        }
    }

    val settingsInProfileMenu: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SETTINGS_IN_PROFILE_MENU] ?: false }

    suspend fun setSettingsInProfileMenu(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SETTINGS_IN_PROFILE_MENU] = enabled
        }
    }

    val showNotificationsInTopBar: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.SHOW_NOTIFICATIONS_IN_TOP_BAR] ?: true }

    suspend fun setShowNotificationsInTopBar(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SHOW_NOTIFICATIONS_IN_TOP_BAR] = enabled
        }
    }

    // Screen-level view mode toggles
    val searchIsGridMode: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                screenLayoutFlag(preferences[Keys.SEARCH_IS_GRID_MODE], preferences[Keys.HOME_VIEW_MODE], flagMeansList = true)
            }

    suspend fun setSearchIsGridMode(isGrid: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SEARCH_IS_GRID_MODE] = isGrid
        }
    }

    val channelIsGridView: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                screenLayoutFlag(preferences[Keys.CHANNEL_IS_GRID_VIEW], preferences[Keys.HOME_VIEW_MODE], flagMeansList = false)
            }

    suspend fun setChannelIsGridView(isGrid: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.CHANNEL_IS_GRID_VIEW] = isGrid
        }
    }

    val categoriesIsListView: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                screenLayoutFlag(preferences[Keys.CATEGORIES_IS_LIST_VIEW], preferences[Keys.HOME_VIEW_MODE], flagMeansList = true)
            }

    suspend fun setCategoriesIsListView(isList: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.CATEGORIES_IS_LIST_VIEW] = isList
        }
    }

    val exploreStartCategory: Flow<ExploreStartCategory> =
        context.playerPreferencesDataStore.data
            .map { preferences -> ExploreStartCategory.fromString(preferences[Keys.EXPLORE_START_CATEGORY]) }

    suspend fun setExploreStartCategory(category: ExploreStartCategory) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.EXPLORE_START_CATEGORY] = category.name
        }
    }

    /** The name of the [io.github.aedev.flow.innertube.pages.explore.ExploreDestination] last opened. */
    val exploreLastCategory: Flow<String?> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.EXPLORE_LAST_CATEGORY] }

    suspend fun setExploreLastCategory(name: String) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.EXPLORE_LAST_CATEGORY] = name
        }
    }

    // Buffer Preferences - Optimized for fast startup while maintaining stability
    // These are the defaults that balance quick playback start with smooth streaming
    val minBufferMs: Flow<Int> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.MIN_BUFFER_MS] ?: BufferProfile.STABLE.minBuffer
            }

    suspend fun setMinBufferMs(ms: Int) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.MIN_BUFFER_MS] = ms
        }
    }

    val maxBufferMs: Flow<Int> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.MAX_BUFFER_MS] ?: BufferProfile.STABLE.maxBuffer
            }

    suspend fun setMaxBufferMs(ms: Int) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.MAX_BUFFER_MS] = ms
        }
    }

    val bufferForPlaybackMs: Flow<Int> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.BUFFER_FOR_PLAYBACK_MS] ?: BufferProfile.STABLE.playbackBuffer
            }

    suspend fun setBufferForPlaybackMs(ms: Int) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.BUFFER_FOR_PLAYBACK_MS] = ms
        }
    }

    val bufferForPlaybackAfterRebufferMs: Flow<Int> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS] ?: BufferProfile.STABLE.rebufferBuffer
            }

    suspend fun setBufferForPlaybackAfterRebufferMs(ms: Int) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS] = ms
        }
    }

    val bufferProfile: Flow<BufferProfile> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                BufferProfile.fromString(preferences[DeviceKeys.BUFFER_PROFILE] ?: "STABLE")
            }

    suspend fun setBufferProfile(profile: BufferProfile) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.BUFFER_PROFILE] = profile.name

            // If not custom, apply the profile values immediately
            if (profile != BufferProfile.CUSTOM) {
                preferences[DeviceKeys.MIN_BUFFER_MS] = profile.minBuffer
                preferences[DeviceKeys.MAX_BUFFER_MS] = profile.maxBuffer
                preferences[DeviceKeys.BUFFER_FOR_PLAYBACK_MS] = profile.playbackBuffer
                preferences[DeviceKeys.BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS] = profile.rebufferBuffer
            }
        }
    }

    /** Minutes of video written to the cache ahead of playback; 0 is off, -1 the whole video (#1696). */
    val diskReadAheadMinutes: Flow<Int> =
        context.devicePreferencesDataStore.data.map { it[DeviceKeys.DISK_READ_AHEAD_MINUTES] ?: 0 }

    suspend fun setDiskReadAheadMinutes(minutes: Int) {
        context.devicePreferencesDataStore.edit { it[DeviceKeys.DISK_READ_AHEAD_MINUTES] = minutes }
    }

    /** The last bandwidth estimate per network type, encoded by `BandwidthSeeds`. */
    val bandwidthSeeds: Flow<String> =
        context.devicePreferencesDataStore.data.map { it[DeviceKeys.BANDWIDTH_SEEDS].orEmpty() }

    suspend fun setBandwidthSeeds(encoded: String) {
        context.devicePreferencesDataStore.edit { it[DeviceKeys.BANDWIDTH_SEEDS] = encoded }
    }

    val diskReadAheadUnmeteredOnly: Flow<Boolean> =
        context.devicePreferencesDataStore.data.map { it[DeviceKeys.DISK_READ_AHEAD_UNMETERED_ONLY] ?: true }

    suspend fun setDiskReadAheadUnmeteredOnly(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { it[DeviceKeys.DISK_READ_AHEAD_UNMETERED_ONLY] = enabled }
    }

    // Download Preferences
    val downloadThreads: Flow<Int> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                (preferences[DeviceKeys.DOWNLOAD_THREADS] ?: 3).coerceIn(1, MAX_DOWNLOAD_THREADS)
            }

    suspend fun setDownloadThreads(threads: Int) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.DOWNLOAD_THREADS] = threads.coerceIn(1, MAX_DOWNLOAD_THREADS)
        }
    }

    /** How many downloads transfer at the same time. */
    val concurrentDownloads: Flow<Int> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                (preferences[DeviceKeys.CONCURRENT_DOWNLOADS] ?: DEFAULT_CONCURRENT_DOWNLOADS).coerceIn(1, MAX_CONCURRENT_DOWNLOADS)
            }

    suspend fun setConcurrentDownloads(count: Int) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.CONCURRENT_DOWNLOADS] = count.coerceIn(1, MAX_CONCURRENT_DOWNLOADS)
        }
    }

    // Download dialog style (Classic full dialog vs new Compact dialog)
    val downloadDialogStyle: Flow<DownloadDialogStyle> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                runCatching { DownloadDialogStyle.valueOf(preferences[DeviceKeys.DOWNLOAD_DIALOG_STYLE] ?: DownloadDialogStyle.FULL.name) }
                    .getOrDefault(DownloadDialogStyle.FULL)
            }

    suspend fun setDownloadDialogStyle(style: DownloadDialogStyle) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.DOWNLOAD_DIALOG_STYLE] = style.name
        }
    }

    /** Download opens the download menu; off, it downloads the default choice at once. */
    val downloadAskEveryTime: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.DOWNLOAD_ASK_EVERY_TIME] ?: true }

    suspend fun setDownloadAskEveryTime(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.DOWNLOAD_ASK_EVERY_TIME] = enabled
        }
    }

    /** The space used and free, shown at the top of the Downloads page. */
    val downloadsStorageCard: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.DOWNLOADS_STORAGE_CARD] ?: true }

    suspend fun setDownloadsStorageCard(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.DOWNLOADS_STORAGE_CARD] = enabled
        }
    }

    /** Delete in the Downloads menus asks first; a swipe never does, its snackbar can undo it. */
    val downloadsConfirmDelete: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.DOWNLOADS_CONFIRM_DELETE] ?: true }

    suspend fun setDownloadsConfirmDelete(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.DOWNLOADS_CONFIRM_DELETE] = enabled
        }
    }

    /** Whether a video the viewer opens is also saved for offline, and on which networks. */
    val autoDownloadOpenedVideos: Flow<AutoDownloadMode> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                runCatching { AutoDownloadMode.valueOf(preferences[DeviceKeys.AUTO_DOWNLOAD_OPENED_VIDEOS] ?: AutoDownloadMode.OFF.name) }
                    .getOrDefault(AutoDownloadMode.OFF)
            }.distinctUntilChanged()

    suspend fun setAutoDownloadOpenedVideos(mode: AutoDownloadMode) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.AUTO_DOWNLOAD_OPENED_VIDEOS] = mode.name
        }
    }

    // Remembered last-used download options (used by the compact dialog to preselect).
    val lastDownloadType: Flow<String?> =
        context.devicePreferencesDataStore.data
            .map { it[DeviceKeys.LAST_DOWNLOAD_TYPE] }
    val lastDownloadHeight: Flow<Int?> =
        context.devicePreferencesDataStore.data
            .map { it[DeviceKeys.LAST_DOWNLOAD_HEIGHT] }
    val lastDownloadCodec: Flow<String?> =
        context.devicePreferencesDataStore.data
            .map { it[DeviceKeys.LAST_DOWNLOAD_CODEC] }
    val lastDownloadAudioLabel: Flow<String?> =
        context.devicePreferencesDataStore.data
            .map { it[DeviceKeys.LAST_DOWNLOAD_AUDIO_LABEL] }

    suspend fun setLastDownloadVideoChoice(
        height: Int,
        codec: String,
    ) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.LAST_DOWNLOAD_TYPE] = "VIDEO"
            preferences[DeviceKeys.LAST_DOWNLOAD_HEIGHT] = height
            preferences[DeviceKeys.LAST_DOWNLOAD_CODEC] = codec
        }
    }

    suspend fun setLastDownloadAudioChoice(audioLabel: String) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.LAST_DOWNLOAD_TYPE] = "AUDIO"
            preferences[DeviceKeys.LAST_DOWNLOAD_AUDIO_LABEL] = audioLabel
        }
    }

    /** The subtitle language last chosen in the download dialog; blank for none, null if never chosen. */
    val lastDownloadSubtitleLanguage: Flow<String?> =
        context.devicePreferencesDataStore.data
            .map { it[DeviceKeys.LAST_DOWNLOAD_SUBTITLE_LANGUAGE] }

    suspend fun setLastDownloadSubtitleLanguage(languageTag: String) {
        context.devicePreferencesDataStore.edit { it[DeviceKeys.LAST_DOWNLOAD_SUBTITLE_LANGUAGE] = languageTag }
    }

    /** Whether downloads started without the dialog save a subtitle file in the preferred language. */
    val downloadSubtitleFile: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { it[DeviceKeys.DOWNLOAD_SUBTITLE_FILE] ?: false }

    suspend fun setDownloadSubtitleFile(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { it[DeviceKeys.DOWNLOAD_SUBTITLE_FILE] = enabled }
    }

    val downloadOverWifiOnly: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.DOWNLOAD_OVER_WIFI_ONLY] ?: false
            }

    suspend fun setDownloadOverWifiOnly(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.DOWNLOAD_OVER_WIFI_ONLY] = enabled
        }
    }

    val defaultDownloadQuality: Flow<VideoQuality> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                VideoQuality.fromString(preferences[DeviceKeys.DEFAULT_DOWNLOAD_QUALITY] ?: "720p")
            }

    suspend fun setDefaultDownloadQuality(quality: VideoQuality) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.DEFAULT_DOWNLOAD_QUALITY] = quality.label
        }
    }

    val defaultDownloadCodec: Flow<VideoCodec> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                VideoCodec.fromString(preferences[DeviceKeys.DEFAULT_DOWNLOAD_CODEC] ?: VideoCodec.AUTO.label)
            }

    suspend fun setDefaultDownloadCodec(codec: VideoCodec) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.DEFAULT_DOWNLOAD_CODEC] = codec.label
        }
    }

    /** The audio quality songs are downloaded in, apart from the streaming one; there is no Auto. */
    val musicDownloadQuality: Flow<MusicAudioQuality> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.MUSIC_DOWNLOAD_QUALITY]
                    ?.let(MusicAudioQuality::fromString)
                    ?.takeIf { it != MusicAudioQuality.AUTO }
                    ?: MusicAudioQuality.HIGH
            }

    suspend fun setMusicDownloadQuality(quality: MusicAudioQuality) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.MUSIC_DOWNLOAD_QUALITY] = quality.label
        }
    }

    /** The sound a video download takes (#3104); playback has its own [videoAudioQuality]. */
    val videoDownloadAudioQuality: Flow<MusicAudioQuality> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.VIDEO_DOWNLOAD_AUDIO_QUALITY]
                    ?.let(MusicAudioQuality::fromString)
                    ?.takeIf { it != MusicAudioQuality.AUTO }
                    ?: MusicAudioQuality.HIGH
            }

    suspend fun setVideoDownloadAudioQuality(quality: MusicAudioQuality) {
        context.devicePreferencesDataStore.edit { it[DeviceKeys.VIDEO_DOWNLOAD_AUDIO_QUALITY] = quality.label }
    }

    /** What the one pass that tagged older downloads did, once it has run; null before. */
    val downloadRetagResult: Flow<RetagResult?> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.DOWNLOAD_RETAG_RESULT]
                    ?.split(',')
                    ?.mapNotNull(String::toIntOrNull)
                    ?.takeIf { it.size == 2 }
                    ?.let { (tagged, skipped) -> RetagResult(tagged, skipped) }
            }

    suspend fun hasDownloadRetagResult(): Boolean = downloadRetagResult.first() != null

    suspend fun setDownloadRetagResult(result: RetagResult) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.DOWNLOAD_RETAG_RESULT] = "${result.tagged},${result.skipped}"
        }
    }

    /** The folder video downloads go to; unset means the default folder. */
    val downloadLocation: Flow<DownloadLocation> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                DownloadLocation(preferences[DeviceKeys.DOWNLOAD_LOCATION], preferences[DeviceKeys.DOWNLOAD_LOCATION_TREE])
            }

    suspend fun setDownloadLocation(location: DownloadLocation) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences.putOrRemove(DeviceKeys.DOWNLOAD_LOCATION, location.path)
            preferences.putOrRemove(DeviceKeys.DOWNLOAD_LOCATION_TREE, location.treeUri)
        }
    }

    /** The folder music downloads go to; unset means they follow [downloadLocation]. */
    val musicDownloadLocation: Flow<DownloadLocation> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                DownloadLocation(preferences[DeviceKeys.MUSIC_DOWNLOAD_LOCATION], preferences[DeviceKeys.MUSIC_DOWNLOAD_LOCATION_TREE])
            }

    suspend fun setMusicDownloadLocation(location: DownloadLocation) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences.putOrRemove(DeviceKeys.MUSIC_DOWNLOAD_LOCATION, location.path)
            preferences.putOrRemove(DeviceKeys.MUSIC_DOWNLOAD_LOCATION_TREE, location.treeUri)
        }
    }

    private fun MutablePreferences.putOrRemove(
        key: Preferences.Key<String>,
        value: String?,
    ) {
        if (value.isNullOrBlank()) remove(key) else this[key] = value
    }

    val proxyEnabled: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.PROXY_ENABLED] ?: false
            }

    suspend fun setProxyEnabled(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.PROXY_ENABLED] = enabled
        }
    }

    val proxyType: Flow<AppProxyType> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                AppProxyType.fromStorageValue(preferences[DeviceKeys.PROXY_TYPE])
            }

    suspend fun setProxyType(type: AppProxyType) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.PROXY_TYPE] = type.storageValue
        }
    }

    val proxyHost: Flow<String> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.PROXY_HOST].orEmpty()
            }

    suspend fun setProxyHost(host: String) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.PROXY_HOST] = host.trim()
        }
    }

    val proxyPort: Flow<Int> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.PROXY_PORT] ?: 8080
            }

    suspend fun setProxyPort(port: Int) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.PROXY_PORT] = port
        }
    }

    val proxyUsername: Flow<String> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.PROXY_USERNAME].orEmpty()
            }

    suspend fun setProxyUsername(username: String) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.PROXY_USERNAME] = username.trim()
        }
    }

    val proxyConfig: Flow<AppProxyConfig> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                AppProxyConfig(
                    enabled = preferences[DeviceKeys.PROXY_ENABLED] ?: false,
                    type = AppProxyType.fromStorageValue(preferences[DeviceKeys.PROXY_TYPE]),
                    host = preferences[DeviceKeys.PROXY_HOST].orEmpty(),
                    port = preferences[DeviceKeys.PROXY_PORT] ?: 8080,
                    username = preferences[DeviceKeys.PROXY_USERNAME].orEmpty(),
                    password = KeystoreSecretBox.open(preferences[DeviceKeys.PROXY_PASSWORD]),
                    bypassOnVpn = preferences[DeviceKeys.PROXY_BYPASS_ON_VPN] ?: false,
                )
            }.flowOn(Dispatchers.IO)

    suspend fun getProxyConfig(): AppProxyConfig = proxyConfig.first()

    suspend fun setProxyConfig(config: AppProxyConfig) {
        val sealed = withContext(Dispatchers.IO) { KeystoreSecretBox.seal(config.password) }
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.PROXY_ENABLED] = config.enabled
            preferences[DeviceKeys.PROXY_TYPE] = config.type.storageValue
            preferences[DeviceKeys.PROXY_HOST] = config.host.trim()
            preferences[DeviceKeys.PROXY_PORT] = config.port
            preferences[DeviceKeys.PROXY_USERNAME] = config.username.trim()
            preferences[DeviceKeys.PROXY_BYPASS_ON_VPN] = config.bypassOnVpn
            if (config.password.isEmpty()) {
                preferences.remove(DeviceKeys.PROXY_PASSWORD)
            } else {
                preferences[DeviceKeys.PROXY_PASSWORD] = sealed
            }
        }
    }

    // Return YouTube Dislikes
    val rytdEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.RYTD_ENABLED] ?: true
            }

    suspend fun setRytdEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.RYTD_ENABLED] = enabled
        }
    }

    // Surface timeout
    val surfaceReadyTimeoutMs: Flow<Long> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.SURFACE_READY_TIMEOUT_MS] ?: 1500L // Default 1.5s
            }

    suspend fun setSurfaceReadyTimeoutMs(timeoutMs: Long) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.SURFACE_READY_TIMEOUT_MS] = timeoutMs
        }
    }

    // Lyrics Provider ordering and enable/disable
    val lyricsProviderOrder: Flow<String> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.LYRICS_PROVIDER_ORDER] ?: ""
            }

    suspend fun setLyricsProviderOrder(order: String) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.LYRICS_PROVIDER_ORDER] = order
        }
    }

    private val providerEnabledKeys =
        mapOf(
            "BetterLyrics" to Keys.LYRICS_PROVIDER_ENABLED_BETTERLYRICS,
            "SimpMusic" to Keys.LYRICS_PROVIDER_ENABLED_SIMPMUSIC,
            "LyricsPlus" to Keys.LYRICS_PROVIDER_ENABLED_LYRICSPLUS,
            "LrcLib" to Keys.LYRICS_PROVIDER_ENABLED_LRCLIB,
            "YouTube" to Keys.LYRICS_PROVIDER_ENABLED_YOUTUBE,
            "KuGou" to Keys.LYRICS_PROVIDER_ENABLED_KUGOU,
            "Paxsenix" to Keys.LYRICS_PROVIDER_ENABLED_PAXSENIX,
            "YouTubeSubtitle" to Keys.LYRICS_PROVIDER_ENABLED_YOUTUBESUBTITLE,
            "LrcRed" to Keys.LYRICS_PROVIDER_ENABLED_LRCRED,
            "Unison" to Keys.LYRICS_PROVIDER_ENABLED_UNISON,
            "NetEase" to Keys.LYRICS_PROVIDER_ENABLED_NETEASE,
            "AMLL" to Keys.LYRICS_PROVIDER_ENABLED_AMLL,
            "Limusic" to Keys.LYRICS_PROVIDER_ENABLED_LIMUSIC,
        )

    fun isLyricsProviderEnabled(providerName: String): Flow<Boolean> =
        context.playerPreferencesDataStore.data.map { preferences ->
            val key = providerEnabledKeys[providerName] ?: return@map true
            preferences[key] ?: true
        }

    suspend fun setLyricsProviderEnabled(
        providerName: String,
        enabled: Boolean,
    ) {
        val key = providerEnabledKeys[providerName] ?: return
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[key] = enabled
        }
    }

    fun allLyricsProviderEnabledStates(): Flow<Map<String, Boolean>> =
        context.playerPreferencesDataStore.data.map { preferences ->
            providerEnabledKeys.mapValues { (_, key) -> preferences[key] ?: true }
        }

    val lyricsTextAlign: Flow<String> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.LYRICS_TEXT_ALIGN] ?: LYRICS_ALIGN_CENTER
            }

    suspend fun setLyricsTextAlign(align: String) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.LYRICS_TEXT_ALIGN] = align
        }
    }

    val lyricsShowTranslation: Flow<Boolean> =
        context.playerPreferencesDataStore.data.map { it[Keys.LYRICS_SHOW_TRANSLATION] ?: true }

    suspend fun setLyricsShowTranslation(show: Boolean) {
        context.playerPreferencesDataStore.edit { it[Keys.LYRICS_SHOW_TRANSLATION] = show }
    }

    val lyricsShowRomanization: Flow<Boolean> =
        context.playerPreferencesDataStore.data.map { it[Keys.LYRICS_SHOW_ROMANIZATION] ?: true }

    suspend fun setLyricsShowRomanization(show: Boolean) {
        context.playerPreferencesDataStore.edit { it[Keys.LYRICS_SHOW_ROMANIZATION] = show }
    }

    val lyricsOnLockScreen: Flow<Boolean> =
        context.playerPreferencesDataStore.data.map { it[Keys.LYRICS_ON_LOCK_SCREEN] ?: false }

    suspend fun setLyricsOnLockScreen(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { it[Keys.LYRICS_ON_LOCK_SCREEN] = enabled }
    }

    val lyricsInMiniPlayer: Flow<Boolean> =
        context.playerPreferencesDataStore.data.map { it[Keys.LYRICS_IN_MINI_PLAYER] ?: false }

    suspend fun setLyricsInMiniPlayer(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { it[Keys.LYRICS_IN_MINI_PLAYER] = enabled }
    }

    /** Whether the immersive player's lyrics button shows lyrics over the cover instead of opening the sheet. */
    val immersiveLyricsOnCover: Flow<Boolean> =
        context.playerPreferencesDataStore.data.map { it[Keys.IMMERSIVE_LYRICS_ON_COVER] ?: false }

    suspend fun setImmersiveLyricsOnCover(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { it[Keys.IMMERSIVE_LYRICS_ON_COVER] = enabled }
    }

    /** What lyrics on the cover do to Immersive Artwork behind them. */
    val musicLyricsBackdrop: Flow<LyricsBackdrop> =
        context.playerPreferencesDataStore.data.map { LyricsBackdrop.fromStored(it[Keys.MUSIC_LYRICS_BACKDROP]) }

    suspend fun setMusicLyricsBackdrop(backdrop: LyricsBackdrop) {
        context.playerPreferencesDataStore.edit { it[Keys.MUSIC_LYRICS_BACKDROP] = backdrop.name }
    }

    /** Which colour sung lyrics take in the music player. */
    val musicLyricsColour: Flow<LyricsColour> =
        context.playerPreferencesDataStore.data.map { LyricsColour.fromStored(it[Keys.MUSIC_LYRICS_COLOUR]) }

    suspend fun setMusicLyricsColour(colour: LyricsColour) {
        context.playerPreferencesDataStore.edit { it[Keys.MUSIC_LYRICS_COLOUR] = colour.name }
    }

    /** How Immersive Artwork draws the art: covering the screen, fading out, centred, whole, or over its own reflection. */
    val immersiveArtworkLook: Flow<ImmersiveArtworkLook> =
        context.playerPreferencesDataStore.data
            .map {
                ImmersiveLookSettings.look(
                    stored = it[Keys.IMMERSIVE_LOOK],
                    legacyLook = it[Keys.IMMERSIVE_ARTWORK_LOOK],
                    legacyFull = it[Keys.IMMERSIVE_FULL_ARTWORK] ?: false,
                )
            }.distinctUntilChanged()

    suspend fun setImmersiveArtworkLook(look: ImmersiveArtworkLook) {
        context.playerPreferencesDataStore.edit { it[Keys.IMMERSIVE_LOOK] = look.name }
    }

    /** Whether Immersive Artwork darkens the art behind the controls, in every look but Fill. */
    val immersiveShade: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map {
                ImmersiveLookSettings.shade(
                    stored = it[Keys.IMMERSIVE_SHADE],
                    legacyLook = it[Keys.IMMERSIVE_ARTWORK_LOOK],
                    legacyFull = it[Keys.IMMERSIVE_FULL_ARTWORK] ?: false,
                )
            }.distinctUntilChanged()

    suspend fun setImmersiveShade(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { it[Keys.IMMERSIVE_SHADE] = enabled }
    }

    /** What Immersive Artwork shows around and below the art: its blurred copy, the cover's colours, plain ground, Liquid or Blur + gradient. */
    val immersiveBehindArt: Flow<ImmersiveBehindArt> =
        context.playerPreferencesDataStore.data.map { ImmersiveBehindArt.fromStored(it[Keys.IMMERSIVE_BEHIND_ART]) }

    suspend fun setImmersiveBehindArt(behind: ImmersiveBehindArt) {
        context.playerPreferencesDataStore.edit { it[Keys.IMMERSIVE_BEHIND_ART] = behind.name }
    }

    /** How the Reflection look's mirror follows animated artwork; the older on/off switch decides until it is saved. */
    val immersiveReflectionMotion: Flow<ReflectionMotion> =
        context.playerPreferencesDataStore.data.map {
            ReflectionMotion.resolve(it[Keys.IMMERSIVE_REFLECTION_MOTION], it[Keys.IMMERSIVE_MOVING_REFLECTION] ?: false)
        }

    suspend fun setImmersiveReflectionMotion(motion: ReflectionMotion) {
        context.playerPreferencesDataStore.edit { it[Keys.IMMERSIVE_REFLECTION_MOTION] = motion.name }
    }

    /** Whether the Reflection look's mirror softens under the controls. */
    val immersiveReflectionBlur: Flow<Boolean> =
        context.playerPreferencesDataStore.data.map { it[Keys.IMMERSIVE_REFLECTION_BLUR] ?: true }

    suspend fun setImmersiveReflectionBlur(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { it[Keys.IMMERSIVE_REFLECTION_BLUR] = enabled }
    }

    /** Whether the full music player shows the line being sung under the title, as the lock screen does. */
    val musicPlayerLyricLine: Flow<Boolean> =
        context.playerPreferencesDataStore.data.map { it[Keys.MUSIC_PLAYER_LYRIC_LINE] ?: false }

    suspend fun setMusicPlayerLyricLine(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { it[Keys.MUSIC_PLAYER_LYRIC_LINE] = enabled }
    }

    /** Whether the music player's top bar drops "Now playing" and the playing-from line (#2649). */
    val musicPlayerHideTitle: Flow<Boolean> =
        context.playerPreferencesDataStore.data.map { it[Keys.MUSIC_PLAYER_HIDE_TITLE] ?: false }

    suspend fun setMusicPlayerHideTitle(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { it[Keys.MUSIC_PLAYER_HIDE_TITLE] = enabled }
    }

    /** Whether the song title takes the controls' accent colour instead of the plain text colour (#2439). */
    val musicPlayerAccentTitle: Flow<Boolean> =
        context.playerPreferencesDataStore.data.map { it[Keys.MUSIC_PLAYER_ACCENT_TITLE] ?: false }

    suspend fun setMusicPlayerAccentTitle(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { it[Keys.MUSIC_PLAYER_ACCENT_TITLE] = enabled }
    }

    /** What a tap on the full music player's cover does. */
    val musicCoverTap: Flow<MusicCoverTap> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                runCatching { MusicCoverTap.valueOf(preferences[Keys.MUSIC_COVER_TAP] ?: MusicCoverTap.FULLSCREEN.name) }
                    .getOrDefault(MusicCoverTap.FULLSCREEN)
            }

    suspend fun setMusicCoverTap(tap: MusicCoverTap) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MUSIC_COVER_TAP] = tap.name
        }
    }

    /** How the full music player draws its transport and action buttons. */
    val musicButtonStyle: Flow<MusicButtonStyle> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                runCatching { MusicButtonStyle.valueOf(preferences[Keys.MUSIC_BUTTON_STYLE] ?: MusicButtonStyle.MODERN.name) }
                    .getOrDefault(MusicButtonStyle.MODERN)
            }

    suspend fun setMusicButtonStyle(style: MusicButtonStyle) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MUSIC_BUTTON_STYLE] = style.name
        }
    }

    /** Whether lyrics are looked up only when the player or its lyrics open, or for lock screen lyrics. */
    val lyricsOnDemand: Flow<Boolean> =
        context.playerPreferencesDataStore.data.map { it[Keys.LYRICS_ON_DEMAND] ?: false }

    suspend fun setLyricsOnDemand(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { it[Keys.LYRICS_ON_DEMAND] = enabled }
    }

    /** How late lock screen lines appear, in milliseconds. Below zero they appear early. */
    val lyricsOnLockScreenDelayMs: Flow<Int> =
        context.playerPreferencesDataStore.data.map { it[Keys.LYRICS_ON_LOCK_SCREEN_DELAY_MS] ?: 0 }

    suspend fun setLyricsOnLockScreenDelayMs(delayMs: Int) {
        context.playerPreferencesDataStore.edit { it[Keys.LYRICS_ON_LOCK_SCREEN_DELAY_MS] = delayMs }
    }

    /** Whether lyrics skip a music video's non-music parts. Each song played is looked up on SponsorBlock while on. */
    val lyricsSponsorBlockTiming: Flow<Boolean> =
        context.playerPreferencesDataStore.data.map { it[Keys.LYRICS_SPONSORBLOCK_TIMING] ?: false }

    suspend fun setLyricsSponsorBlockTiming(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { it[Keys.LYRICS_SPONSORBLOCK_TIMING] = enabled }
    }

    /** Whether lyrics in other scripts get a Latin-script line made on the device when the source has none. */
    val lyricsAutoRomanize: Flow<Boolean> =
        context.playerPreferencesDataStore.data.map { it[Keys.LYRICS_AUTO_ROMANIZE] ?: false }

    suspend fun setLyricsAutoRomanize(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { it[Keys.LYRICS_AUTO_ROMANIZE] = enabled }
    }

    /** Whether a line's Latin-script version takes the place of the original instead of sitting under it. */
    val lyricsRomanizationOnly: Flow<Boolean> =
        context.playerPreferencesDataStore.data.map { it[Keys.LYRICS_ROMANIZATION_ONLY] ?: false }

    suspend fun setLyricsRomanizationOnly(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { it[Keys.LYRICS_ROMANIZATION_ONLY] = enabled }
    }

    /** Whether the open music player holds the screen on while a song plays. */
    val musicKeepScreenOn: Flow<Boolean> =
        context.playerPreferencesDataStore.data.map { it[Keys.MUSIC_KEEP_SCREEN_ON] ?: true }

    suspend fun setMusicKeepScreenOn(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { it[Keys.MUSIC_KEEP_SCREEN_ON] = enabled }
    }

    val lyricsBackground: Flow<LyricsBackgroundStyle> =
        context.playerPreferencesDataStore.data.map { LyricsBackgroundStyle.fromStored(it[Keys.LYRICS_BACKGROUND]) }

    suspend fun setLyricsBackground(style: LyricsBackgroundStyle) {
        context.playerPreferencesDataStore.edit { it[Keys.LYRICS_BACKGROUND] = style.name }
    }

    val lyricsBlurOtherLines: Flow<Boolean> =
        context.playerPreferencesDataStore.data.map { it[Keys.LYRICS_BLUR_OTHER_LINES] ?: true }

    suspend fun setLyricsBlurOtherLines(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { it[Keys.LYRICS_BLUR_OTHER_LINES] = enabled }
    }

    val lyricsAnimationStyle: Flow<LyricsAnimationStyle> =
        context.playerPreferencesDataStore.data.map { preferences ->
            runCatching { LyricsAnimationStyle.valueOf(preferences[Keys.LYRICS_ANIMATION_STYLE] ?: LyricsAnimationStyle.CADENCE.name) }
                .getOrDefault(LyricsAnimationStyle.CADENCE)
        }

    suspend fun setLyricsAnimationStyle(style: LyricsAnimationStyle) {
        context.playerPreferencesDataStore.edit { it[Keys.LYRICS_ANIMATION_STYLE] = style.name }
    }

    val lyricsGlow: Flow<LyricsGlow> =
        context.playerPreferencesDataStore.data.map { preferences ->
            runCatching { LyricsGlow.valueOf(preferences[Keys.LYRICS_GLOW] ?: LyricsGlow.NORMAL.name) }.getOrDefault(LyricsGlow.NORMAL)
        }

    suspend fun setLyricsGlow(glow: LyricsGlow) {
        context.playerPreferencesDataStore.edit { it[Keys.LYRICS_GLOW] = glow.name }
    }

    // ========== MINI PLAYER PREFERENCES ==========

    val miniPlayerScale: Flow<Float> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.MINI_PLAYER_SCALE] ?: 0.45f
            }

    suspend fun setMiniPlayerScale(scale: Float) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MINI_PLAYER_SCALE] = scale
        }
    }

    val miniPlayerContinueWatchingEnabled: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.MINI_PLAYER_CONTINUE_WATCHING_ENABLED] ?: true
            }

    suspend fun setMiniPlayerContinueWatchingEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MINI_PLAYER_CONTINUE_WATCHING_ENABLED] = enabled
        }
    }

    /** The restored mini player the viewer closed, as `videoId@positionMs`; it stays away until that video moves on. */
    val continueWatchingDismissed: Flow<String?> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.CONTINUE_WATCHING_DISMISSED] }

    suspend fun setContinueWatchingDismissed(key: String) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.CONTINUE_WATCHING_DISMISSED] = key
        }
    }

    val minimizeToAudioBar: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.MINIMIZE_TO_AUDIO_BAR] ?: false
            }

    suspend fun setMinimizeToAudioBar(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MINIMIZE_TO_AUDIO_BAR] = enabled
        }
    }

    val showRestoredMusicMiniPlayer: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.SHOW_RESTORED_MUSIC_MINI_PLAYER] ?: true
            }

    suspend fun setShowRestoredMusicMiniPlayer(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.SHOW_RESTORED_MUSIC_MINI_PLAYER] = enabled
        }
    }

    /** Whether starting a song opens the full player; off keeps it in the mini player. */
    val openMusicPlayerOnPlay: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.OPEN_MUSIC_PLAYER_ON_PLAY] ?: false
            }

    suspend fun setOpenMusicPlayerOnPlay(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.OPEN_MUSIC_PLAYER_ON_PLAY] = enabled
        }
    }

    val playDuringCalls: Flow<Boolean> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                preferences[DeviceKeys.PLAY_DURING_CALLS] ?: false
            }

    suspend fun setPlayDuringCalls(enabled: Boolean) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.PLAY_DURING_CALLS] = enabled
        }
    }

    val miniPlayerShowSkipControls: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.MINI_PLAYER_SHOW_SKIP_CONTROLS] ?: false
            }

    suspend fun setMiniPlayerShowSkipControls(show: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MINI_PLAYER_SHOW_SKIP_CONTROLS] = show
        }
    }

    val miniPlayerShowNextPrevControls: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences ->
                preferences[Keys.MINI_PLAYER_SHOW_NEXT_PREV_CONTROLS] ?: false
            }

    suspend fun setMiniPlayerShowNextPrevControls(show: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.MINI_PLAYER_SHOW_NEXT_PREV_CONTROLS] = show
        }
    }

    /** Whether the floating mini player shows a button for the video queue. */
    val miniPlayerQueueButton: Flow<Boolean> =
        context.playerPreferencesDataStore.data.map { it[Keys.MINI_PLAYER_QUEUE_BUTTON] ?: false }

    suspend fun setMiniPlayerQueueButton(show: Boolean) {
        context.playerPreferencesDataStore.edit { it[Keys.MINI_PLAYER_QUEUE_BUTTON] = show }
    }

    /** What swiping the music bar or the background video bar to the left does. */
    val miniBarSwipeLeftAction: Flow<MiniBarSwipeAction> =
        context.devicePreferencesDataStore.data
            .map { preferences -> MiniBarSwipeAction.fromString(preferences[DeviceKeys.MINI_BAR_SWIPE_LEFT_ACTION]) }

    suspend fun setMiniBarSwipeLeftAction(action: MiniBarSwipeAction) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.MINI_BAR_SWIPE_LEFT_ACTION] = action.name
        }
    }

    /** What swiping the music bar or the background video bar to the right does. */
    val miniBarSwipeRightAction: Flow<MiniBarSwipeAction> =
        context.devicePreferencesDataStore.data
            .map { preferences -> MiniBarSwipeAction.fromString(preferences[DeviceKeys.MINI_BAR_SWIPE_RIGHT_ACTION]) }

    suspend fun setMiniBarSwipeRightAction(action: MiniBarSwipeAction) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.MINI_BAR_SWIPE_RIGHT_ACTION] = action.name
        }
    }

    /** What swiping a song in the music queue to the left does. */
    val queueSwipeLeftAction: Flow<QueueSwipeAction> =
        context.devicePreferencesDataStore.data
            .map { preferences -> QueueSwipeAction.fromString(preferences[DeviceKeys.QUEUE_SWIPE_LEFT_ACTION], QueueSwipeAction.PLAY_NEXT) }

    suspend fun setQueueSwipeLeftAction(action: QueueSwipeAction) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.QUEUE_SWIPE_LEFT_ACTION] = action.name
        }
    }

    /** What swiping a song in the music queue to the right does. */
    val queueSwipeRightAction: Flow<QueueSwipeAction> =
        context.devicePreferencesDataStore.data
            .map { preferences -> QueueSwipeAction.fromString(preferences[DeviceKeys.QUEUE_SWIPE_RIGHT_ACTION], QueueSwipeAction.REMOVE) }

    suspend fun setQueueSwipeRightAction(action: QueueSwipeAction) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.QUEUE_SWIPE_RIGHT_ACTION] = action.name
        }
    }

    /** What swiping a video in one of the viewer's playlists to the left and to the right does. */
    val playlistSwipeActions: Flow<PlaylistSwipes> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                PlaylistSwipes(
                    left = PlaylistSwipeAction.fromString(preferences[DeviceKeys.PLAYLIST_SWIPE_LEFT_ACTION]),
                    right = PlaylistSwipeAction.fromString(preferences[DeviceKeys.PLAYLIST_SWIPE_RIGHT_ACTION]),
                )
            }.distinctUntilChanged()

    suspend fun setPlaylistSwipeLeftAction(action: PlaylistSwipeAction) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.PLAYLIST_SWIPE_LEFT_ACTION] = action.name
        }
    }

    suspend fun setPlaylistSwipeRightAction(action: PlaylistSwipeAction) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.PLAYLIST_SWIPE_RIGHT_ACTION] = action.name
        }
    }

    // DEEP FLOW (INCOGNITO / NO-ENGINE) MODE

    val deepFlowActive: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.DEEP_FLOW_ACTIVE] ?: false }

    val deepFlowActivatedAt: Flow<Long> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.DEEP_FLOW_ACTIVATED_AT] ?: 0L }

    val deepFlowExpireHours: Flow<Int> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.DEEP_FLOW_EXPIRE_HOURS] ?: 4 }

    val deepFlowSaveToHistory: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.DEEP_FLOW_SAVE_HISTORY] ?: false }

    suspend fun setDeepFlowSaveToHistory(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.DEEP_FLOW_SAVE_HISTORY] = enabled
        }
    }

    suspend fun isDeepFlowSaveToHistoryEnabled(): Boolean =
        context.playerPreferencesDataStore.data.first()[Keys.DEEP_FLOW_SAVE_HISTORY] ?: false

    val deepFlowScrobble: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.DEEP_FLOW_SCROBBLE] ?: false }

    suspend fun setDeepFlowScrobble(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.DEEP_FLOW_SCROBBLE] = enabled
        }
    }

    /** Off by default: the search screen shows its Deep Flow switch only once this is turned on. */
    val deepFlowOnSearch: Flow<Boolean> =
        context.playerPreferencesDataStore.data
            .map { preferences -> preferences[Keys.DEEP_FLOW_ON_SEARCH] ?: false }

    suspend fun setDeepFlowOnSearch(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.DEEP_FLOW_ON_SEARCH] = enabled
        }
    }

    suspend fun setDeepFlowActive(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.DEEP_FLOW_ACTIVE] = enabled
            if (enabled) {
                preferences[Keys.DEEP_FLOW_ACTIVATED_AT] = System.currentTimeMillis()
            } else {
                preferences[Keys.DEEP_FLOW_ACTIVATED_AT] = 0L
            }
        }
    }

    suspend fun setDeepFlowExpireHours(hours: Int) {
        context.playerPreferencesDataStore.edit { preferences ->
            preferences[Keys.DEEP_FLOW_EXPIRE_HOURS] = hours
        }
    }

    // AUTO-BACKUP SETTINGS
    val autoBackupFrequency: Flow<LocalDataManager.AutoBackupFrequency> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                runCatching {
                    LocalDataManager.AutoBackupFrequency.valueOf(
                        preferences[DeviceKeys.AUTO_BACKUP_FREQUENCY] ?: LocalDataManager.AutoBackupFrequency.NONE.name,
                    )
                }.getOrDefault(LocalDataManager.AutoBackupFrequency.NONE)
            }

    suspend fun setAutoBackupFrequency(frequency: LocalDataManager.AutoBackupFrequency) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.AUTO_BACKUP_FREQUENCY] = frequency.name
        }
    }

    val autoBackupFolderUri: Flow<String?> =
        context.devicePreferencesDataStore.data
            .map { preferences -> preferences[DeviceKeys.AUTO_BACKUP_FOLDER_URI]?.takeIf { it.isNotBlank() } }

    suspend fun setAutoBackupFolderUri(uri: String?) {
        context.devicePreferencesDataStore.edit { preferences ->
            if (uri != null) {
                preferences[DeviceKeys.AUTO_BACKUP_FOLDER_URI] = uri
            } else {
                preferences.remove(DeviceKeys.AUTO_BACKUP_FOLDER_URI)
            }
        }
    }

    val autoBackupType: Flow<LocalDataManager.AutoBackupType> =
        context.devicePreferencesDataStore.data
            .map { preferences ->
                runCatching {
                    LocalDataManager.AutoBackupType.valueOf(
                        preferences[DeviceKeys.AUTO_BACKUP_TYPE] ?: LocalDataManager.AutoBackupType.APP_DATA.name,
                    )
                }.getOrDefault(LocalDataManager.AutoBackupType.APP_DATA)
            }

    suspend fun setAutoBackupType(type: LocalDataManager.AutoBackupType) {
        context.devicePreferencesDataStore.edit { preferences ->
            preferences[DeviceKeys.AUTO_BACKUP_TYPE] = type.name
        }
    }

    /** Whether a watch may be written to history: paused history and Deep Flow both stop it. */
    suspend fun isWatchHistorySavingBlocked(): Boolean =
        watchHistoryPaused.first() || (isDeepFlowCurrentlyActive() && !isDeepFlowSaveToHistoryEnabled())

    suspend fun isDeepFlowCurrentlyActive(): Boolean {
        val prefs = context.playerPreferencesDataStore.data.first()
        val active = prefs[Keys.DEEP_FLOW_ACTIVE] ?: false
        if (!active) return false
        val activatedAt = prefs[Keys.DEEP_FLOW_ACTIVATED_AT] ?: 0L
        val expireHours = prefs[Keys.DEEP_FLOW_EXPIRE_HOURS] ?: 4
        if (expireHours == DEEP_FLOW_NEVER_EXPIRES_HOURS) return true
        val elapsedHours = (System.currentTimeMillis() - activatedAt) / 3_600_000.0
        val stillActive = elapsedHours < expireHours
        if (!stillActive) {
            setDeepFlowActive(false)
        }
        return stillActive
    }

    /** Without [includeDevice], only this profile's own settings, as a new profile copies them. */
    suspend fun getExportData(includeDevice: Boolean = true): SettingsBackup {
        val device =
            if (includeDevice) {
                context.devicePreferencesDataStore.data
                    .first()
                    .asMap()
            } else {
                emptyMap()
            }
        val stored =
            exportedPreferences(
                context.playerPreferencesDataStore.data
                    .first()
                    .asMap(),
                device,
                DeviceKeys.NAMES,
            )
        val strings = mutableMapOf<String, String>()
        val booleans = mutableMapOf<String, Boolean>()
        val ints = mutableMapOf<String, Int>()
        val floats = mutableMapOf<String, Float>()
        val longs = mutableMapOf<String, Long>()
        val stringSets = mutableMapOf<String, Set<String>>()

        stored.forEach { (key, value) ->
            if (key.name in BackupExcludedKeys) return@forEach
            when (value) {
                is String -> strings[key.name] = value
                is Boolean -> booleans[key.name] = value
                is Int -> ints[key.name] = value
                is Float -> floats[key.name] = value
                is Long -> longs[key.name] = value
                is Set<*> -> stringSets[key.name] = value.filterIsInstance<String>().toSet()
            }
        }
        return SettingsBackup(strings, booleans, ints, floats, longs, stringSets)
    }

    /**
     * @param ownedElsewhere names another store restores itself. A backup is one flat map of every
     *   store's settings, so without this each of them would also be written into this store.
     */
    suspend fun restoreData(
        backup: SettingsBackup,
        ownedElsewhere: Set<String> = emptySet(),
    ) {
        val restorable = backup.filterNames { it !in BackupExcludedKeys && it !in ownedElsewhere }
        val isDevice = { name: String -> name in DeviceKeys.NAMES || name in LocalDataManager.DEVICE_KEY_NAMES }
        context.playerPreferencesDataStore.edit { prefs -> prefs.putAll(restorable.filterNames { !isDevice(it) }) }
        context.devicePreferencesDataStore.edit { prefs -> prefs.putAll(restorable.filterNames(isDevice)) }
        // The UI language belongs to the language manager; written here alone it would never show,
        // while YouTube's language follows what is shown (#1277).
        backup.strings[DeviceKeys.APP_LANGUAGE.name]
            ?.takeIf { AppLanguageManager.normalizeLanguageTag(it) != AppLanguageManager.appliedLanguage.value }
            ?.let { tag -> withContext(Dispatchers.Main.immediate) { AppLanguageManager.applyLanguageTag(context, tag) } }
    }
}

/**
 * The settings a backup carries. Device keys were copied out of the profile store, not moved, so the profile store's
 * own copies of them are stale and only the device store's count.
 */
internal fun exportedPreferences(
    profile: Map<Preferences.Key<*>, Any>,
    device: Map<Preferences.Key<*>, Any>,
    deviceNames: Set<String>,
): Map<Preferences.Key<*>, Any> = profile.filterKeys { it.name !in deviceNames } + device

const val DEFAULT_NEW_SETTINGS_HIGHLIGHT = false
const val DEFAULT_NEW_SETTINGS_HIGHLIGHT_HOURS = 168
private const val HOURS_PER_DAY = 24

private val FirstSeenSerializer = MapSerializer(String.serializer(), Long.serializer())

/** Loud videos are turned down to YouTube's loudness level until the user turns levelling off. */
const val DEFAULT_VIDEO_VOLUME_NORMALIZATION = true

/** Songs play as loud as they were mastered until the user turns levelling on (#2920). */
const val DEFAULT_MUSIC_LOUDNESS_NORMALIZATION = false

const val DEFAULT_VIDEO_STABLE_VOLUME = false

const val DEFAULT_METERED_WIFI_AS_MOBILE = true

/** How the skip button looks over the video. Stored and synced by name. */
enum class SponsorBlockSkipButtonStyle {
    FULL,
    COMPACT,
    ICON_ONLY,
    ;

    companion object {
        fun fromStored(stored: String?): SponsorBlockSkipButtonStyle = entries.firstOrNull { it.name == stored } ?: FULL
    }
}

/**
 * What the player does with a SponsorBlock segment, in the order settings list them. The names are
 * stored and synced, so they never change: [IGNORE] is "show in seek bar" and [SHOW_TOAST] is "notify".
 */
enum class SponsorBlockAction {
    SKIP,
    SKIP_ONCE,
    SKIP_BUTTON,
    SHOW_TOAST,
    MUTE,
    IGNORE,
    DISABLED,
    ;

    companion object {
        fun fromString(name: String): SponsorBlockAction = entries.find { it.name == name } ?: SKIP
    }
}

const val DEFAULT_CROSSFADE_MS = 3_000
const val DEFAULT_PAUSE_FADE_MS = 400
const val DEFAULT_SEEK_CROSSFADE_MS = 500
private const val MS_PER_CROSSFADE_SECOND = 1_000

/** How the two songs' volumes move during a crossfade, in the order settings list them. */
enum class CrossfadeCurve {
    EQUAL_POWER,
    S_CURVE,
    HOLD,
    GENTLE,
    ;

    companion object {
        fun fromString(name: String?): CrossfadeCurve = entries.find { it.name == name } ?: EQUAL_POWER
    }
}

enum class BufferProfile(
    val label: String,
    val minBuffer: Int,
    val maxBuffer: Int,
    val playbackBuffer: Int,
    val rebufferBuffer: Int,
) {
    // Fast Start: Prioritize quick playback start
    AGGRESSIVE("Fast Start", 5_000, 30_000, 500, 2_500),

    // Balanced: Good default for most connections
    STABLE("Balanced", 20_000, 50_000, 2_500, 5_000),

    // Data Saver: Minimize data usage with smaller buffers
    DATASAVER("Data Saver", 12_000, 25_000, 1_500, 3_000),

    // Custom: User-defined values
    CUSTOM("Custom", -1, -1, -1, -1),
    ;

    companion object {
        fun fromString(name: String): BufferProfile = values().find { it.name == name } ?: STABLE
    }
}

enum class VideoQuality(
    val label: String,
    val height: Int,
) {
    Q_144P("144p", 144),
    Q_240P("240p", 240),
    Q_360P("360p", 360),
    Q_480P("480p", 480),
    Q_720P("720p", 720),
    Q_1080P("1080p", 1080),
    Q_1440P("1440p", 1440),
    Q_2160P("2160p", 2160), // 4K
    AUTO("Auto", 0),
    ;

    companion object {
        fun fromString(label: String): VideoQuality = values().find { it.label == label } ?: AUTO

        fun fromHeight(height: Int): VideoQuality =
            values()
                .filter { it != AUTO }
                .minByOrNull { kotlin.math.abs(it.height - height) } ?: Q_720P
    }
}

enum class VideoCodec(
    val label: String,
    val codecKey: String,
) {
    AUTO("Auto", "auto"),
    H264("H.264", "h264"),
    VP9("VP9", "vp9"),
    AV1("AV1", "av1"),
    ;

    companion object {
        fun fromString(label: String): VideoCodec = values().find { it.label == label } ?: H264
    }
}

enum class MusicAudioQuality(
    val label: String,
) {
    AUTO("Auto"),
    HIGH("High"),
    MEDIUM("Medium"),
    LOW("Low"),
    ;

    /** The quality to actually stream: Auto picks High on Wi-Fi and Medium on mobile data, like video does. */
    fun resolve(onWifi: Boolean): MusicAudioQuality =
        when {
            this != AUTO -> this
            onWifi -> HIGH
            else -> MEDIUM
        }

    companion object {
        fun fromString(label: String): MusicAudioQuality = values().find { it.label == label } ?: AUTO
    }
}

enum class SliderStyle {
    DEFAULT,
    THICK,
    COMPACT,
    SQUIGGLY,
    EXPRESSIVE_WAVY,
    SLIM,
}

enum class DownloadDialogStyle {
    FULL,
    COMPACT,
}

/** When an opened video is downloaded on its own: never, only on Wi-Fi, or on any network. */
enum class AutoDownloadMode {
    OFF,
    WIFI,
    ALWAYS,
}

/** Control colors for the music player when artwork colors are off. */
enum class MusicPlainControlColors {
    MONOCHROME,
    APP_THEME,
}

/** The music mini player's cover: cut out with a shape that changes with the music, or a plain circle. Stored by name. */
enum class MiniCoverShape {
    MORPHING,
    CIRCLE,
}

/**
 * The Material 3 Expressive shapes a mini player cover can take, by their MaterialShapes name. [roomy]
 * is false for shapes that leave much of a square cover out. Stored by name.
 */
enum class CoverShape(
    val roomy: Boolean = true,
) {
    CIRCLE,
    SQUARE,
    SLANTED(roomy = false),
    ARCH(roomy = false),
    FAN(roomy = false),
    ARROW(roomy = false),
    SEMI_CIRCLE(roomy = false),
    OVAL,
    PILL,
    TRIANGLE(roomy = false),
    DIAMOND,
    CLAM_SHELL,
    PENTAGON,
    GEM,
    SUNNY,
    VERY_SUNNY,
    COOKIE_4,
    COOKIE_6,
    COOKIE_7,
    COOKIE_9,
    COOKIE_12,
    GHOSTISH,
    CLOVER_4,
    CLOVER_8,
    BURST,
    SOFT_BURST,
    BOOM,
    SOFT_BOOM,
    FLOWER,
    PUFFY,
    PUFFY_DIAMOND,
    PIXEL_CIRCLE,
    PIXEL_TRIANGLE,
    BUN,
    HEART,
}

/** The shapes a morphing cover uses until the user picks their own. */
val DefaultCoverShapes =
    listOf(CoverShape.COOKIE_9, CoverShape.CLOVER_4, CoverShape.COOKIE_6, CoverShape.FLOWER, CoverShape.SUNNY, CoverShape.SOFT_BURST)

private const val KEEP_TRACK_SHAPE = "TRACK"

/** Stored shape names back as shapes; unknown names are skipped, and an empty result means the defaults. */
internal fun parseCoverShapes(stored: String?): List<CoverShape> =
    stored
        ?.split(',')
        ?.mapNotNull { name -> runCatching { CoverShape.valueOf(name) }.getOrNull() }
        ?.distinct()
        ?.takeIf { it.isNotEmpty() }
        ?: DefaultCoverShapes

/** The stored paused shape: a circle by default, null when the track keeps its own shape. */
internal fun parsePausedCoverShape(stored: String?): CoverShape? =
    when (stored) {
        null -> CoverShape.CIRCLE
        KEEP_TRACK_SHAPE -> null
        else -> runCatching { CoverShape.valueOf(stored) }.getOrDefault(CoverShape.CIRCLE)
    }

/** The music mini player's paint: the cover's tone on a quiet container (today), or one of the other looks. */
enum class MiniBarBackground {
    TINTED,
    VIVID,
    APP_THEME,
    COVER_COLOURS,
    BLACK,
    OUTLINED,
}

/**
 * How the music mini player's bar shows progress: a tonal fill behind it, a line around its edge, a
 * line along its bottom, a wavy one, or nothing. Stored by name.
 */
enum class MiniBarProgress {
    NONE,
    FILL,
    EDGE,
    LINE,
    WAVY_LINE,
}

/** A button the music mini player can show. Stored by name, in the user's order. */
enum class MiniBarButton {
    PREVIOUS,
    PLAY_PAUSE,
    NEXT,
    LIKE,
    ADD_TO_PLAYLIST,
    SHUFFLE,
    REPEAT,
    QUEUE,
    LYRICS,
    SLEEP_TIMER,
    BACK_10,
    FORWARD_10,
    CLOSE,
}

/** How many buttons a mini player shows at most; a wide window adds Previous on top when it's left out. */
const val MAX_MINI_BAR_BUTTONS = 3

/** Today's buttons, until the user picks their own. */
val DefaultMiniBarButtons = listOf(MiniBarButton.PLAY_PAUSE, MiniBarButton.NEXT)

/** Stored button names back as buttons: unknown names skipped, at most [MAX_MINI_BAR_BUTTONS]; nothing stored means the defaults. */
internal fun parseMiniBarButtons(stored: String?): List<MiniBarButton> =
    stored
        ?.split(',')
        ?.mapNotNull { name -> runCatching { MiniBarButton.valueOf(name) }.getOrNull() }
        ?.distinct()
        ?.take(MAX_MINI_BAR_BUTTONS)
        ?: DefaultMiniBarButtons

/** A button the full music player's action row can show. Stored by name, in the user's order. */
enum class PlayerRowButton {
    LYRICS,
    SHUFFLE,
    REPEAT,
    QUEUE,
    SLEEP_TIMER,
    ADD_TO_PLAYLIST,
    AUDIO_EFFECTS,
    CAST,
    LIKE,
    DOWNLOAD,
    ANIMATED_ARTWORK,
}

/** How many buttons the music player's action row shows at most, beside More. */
const val MAX_PLAYER_ROW_BUTTONS = 5

/** The row before buttons could be picked: the old sleep timer switch added its button at the end. */
fun defaultPlayerRowButtons(sleepTimerButton: Boolean): List<PlayerRowButton> =
    listOfNotNull(
        PlayerRowButton.LYRICS,
        PlayerRowButton.SHUFFLE,
        PlayerRowButton.REPEAT,
        PlayerRowButton.QUEUE,
        PlayerRowButton.SLEEP_TIMER.takeIf { sleepTimerButton },
    )

/** Stored button names back as buttons: unknown names skipped, at most [MAX_PLAYER_ROW_BUTTONS]; nothing stored means the defaults. */
internal fun parsePlayerRowButtons(
    stored: String?,
    sleepTimerButton: Boolean,
): List<PlayerRowButton> =
    stored
        ?.split(',')
        ?.mapNotNull { name -> runCatching { PlayerRowButton.valueOf(name) }.getOrNull() }
        ?.distinct()
        ?.take(MAX_PLAYER_ROW_BUTTONS)
        ?: defaultPlayerRowButtons(sleepTimerButton)

/** What a tap on the mini player's cover does: open the player as the rest of the bar does, or play and pause. */
enum class MiniCoverTap {
    OPEN,
    PLAY_PAUSE,
}

/**
 * What a tap on the full music player's cover does: show the cover full screen with the lyric line, switch
 * the player to Immersive Artwork until the next tap, or nothing. Stored by name.
 */
enum class MusicCoverTap {
    FULLSCREEN,
    IMMERSIVE,
    NOTHING,
}

/**
 * How the full music player draws its buttons; the rest of the player looks the same in each. Modern is the
 * split or pill transport over the button row. Classic puts shuffle and repeat beside plain previous and next
 * around a round play button, over the other buttons as plain icons. Vintage shows large plain
 * previous, play and next. Stored by name.
 */
enum class MusicButtonStyle {
    MODERN,
    CLASSIC,
    VINTAGE,
}

/** What holding the mini player does. Stored by name. */
enum class MiniLongPress {
    NOTHING,
    OPTIONS,
    LIKE,
    QUEUE,
}

/** When a morphing cover moves: as playback starts, stops and changes track, all the time it plays, or never. Stored by name. */
enum class MiniCoverMotion {
    ON_PLAY,
    ALWAYS,
    STILL,
}

/**
 * How a synced line moves as it is sung: letters that rise with the fill, held notes that swell and
 * syllable runs that climb (Cadence); held vowels written out for as long as they last (Fermata); a wavy line
 * under the sung word (Vibrato); a solid mark that jumps onto each word (Marcato); letters that grow as the
 * voice passes (Legato); words plucked like strings (Pizzicato); words that lift as they fill (Classic); the fill alone (Calm); words that
 * rise and stay up, short held words swelling letter by letter (Apple Music); or letters riding a low wave
 * behind a trailing fill (Braccato).
 * Stored by name.
 */
enum class LyricsAnimationStyle {
    CADENCE,
    FERMATA,
    VIBRATO,
    MARCATO,
    LEGATO,
    PIZZICATO,
    CLASSIC,
    CALM,
    APPLE_MUSIC,
    BRACCATO,
}

/** How strongly a long held note glows while it is sung. Normal is how it always glowed. Stored by name. */
enum class LyricsGlow {
    OFF,
    SOFT,
    NORMAL,
    BRIGHT,
}

/** What the full-screen lyrics draw on. Stored by name. */
enum class LyricsBackgroundStyle {
    SOLID,
    COLORFUL,
    MOVING,
    ;

    companion object {
        fun fromStored(stored: String?): LyricsBackgroundStyle = entries.firstOrNull { it.name == stored } ?: SOLID
    }
}

/** How Immersive Artwork draws a still cover. Stored by name. */
enum class LyricsBackdrop {
    HIDE_ART,
    DIM_ART,
    ;

    companion object {
        fun fromStored(stored: String?): LyricsBackdrop = entries.firstOrNull { it.name == stored } ?: HIDE_ART
    }
}

/** Sung lyrics in the artwork's accent, in the controls' accent, or in the plain text colour. */
enum class LyricsColour {
    ARTWORK,
    CONTROLS,
    NEUTRAL,
    ;

    companion object {
        fun fromStored(stored: String?): LyricsColour = entries.firstOrNull { it.name == stored } ?: ARTWORK
    }
}

/** What Immersive Artwork shows behind the art. Stored by name. */
enum class ImmersiveBehindArt {
    BLUR,
    COVER_COLOURS,
    PLAIN,
    LIQUID,
    BLUR_GRADIENT,
    ;

    companion object {
        fun fromStored(stored: String?): ImmersiveBehindArt = entries.firstOrNull { it.name == stored } ?: BLUR
    }
}

/** Whether the Reflection look's mirror stays still, follows animated artwork a few times a second, or on every frame. */
enum class ReflectionMotion {
    OFF,
    SLOW,
    REAL_TIME,
    ;

    companion object {
        fun resolve(
            stored: String?,
            legacyMoving: Boolean,
        ): ReflectionMotion = entries.firstOrNull { it.name == stored } ?: if (legacyMoving) SLOW else OFF
    }
}

/** How Immersive Artwork draws the art. Stored by name; [FADE] and [AMBIENT] came last, so older versions read them as Fill. */
enum class ImmersiveArtworkLook {
    FILL,
    WHOLE_COVER,
    REFLECTION,
    FADE,
    AMBIENT,
    ;

    companion object {
        fun fromStored(stored: String?): ImmersiveArtworkLook = entries.firstOrNull { it.name == stored } ?: FILL
    }
}

enum class MusicPlayerBackgroundStyle {
    BLUR_GRADIENT,
    BLUR,
    GRADIENT,
    IMMERSIVE,
    DEFAULT,
    COLOR,
    COVER_COLOURS,
    MOVING_COLOURS,
    LIQUID,
    SHAPES,
    BLACK,
}

/** Which side of the fullscreen player a vertical swipe changes the playback speed on, in place of brightness or volume. */
enum class SpeedSwipeSide {
    OFF,
    LEFT,
    RIGHT,
}

/** The size a video starts with in fullscreen (#2990). */
enum class FullscreenPictureSize {
    FIT,
    FILL,
    ZOOM,
    LAST_USED,
}

internal fun resolveFullscreenPictureSize(
    stored: String?,
    zoomToFill: Boolean,
): FullscreenPictureSize =
    FullscreenPictureSize.entries.firstOrNull { it.name == stored }
        ?: if (zoomToFill) FullscreenPictureSize.ZOOM else FullscreenPictureSize.FIT

/** [chosen] itself, or for Last used the size in [lastUsed]; Fit until one was picked. */
internal fun fullscreenStartSize(
    chosen: FullscreenPictureSize,
    lastUsed: String?,
): FullscreenPictureSize =
    if (chosen == FullscreenPictureSize.LAST_USED) {
        FullscreenPictureSize.entries.firstOrNull { it.name == lastUsed && it != FullscreenPictureSize.LAST_USED }
            ?: FullscreenPictureSize.FIT
    } else {
        chosen
    }

/** What a two-finger pinch does to the video (#2859). */
enum class PinchZoomMode {
    OFF,
    ZOOM_IN,
    ZOOM_IN_OUT,
}

/** How quickly the players settle when they open or close (#2068). */
enum class PlayerSheetSpeed {
    STANDARD,
    FAST,
}

/** What tapping the background audio bar opens (#2289). */
enum class AudioBarTap {
    /** The full player, still sound only: every screen of the player, and no video decoded. */
    SOUND_ONLY_PLAYER,

    /** A card over the app with the transport and the player's panels inline; a swipe up still opens the player. */
    CONTROL_CARD,

    /** The full player with video back on, as before. */
    VIDEO,
    ;

    companion object {
        fun fromStored(stored: String?): AudioBarTap = entries.firstOrNull { it.name == stored } ?: SOUND_ONLY_PLAYER
    }
}

/**
 * How long a tap on the player waits before it shows the controls (#2254). [DOUBLE_TAP] waits for the
 * double-tap window to close, so the first tap of a double tap never shows them; the fixed delays are
 * shorter than that window, so a double tap that follows still seeks.
 */
enum class ControlsShowDelay(
    val storedMs: Int,
) {
    INSTANT(0),
    SHORT(100),
    MEDIUM(200),
    DOUBLE_TAP(-1),
    ;

    companion object {
        fun resolve(
            storedMs: Int?,
            waitForDoubleTap: Boolean?,
        ): ControlsShowDelay =
            entries.firstOrNull { it.storedMs == storedMs }
                ?: if (waitForDoubleTap ?: true) DOUBLE_TAP else INSTANT
    }
}

/** How a double-tap seek shows on the video: the tinted side zone, or a compact pill (#2254). */
enum class SeekIndicatorStyle {
    DOME,
    PILL,
}

/** How much one step of a speed swipe changes the speed by. */
val SPEED_SWIPE_STEPS = listOf(0.05f, 0.1f, 0.25f)
const val DEFAULT_SPEED_SWIPE_STEP = 0.1f

/** How fast dragging turns a 360 video, offered in the player settings. */
val SPHERICAL_DRAG_SPEEDS = listOf(1f, 1.5f, 2f, 3f)
const val DEFAULT_SPHERICAL_DRAG_SPEED = 1f

/** How much of a landscape fullscreen player the side panel takes, as a share of the window width. */
enum class FullscreenSidePanelWidth(
    val fraction: Float,
) {
    NARROW(0.25f),
    SMALL(0.33f),
    DEFAULT(0.42f),
    WIDE(0.5f),
}

/**
 * How much of the player's width each double-tap seek side takes. [reachesEdges] lets taps count right
 * up to the screen edges instead of leaving them to the back gesture.
 */
enum class DoubleTapSeekZone(
    val sideFraction: Float,
    val reachesEdges: Boolean = false,
) {
    NORMAL(1f / 3f),
    NARROW(1f / 4f),
    EDGE_TO_EDGE(1f / 3f, reachesEdges = true),
}

/** A mini bar swipe. The music bar only acts on [CLOSE], [NEXT] and [PREVIOUS]; it closes on the rest. */
enum class MiniBarSwipeAction {
    CLOSE,
    NEXT,
    PREVIOUS,
    WATCH_LATER,
    LIKE,
    DOWNLOAD,
    NOT_INTERESTED,
    REMOVE_FROM_QUEUE,
    ;

    val appliesToMusic: Boolean get() = this == CLOSE || this == NEXT || this == PREVIOUS

    companion object {
        fun fromString(value: String?): MiniBarSwipeAction = entries.firstOrNull { it.name == value } ?: CLOSE
    }
}

/** A swipe on a song in the music queue. */
enum class QueueSwipeAction {
    PLAY_NEXT,
    MOVE_TO_END,
    REMOVE,
    ;

    companion object {
        fun fromString(
            value: String?,
            default: QueueSwipeAction,
        ): QueueSwipeAction = entries.firstOrNull { it.name == value } ?: default
    }
}

/** What swiping a video in one of the viewer's playlists does. Off until the viewer picks one. */
enum class PlaylistSwipeAction {
    NONE,
    MOVE_TO_TOP,
    MOVE_TO_BOTTOM,
    REMOVE,
    ;

    companion object {
        fun fromString(value: String?): PlaylistSwipeAction = entries.firstOrNull { it.name == value } ?: NONE
    }
}

data class PlaylistSwipes(
    val left: PlaylistSwipeAction = PlaylistSwipeAction.NONE,
    val right: PlaylistSwipeAction = PlaylistSwipeAction.NONE,
)

/** How the volume and brightness read-outs are drawn mid-gesture. */
enum class GestureOverlayStyle {
    CIRCULAR,
    VERTICAL,
    HORIZONTAL,
    MINIMAL,
    SLIM,
}

enum class ShortsPlayerUiMode {
    DEFAULT,
    SIMPLE,
    IMPRESSIVE,
}

enum class SeekbarPaddingMode {
    FULL_WIDTH,
    SPACED,
    DEFAULT,
    CUSTOM,
}

/** Where the portrait player draws its thin progress bar while the controls are hidden (#1550). */
enum class IdleProgressBar {
    ON_VIDEO,
    BELOW_VIDEO,
    OFF,
}

internal fun resolveIdleProgressBar(stored: String?): IdleProgressBar =
    stored?.let { value -> IdleProgressBar.entries.firstOrNull { it.name == value } } ?: IdleProgressBar.ON_VIDEO

/** How the video seek bar follows a drag (#2823). */
enum class SeekBarDrag {
    /** A touch only grabs the bar; the playhead moves by the finger's travel, as in YouTube. */
    FROM_PLAYHEAD,

    /** A touch moves the playhead to the finger. */
    JUMP_TO_TOUCH,
}

internal fun resolveSeekBarDrag(stored: String?): SeekBarDrag =
    stored?.let { value -> SeekBarDrag.entries.firstOrNull { it.name == value } } ?: SeekBarDrag.FROM_PLAYHEAD

/** What a scrub shows above the bar: a filmstrip around the target, or the single frame under it. */
enum class ScrubPreviewStyle {
    STRIP,
    FRAME,
}

internal fun resolveScrubPreviewStyle(storedStyle: String?): ScrubPreviewStyle =
    storedStyle?.let { value -> runCatching { ScrubPreviewStyle.valueOf(value) }.getOrNull() }
        ?: ScrubPreviewStyle.STRIP

internal fun resolvePortraitSeekbarPaddingMode(storedMode: String?): SeekbarPaddingMode {
    val mode =
        storedMode?.let { value ->
            runCatching { SeekbarPaddingMode.valueOf(value) }.getOrNull()
        }
    return when (mode) {
        null -> SeekbarPaddingMode.FULL_WIDTH
        SeekbarPaddingMode.DEFAULT -> SeekbarPaddingMode.SPACED
        else -> mode
    }
}

internal fun resolveSeekbarHorizontalPaddingDp(
    mode: SeekbarPaddingMode,
    customPaddingDp: Int,
    defaultPaddingDp: Int,
    maxPaddingDp: Int,
): Int =
    when (mode) {
        SeekbarPaddingMode.FULL_WIDTH -> 0

        SeekbarPaddingMode.SPACED,
        SeekbarPaddingMode.DEFAULT,
        -> defaultPaddingDp

        SeekbarPaddingMode.CUSTOM -> customPaddingDp.coerceIn(0, maxPaddingDp)
    }

enum class HomeViewMode {
    GRID,
    LIST,
}

/**
 * How many cards the home grid puts on a row. [AUTO] keeps the responsive breakpoints; the rest
 * pin a count regardless of screen width. Only meaningful in [HomeViewMode.GRID].
 */
enum class HomeFeedColumns(
    val fixedCount: Int?,
) {
    AUTO(null),
    ONE(1),
    TWO(2),
    THREE(3),
}

enum class PlayerRelatedCardStyle {
    COMPACT,
    FULL_WIDTH,
}

/** How a feed's single phone column draws its cards: inset with rounded corners, or full width without. */
enum class VideoCardStyle {
    ROUNDED,
    FULL_WIDTH,
}

/** How big list-row thumbnails and Shorts are drawn; [SMALL] is about two thirds of [DEFAULT]. */
enum class ThumbnailSize {
    DEFAULT,
    SMALL,
}

/** When the bottom bar and the side rail name their tabs under the icons. */
enum class NavBarLabels {
    ALWAYS,
    SELECTED,
    NEVER,
}

/** A full-width bottom bar, or one floating above the content. */
enum class NavBarStyle {
    STANDARD,
    FLOATING,
}

data class NavBarLook(
    val style: NavBarStyle = NavBarStyle.STANDARD,
    val labels: NavBarLabels = NavBarLabels.ALWAYS,
    val scrub: Boolean = true,
    val iconPop: Boolean = false,
    val scroll: NavBarScroll = NavBarScroll.SHRINK,
    val miniBeside: Boolean = false,
    val bounce: Boolean = false,
    val colours: NavBarColours = NavBarColours.ACTIVE_THEME,
)

/** Whose colours the bottom bar takes: the app theme's, or the music player's while a song is open. */
enum class NavBarColours {
    ACTIVE_THEME,
    MUSIC_PLAYER,
}

/** What scrolling does to the floating bar, when the bar reacts to scrolling at all. */
enum class NavBarScroll {
    HIDE,
    SHRINK,
}

enum class SharedLinkAction {
    /** Play the video straight away, replacing what plays. */
    PLAY,

    /** Offer the video's menu while something plays, so the queue is not lost; otherwise play it. */
    ASK_WHILE_PLAYING,

    /** Always offer the video's menu. */
    ALWAYS_ASK,
}

const val LYRICS_ALIGN_LEFT = "left"
const val LYRICS_ALIGN_CENTER = "center"
const val LYRICS_ALIGN_RIGHT = "right"

/** Which followed channels fill the notification inbox. */
enum class InboxSource {
    ALL,
    BELLED,
}
