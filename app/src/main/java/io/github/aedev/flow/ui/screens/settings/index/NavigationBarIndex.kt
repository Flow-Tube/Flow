package io.github.aedev.flow.ui.screens.settings.index

import io.github.aedev.flow.R
import io.github.aedev.flow.ui.components.settings.SettingEntry
import io.github.aedev.flow.ui.components.settings.SettingsDestination

internal object NavigationBarIndex {
    private val page = SettingsDestination.NAVIGATION_BAR

    private fun tab(
        key: String,
        title: Int,
        summary: Int,
    ) = SettingEntry(
        key = "navigation_bar.$key",
        title = title,
        summary = summary,
        keywords = R.string.settings_keywords_nav_bar,
        section = R.string.settings_section_tabs,
        destination = page,
    )

    val home = tab("home", R.string.settings_home_nav_tab_title, R.string.settings_home_nav_tab_subtitle)
    val shorts = tab("shorts", R.string.settings_shorts_nav_tab_title, R.string.settings_shorts_nav_tab_subtitle)
    val music = tab("music", R.string.settings_music_nav_tab_title, R.string.settings_music_nav_tab_subtitle)
    val search = tab("search", R.string.settings_search_nav_tab_title, R.string.settings_search_nav_tab_subtitle)
    val hideTopSearch =
        SettingEntry(
            key = "navigation_bar.hide_top_search",
            title = R.string.settings_nav_hide_top_search_title,
            summary = R.string.settings_nav_hide_top_search_summary,
            keywords = R.string.settings_keywords_nav_bar,
            section = R.string.settings_section_tabs,
            destination = page,
            revealVia = search.key,
        )
    val explore = tab("explore", R.string.settings_categories_nav_tab_title, R.string.settings_categories_nav_tab_subtitle)
    val downloads = tab("downloads", R.string.settings_downloads_nav_tab_title, R.string.settings_downloads_nav_tab_subtitle)
    val localMedia = tab("local_media", R.string.settings_local_media_nav_tab_title, R.string.settings_local_media_nav_tab_subtitle)
    val hideOnScroll =
        SettingEntry(
            key = "navigation_bar.hide_on_scroll",
            title = R.string.content_settings_navbar_hide_on_scroll_title,
            summary = R.string.content_settings_navbar_hide_on_scroll_subtitle,
            keywords = R.string.settings_keywords_nav_bar,
            section = R.string.settings_section_tabs,
            destination = page,
        )
    val showOnSearch =
        SettingEntry(
            key = "navigation_bar.show_on_search",
            title = R.string.content_settings_navbar_show_on_search_title,
            summary = R.string.content_settings_navbar_show_on_search_subtitle,
            keywords = R.string.settings_keywords_nav_bar,
            section = R.string.settings_section_tabs,
            destination = page,
        )
    val style =
        SettingEntry(
            key = "navigation_bar.style",
            title = R.string.settings_nav_style_title,
            summary = R.string.settings_nav_style_summary,
            keywords = R.string.settings_keywords_nav_style,
            section = R.string.settings_section_style,
            destination = page,
        )
    val colours =
        SettingEntry(
            key = "navigation_bar.colours",
            title = R.string.settings_nav_colours_title,
            summary = R.string.settings_nav_colours_summary,
            keywords = R.string.settings_keywords_nav_colours,
            section = R.string.settings_section_style,
            destination = page,
        )
    val labels =
        SettingEntry(
            key = "navigation_bar.labels",
            title = R.string.settings_nav_labels_title,
            summary = R.string.settings_nav_labels_summary,
            keywords = R.string.settings_keywords_nav_labels,
            section = R.string.settings_section_style,
            destination = page,
        )
    val scroll =
        SettingEntry(
            key = "navigation_bar.scroll",
            title = R.string.settings_nav_scroll_title,
            summary = R.string.settings_nav_scroll_summary,
            keywords = R.string.settings_keywords_nav_style,
            section = R.string.settings_section_style,
            destination = page,
            revealVia = style.key,
        )
    val miniBeside =
        SettingEntry(
            key = "navigation_bar.mini_beside",
            title = R.string.settings_nav_mini_beside_title,
            summary = R.string.settings_nav_mini_beside_summary,
            keywords = R.string.settings_keywords_nav_style,
            section = R.string.settings_section_style,
            destination = page,
            revealVia = style.key,
        )
    val scrub =
        SettingEntry(
            key = "navigation_bar.scrub",
            title = R.string.settings_nav_scrub_title,
            summary = R.string.settings_nav_scrub_summary,
            keywords = R.string.settings_keywords_nav_style,
            section = R.string.settings_section_style,
            destination = page,
        )
    val bouncyPill =
        SettingEntry(
            key = "navigation_bar.bouncy_pill",
            title = R.string.settings_nav_bouncy_pill_title,
            summary = R.string.settings_nav_bouncy_pill_summary,
            keywords = R.string.settings_keywords_nav_style,
            section = R.string.settings_section_style,
            destination = page,
        )
    val iconPop =
        SettingEntry(
            key = "navigation_bar.icon_pop",
            title = R.string.settings_nav_icon_pop_title,
            summary = R.string.settings_nav_icon_pop_summary,
            keywords = R.string.settings_keywords_nav_style,
            section = R.string.settings_section_style,
            destination = page,
            revealVia = style.key,
        )
    val showOnOtherPages =
        SettingEntry(
            key = "navigation_bar.show_on_other_pages",
            title = R.string.content_settings_navbar_show_on_other_pages_title,
            summary = R.string.content_settings_navbar_show_on_other_pages_subtitle,
            keywords = R.string.settings_keywords_nav_bar,
            section = R.string.settings_section_tabs,
            destination = page,
        )
    val tapGoesBack =
        SettingEntry(
            key = "navigation_bar.tap_goes_back",
            title = R.string.settings_nav_tap_goes_back_title,
            summary = R.string.settings_nav_tap_goes_back_summary,
            keywords = R.string.settings_keywords_nav_bar,
            section = R.string.settings_section_tabs,
            destination = page,
        )
    val order =
        SettingEntry(
            key = "navigation_bar.order",
            title = R.string.content_settings_nav_order_title,
            summary = R.string.content_settings_nav_order_subtitle,
            section = R.string.settings_section_tab_order,
            destination = page,
        )

    val all =
        listOf(
            style,
            colours,
            labels,
            scroll,
            miniBeside,
            scrub,
            bouncyPill,
            iconPop,
            home,
            shorts,
            music,
            search,
            hideTopSearch,
            explore,
            downloads,
            localMedia,
            hideOnScroll,
            showOnSearch,
            showOnOtherPages,
            tapGoesBack,
            order,
        )
}
