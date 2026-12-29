package io.github.aedev.flow.ui.screens.settings.appearance

import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.data.local.AppFontPreferences
import io.github.aedev.flow.data.local.AppFontSelection
import io.github.aedev.flow.data.local.AppUiModePreferences
import io.github.aedev.flow.data.local.DEFAULT_NAV_TAB_ORDER
import io.github.aedev.flow.data.local.DEFAULT_NEW_SETTINGS_HIGHLIGHT
import io.github.aedev.flow.data.local.DEFAULT_NEW_SETTINGS_HIGHLIGHT_HOURS
import io.github.aedev.flow.data.local.HomeFeedColumns
import io.github.aedev.flow.data.local.HomeViewMode
import io.github.aedev.flow.data.local.LoadingAnimation
import io.github.aedev.flow.data.local.LocalDataManager
import io.github.aedev.flow.data.local.NavBarColours
import io.github.aedev.flow.data.local.NavBarLabels
import io.github.aedev.flow.data.local.NavBarScroll
import io.github.aedev.flow.data.local.NavBarStyle
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.ThumbnailSize
import io.github.aedev.flow.data.local.VideoCardStyle
import io.github.aedev.flow.data.playlist.PlaylistCardColour
import io.github.aedev.flow.platform.AppIconController
import io.github.aedev.flow.platform.AppUiMode
import io.github.aedev.flow.ui.components.layout.navigation.NavigationVisibility
import io.github.aedev.flow.ui.screens.settings.SettingsViewModel
import io.github.aedev.flow.ui.theme.GridItemSize
import io.github.aedev.flow.ui.theme.ThemeMode
import io.github.aedev.flow.ui.theme.ThemeVariant
import io.github.aedev.flow.util.AppIcons
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** The Appearance page and its Navigation bar sub-page. */
@HiltViewModel
class AppearanceViewModel
    @Inject
    constructor(
        private val preferences: PlayerPreferences,
        private val uiModePreferences: AppUiModePreferences,
        private val appIconController: AppIconController,
        private val localDataManager: LocalDataManager,
        fontPreferences: AppFontPreferences,
    ) : SettingsViewModel() {
        val themeMode = localDataManager.themeMode.asState(ThemeMode.SYSTEM)
        val themeVariant = localDataManager.themeVariant.asState(ThemeVariant.DARK)
        val customThemeName = localDataManager.activeCustomTheme.map { it?.name }.asState(null)
        val interfaceMode = uiModePreferences.mode.asState(AppUiMode.AUTOMATIC)
        val font = fontPreferences.selection.asState(AppFontSelection())

        val homeViewMode = preferences.homeViewMode.asState(HomeViewMode.GRID)
        val homeColumns = preferences.homeFeedColumns.asState(HomeFeedColumns.AUTO)
        val gridItemSize =
            preferences.gridItemSize
                .map { raw -> GridItemSize.entries.firstOrNull { it.name == raw } ?: GridItemSize.BIG }
                .asState(GridItemSize.BIG)
        val libraryPreviews = preferences.libraryShelfPreviewsEnabled.asState(true)
        val separatePlaylists = preferences.separatePlaylistKinds.asState(false)
        val playlistCards = preferences.playlistsCompactCards.asState(false)
        val playlistCardColour = preferences.playlistCardColour.asState(PlaylistCardColour.ARTWORK)
        val appLogo = preferences.showAppLogoIcon.asState(true)
        val topBarProfile = preferences.showProfileInTopBar.asState(true)
        val topBarHideOnScroll = preferences.topBarHideOnScroll.asState(true)
        val videoCardStyle = preferences.videoCardStyle.asState(VideoCardStyle.ROUNDED)
        val thumbnailSize = preferences.thumbnailSize.asState(ThumbnailSize.DEFAULT)
        val settingsInProfileMenu = preferences.settingsInProfileMenu.asState(false)
        val topBarNotifications = preferences.showNotificationsInTopBar.asState(true)
        val groupBadges = preferences.showChannelGroupBadges.asState(false)
        val cardLikeButtons = preferences.videoCardActionsEnabled.asState(false)
        val cardMarkWatched = preferences.videoCardMarkWatchedEnabled.asState(false)
        val cardWatchProgress = preferences.showWatchProgress.asState(true)

        val shortsContent = preferences.shortsContentEnabled.asState(true)
        val navigationVisibility: StateFlow<NavigationVisibility> =
            combine(
                preferences.homeNavigationEnabled,
                preferences.shortsNavigationEnabled,
                preferences.musicNavigationEnabled,
                preferences.searchNavigationEnabled,
                preferences.categoriesNavigationEnabled,
            ) { home, shorts, music, search, categories ->
                NavigationVisibility(home = home, shorts = shorts, music = music, search = search, categories = categories)
            }.combine(preferences.downloadsNavigationEnabled) { visibility, downloads -> visibility.copy(downloads = downloads) }
                .combine(preferences.localMediaNavigationEnabled) { visibility, localMedia -> visibility.copy(localMedia = localMedia) }
                .asState(NavigationVisibility())
        val hideNavOnScroll = preferences.bottomNavHideOnScroll.asState(true)
        val navLabels = preferences.bottomNavLabels.asState(NavBarLabels.ALWAYS)
        val navStyle = preferences.bottomNavStyle.asState(NavBarStyle.STANDARD)
        val navColours = preferences.bottomNavColours.asState(NavBarColours.ACTIVE_THEME)
        val navScrub = preferences.bottomNavScrub.asState(true)
        val navIconPop = preferences.bottomNavIconPop.asState(false)
        val navBouncyPill = preferences.bottomNavBouncyPill.asState(false)
        val navScroll = preferences.bottomNavScroll.asState(NavBarScroll.SHRINK)
        val navMiniBeside = preferences.bottomNavMiniBeside.asState(false)
        val searchShowsNavBar = preferences.searchShowsNavBar.asState(false)
        val hideTopSearchWithTab = preferences.hideTopSearchWithTab.asState(false)
        val innerPagesShowNavBar = preferences.innerPagesShowNavBar.asState(false)
        val tabTapGoesBack = preferences.tabTapGoesBack.asState(true)
        val navTabOrder = preferences.navTabOrder.asState(DEFAULT_NAV_TAB_ORDER)
        val defaultNavTabIndex = preferences.defaultNavTabIndex.asState(0)

        private val _appIcon = MutableStateFlow(AppIcons.DEFAULT_SUFFIX)
        val appIcon: StateFlow<String> = _appIcon.asStateFlow()

        init {
            write { _appIcon.value = appIconController.activeSuffix() }
        }

        fun setInterfaceMode(mode: AppUiMode) = write { uiModePreferences.setMode(mode) }

        fun setAppIcon(suffix: String) =
            write {
                appIconController.apply(suffix)
                _appIcon.value = suffix
            }

        val skeletonGradient = localDataManager.skeletonGradient.asState(false)
        val loadingAnimation = localDataManager.loadingAnimation.asState(LoadingAnimation.PULSE)
        val barBlur = preferences.barBlur.asState(false)
        val marqueeEnabled = localDataManager.marqueeEnabled.asState(true)
        val classicLoadingIndicator = localDataManager.classicLoadingIndicator.asState(false)
        val haptics = preferences.hapticsEnabled.asState(true)
        val hapticsIgnoreSystem = preferences.hapticsIgnoreSystem.asState(false)
        val keepAnimations = preferences.animationsIgnoreSystem.asState(false)
        val newSettingsHighlight = preferences.newSettingsHighlight.asState(DEFAULT_NEW_SETTINGS_HIGHLIGHT)
        val newSettingsHours = preferences.newSettingsHighlightHours.asState(DEFAULT_NEW_SETTINGS_HIGHLIGHT_HOURS)

        fun setSkeletonGradient(enabled: Boolean) = write { localDataManager.setSkeletonGradient(enabled) }

        fun setLoadingAnimation(animation: LoadingAnimation) = write { localDataManager.setLoadingAnimation(animation) }

        fun setBarBlur(enabled: Boolean) = write { preferences.setBarBlur(enabled) }

        fun setMarqueeEnabled(enabled: Boolean) = write { localDataManager.setMarqueeEnabled(enabled) }

        fun setClassicLoadingIndicator(enabled: Boolean) = write { localDataManager.setClassicLoadingIndicator(enabled) }

        fun setHaptics(enabled: Boolean) = write { preferences.setHapticsEnabled(enabled) }

        fun setHapticsIgnoreSystem(enabled: Boolean) = write { preferences.setHapticsIgnoreSystem(enabled) }

        fun setKeepAnimations(enabled: Boolean) = write { preferences.setAnimationsIgnoreSystem(enabled) }

        fun setNewSettingsHighlight(enabled: Boolean) = write { preferences.setNewSettingsHighlight(enabled) }

        fun setNewSettingsHours(hours: Int) = write { preferences.setNewSettingsHighlightHours(hours) }

        fun setHomeViewMode(mode: HomeViewMode) = write { preferences.setHomeViewMode(mode) }

        fun setHomeColumns(columns: HomeFeedColumns) = write { preferences.setHomeFeedColumns(columns) }

        fun setGridItemSize(size: GridItemSize) = write { preferences.setGridItemSize(size.name) }

        fun setLibraryPreviews(enabled: Boolean) = write { preferences.setLibraryShelfPreviewsEnabled(enabled) }

        fun setSeparatePlaylists(enabled: Boolean) = write { preferences.setSeparatePlaylistKinds(enabled) }

        fun setPlaylistCards(enabled: Boolean) = write { preferences.setPlaylistsCompactCards(enabled) }

        fun setPlaylistCardColour(colour: PlaylistCardColour) = write { preferences.setPlaylistCardColour(colour) }

        fun setAppLogo(enabled: Boolean) = write { preferences.setShowAppLogoIcon(enabled) }

        fun setTopBarProfile(enabled: Boolean) = write { preferences.setShowProfileInTopBar(enabled) }

        fun setSettingsInProfileMenu(enabled: Boolean) = write { preferences.setSettingsInProfileMenu(enabled) }

        fun setTopBarNotifications(enabled: Boolean) = write { preferences.setShowNotificationsInTopBar(enabled) }

        fun setGroupBadges(enabled: Boolean) = write { preferences.setShowChannelGroupBadges(enabled) }

        fun setCardLikeButtons(enabled: Boolean) = write { preferences.setVideoCardActionsEnabled(enabled) }

        fun setCardMarkWatched(enabled: Boolean) = write { preferences.setVideoCardMarkWatchedEnabled(enabled) }

        fun setCardWatchProgress(enabled: Boolean) = write { preferences.setShowWatchProgress(enabled) }

        fun setHomeTab(enabled: Boolean) = write { preferences.setHomeNavigationEnabled(enabled) }

        fun setShortsTab(enabled: Boolean) = write { preferences.setShortsNavigationEnabled(enabled) }

        fun setMusicTab(enabled: Boolean) = write { preferences.setMusicNavigationEnabled(enabled) }

        fun setSearchTab(enabled: Boolean) = write { preferences.setSearchNavigationEnabled(enabled) }

        fun setExploreTab(enabled: Boolean) = write { preferences.setCategoriesNavigationEnabled(enabled) }

        fun setDownloadsTab(enabled: Boolean) = write { preferences.setDownloadsNavigationEnabled(enabled) }

        fun setLocalMediaTab(enabled: Boolean) = write { preferences.setLocalMediaNavigationEnabled(enabled) }

        fun setHideNavOnScroll(enabled: Boolean) = write { preferences.setBottomNavHideOnScroll(enabled) }

        fun setTopBarHideOnScroll(enabled: Boolean) = write { preferences.setTopBarHideOnScroll(enabled) }

        fun setVideoCardStyle(style: VideoCardStyle) = write { preferences.setVideoCardStyle(style) }

        fun setThumbnailSize(size: ThumbnailSize) = write { preferences.setThumbnailSize(size) }

        fun setNavLabels(labels: NavBarLabels) = write { preferences.setBottomNavLabels(labels) }

        fun setNavStyle(style: NavBarStyle) = write { preferences.setBottomNavStyle(style) }

        fun setNavColours(colours: NavBarColours) = write { preferences.setBottomNavColours(colours) }

        fun setNavScrub(enabled: Boolean) = write { preferences.setBottomNavScrub(enabled) }

        fun setNavIconPop(enabled: Boolean) = write { preferences.setBottomNavIconPop(enabled) }

        fun setNavBouncyPill(enabled: Boolean) = write { preferences.setBottomNavBouncyPill(enabled) }

        fun setNavScroll(scroll: NavBarScroll) = write { preferences.setBottomNavScroll(scroll) }

        fun setNavMiniBeside(enabled: Boolean) = write { preferences.setBottomNavMiniBeside(enabled) }

        fun setSearchShowsNavBar(enabled: Boolean) = write { preferences.setSearchShowsNavBar(enabled) }

        fun setHideTopSearchWithTab(enabled: Boolean) = write { preferences.setHideTopSearchWithTab(enabled) }

        fun setInnerPagesShowNavBar(enabled: Boolean) = write { preferences.setInnerPagesShowNavBar(enabled) }

        fun setTabTapGoesBack(enabled: Boolean) = write { preferences.setTabTapGoesBack(enabled) }

        fun setNavTabOrder(order: List<Int>) = write { preferences.setNavTabOrder(order) }

        fun setDefaultNavTab(index: Int) = write { preferences.setDefaultNavTabIndex(index) }
    }
