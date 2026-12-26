import SwiftUI

struct LibraryView: View {
    @EnvironmentObject private var store: LocalStore
    @EnvironmentObject private var neuro: FlowNeuroEngine
    @EnvironmentObject private var player: FlowPlayerManager

    private enum LibraryFilter: String, CaseIterable, Identifiable {
        case all = "Recents"
        case downloaded = "Downloaded"
        case playlists = "Playlists"
        var id: String { rawValue }
    }

    @State private var selectedFilter: LibraryFilter = .all
    @State private var showNewPlaylistAlert = false
    @State private var newPlaylistName = ""
    @State private var showProfileSwitcher = false

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 20) {
                topBar
                profileHeader
                quickActionPills

                if store.isIncognito {
                    incognitoPausedCard
                } else if !store.history.isEmpty {
                    historyCarousel
                }

                librarySectionHeader

                switch selectedFilter {
                case .all:
                    allLibraryRows
                case .downloaded:
                    downloadedRows
                case .playlists:
                    playlistRows
                }
            }
            .padding(.bottom, 110)
        }
        .toolbar(.hidden, for: .navigationBar)
        .sheet(isPresented: $showProfileSwitcher) {
            ProfileSwitcherSheet()
                .environmentObject(store)
                .presentationDetents([.medium, .large])
                .presentationDragIndicator(.visible)
        }
        .alert("New Playlist", isPresented: $showNewPlaylistAlert) {
            TextField("Playlist name", text: $newPlaylistName)
            Button("Create") {
                store.createPlaylist(name: newPlaylistName)
            }
            Button("Cancel", role: .cancel) {}
        }
    }

    // MARK: - Top Bar (Bell, Search, Settings)

    private var topBar: some View {
        HStack(spacing: 10) {
            Text("You")
                .font(.title3.weight(.heavy))
                .tracking(-0.3)

            Spacer()

            NavigationLink(value: AppRoute.notifications) {
                ZStack(alignment: .topTrailing) {
                    Image(systemName: "bell")
                        .font(.system(size: 19, weight: .medium))
                        .foregroundStyle(.primary)
                        .padding(6)

                    if store.unreadNotificationCount > 0 {
                        Text(store.unreadNotificationCount > 9 ? "9+" : "\(store.unreadNotificationCount)")
                            .font(.system(size: 10, weight: .bold))
                            .foregroundStyle(.white)
                            .padding(.horizontal, 4)
                            .padding(.vertical, 1)
                            .background(Color.red, in: Capsule())
                            .offset(x: 2, y: 1)
                    }
                }
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Notifications")

            NavigationLink(value: AppRoute.search) {
                Image(systemName: "magnifyingglass")
                    .font(.system(size: 19, weight: .medium))
                    .foregroundStyle(.primary)
                    .padding(6)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Search")

            NavigationLink(value: AppRoute.settings) {
                Image(systemName: "gearshape")
                    .font(.system(size: 19, weight: .medium))
                    .foregroundStyle(.primary)
                    .padding(6)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Settings")
        }
        .padding(.horizontal, 14)
        .padding(.top, 8)
    }

    // MARK: - Profile Header

    private var profileHeader: some View {
        Button {
            showProfileSwitcher = true
        } label: {
            HStack(spacing: 14) {
                ZStack {
                    Circle()
                        .fill(store.isIncognito
                              ? Color.secondary.opacity(0.35)
                              : FlowProfile.swiftUIColor(for: store.activeProfile.colorName))
                        .frame(width: 64, height: 64)
                    if store.isIncognito {
                        Image(systemName: "eyeglasses")
                            .font(.title2.weight(.bold))
                            .foregroundStyle(.white)
                    } else {
                        Text(store.activeProfile.initial)
                            .font(.title.bold())
                            .foregroundStyle(.white)
                    }
                }

                VStack(alignment: .leading, spacing: 3) {
                    Text(store.isIncognito ? "You're incognito" : store.activeProfile.name)
                        .font(.title2.weight(.bold))
                        .foregroundStyle(.primary)
                    Text(store.isIncognito
                         ? "History & taste paused • Tap to exit"
                         : "\(store.history.count) watched • \(store.subscriptions.count) subs • \(store.profiles.count) profile\(store.profiles.count == 1 ? "" : "s")")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
                Spacer()
                Image(systemName: "chevron.right")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(.tertiary)
            }
            .padding(.horizontal, 14)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private var incognitoPausedCard: some View {
        HStack(spacing: 12) {
            Image(systemName: "eyeglasses")
                .font(.title3)
                .foregroundStyle(.primary)
            VStack(alignment: .leading, spacing: 2) {
                Text("Incognito Mode is On")
                    .font(.subheadline.weight(.semibold))
                Text("Videos and searches won't be saved to your profile or affect recommendations.")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
            Spacer()
        }
        .padding(14)
        .background(Color(.secondarySystemBackground), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .padding(.horizontal, 14)
    }

    private var quickActionPills: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 10) {
                Button {
                    showProfileSwitcher = true
                } label: {
                    Label("Switch account", systemImage: "person.2.crop.square.stack")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.primary)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 9)
                        .background(Color(.secondarySystemBackground), in: Capsule())
                }
                .buttonStyle(.plain)

                Button {
                    store.setIncognito(!store.isIncognito)
                } label: {
                    Label(
                        store.isIncognito ? "Turn off Incognito" : "Turn on Incognito",
                        systemImage: "eyeglasses"
                    )
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(store.isIncognito ? Color(.systemBackground) : Color.primary)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 9)
                    .background(
                        store.isIncognito ? Color.primary : Color(.secondarySystemBackground),
                        in: Capsule()
                    )
                }
                .buttonStyle(.plain)

                NavigationLink(value: AppRoute.subscriptions) {
                    Label("Subscriptions", systemImage: "person.2")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.primary)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 9)
                        .background(Color(.secondarySystemBackground), in: Capsule())
                }
                .buttonStyle(.plain)

                NavigationLink(value: AppRoute.tasteDashboard) {
                    Label("Your Taste (\(neuro.state.totalInteractions))", systemImage: "sparkles")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.primary)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 9)
                        .background(Color(.secondarySystemBackground), in: Capsule())
                }
                .buttonStyle(.plain)

                Button {
                    newPlaylistName = ""
                    showNewPlaylistAlert = true
                } label: {
                    Label("New Playlist", systemImage: "plus")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.primary)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 9)
                        .background(Color(.secondarySystemBackground), in: Capsule())
                }
                .buttonStyle(.plain)
            }
            .padding(.horizontal, 14)
        }
    }

    // MARK: - History Carousel (matches video 00:04–00:06)

    private var historyCarousel: some View {
        VStack(alignment: .leading, spacing: 10) {
            NavigationLink(value: AppRoute.history) {
                HStack(spacing: 4) {
                    Text("History")
                        .font(.title3.weight(.bold))
                        .foregroundStyle(.primary)
                    Image(systemName: "chevron.right")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.secondary)
                    Spacer()
                }
                .padding(.horizontal, 14)
            }
            .buttonStyle(.plain)

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(alignment: .top, spacing: 12) {
                    ForEach(store.history.prefix(12)) { entry in
                        historyCard(entry)
                    }
                }
                .padding(.horizontal, 14)
            }
        }
    }

    private func historyCard(_ entry: HistoryEntry) -> some View {
        let video = entry.video
        let progress = entry.completionRatio > 0.05 ? min(1.0, entry.completionRatio) : 0
        return Button {
            player.playVideo(video)
        } label: {
            VStack(alignment: .leading, spacing: 6) {
                Color.clear
                    .aspectRatio(16.0 / 9.0, contentMode: .fit)
                    .frame(width: 158)
                    .overlay(
                        ZStack(alignment: .bottomTrailing) {
                            AsyncThumbView(url: video.highResThumbnailURL, cornerRadius: 0, maxPixelSize: 380)
                                .frame(maxWidth: .infinity, maxHeight: .infinity)
                                .clipped()

                            if !video.durationText.isEmpty {
                                Text(video.durationText)
                                    .font(.system(size: 10, weight: .bold).monospacedDigit())
                                    .foregroundStyle(.white)
                                    .padding(.horizontal, 5)
                                    .padding(.vertical, 2)
                                    .background(Color.black.opacity(0.80), in: RoundedRectangle(cornerRadius: 4, style: .continuous))
                                    .padding(5)
                            }

                            if progress > 0 {
                                GeometryReader { geo in
                                    Rectangle()
                                        .fill(Color.red)
                                        .frame(width: geo.size.width * progress, height: 3)
                                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomLeading)
                                }
                                .allowsHitTesting(false)
                            }
                        }
                    )
                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))

                HStack(alignment: .top, spacing: 4) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(video.title)
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(.primary)
                            .lineLimit(2)
                            .multilineTextAlignment(.leading)

                        Text(store.resolvedChannelName(channelId: video.channelId, current: video.channelName))
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }
                    Spacer(minLength: 0)
                }
                .frame(width: 158, alignment: .leading)
            }
        }
        .buttonStyle(.plain)
    }

    // MARK: - Library Filter Section

    private var librarySectionHeader: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Library")
                .font(.title3.weight(.bold))
                .padding(.horizontal, 14)

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(LibraryFilter.allCases) { filter in
                        let active = selectedFilter == filter
                        Button {
                            selectedFilter = filter
                        } label: {
                            Text(filter.rawValue)
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(active ? Color(.systemBackground) : Color.primary)
                                .padding(.horizontal, 14)
                                .padding(.vertical, 7)
                                .background(
                                    active ? Color.primary : Color(.secondarySystemBackground),
                                    in: RoundedRectangle(cornerRadius: 10, style: .continuous)
                                )
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.horizontal, 14)
            }
        }
    }

    private var allLibraryRows: some View {
        VStack(spacing: 12) {
            NavigationLink(value: AppRoute.favorites) {
                libraryTileRow(
                    title: "Favorites",
                    subtitle: "\(store.favorites.count) videos • Private",
                    thumbURL: store.favorites.first?.highResThumbnailURL,
                    systemImage: "heart.fill",
                    tint: .red
                )
            }
            .buttonStyle(.plain)

            NavigationLink(value: AppRoute.downloads) {
                libraryTileRow(
                    title: "Offline Downloads",
                    subtitle: "\(store.downloads.count) saved • Available offline",
                    thumbURL: store.downloads.first?.video.highResThumbnailURL,
                    systemImage: "arrow.down.circle.fill",
                    tint: .blue
                )
            }
            .buttonStyle(.plain)

            NavigationLink(value: AppRoute.bookmarkedShorts) {
                libraryTileRow(
                    title: "Saved Shorts",
                    subtitle: "\(store.bookmarkedShorts.count) shorts • Private",
                    thumbURL: store.bookmarkedShorts.first?.highResThumbnailURL,
                    systemImage: "bookmark.fill",
                    tint: .orange
                )
            }
            .buttonStyle(.plain)

            playlistRows
        }
        .padding(.horizontal, 14)
    }

    private var downloadedRows: some View {
        VStack(spacing: 12) {
            if store.downloads.isEmpty {
                ContentUnavailableView("No Offline Downloads", systemImage: "arrow.down.circle")
                    .padding(.vertical, 24)
            } else {
                ForEach(store.downloads) { dl in
                    VStack(alignment: .leading, spacing: 4) {
                        CompactVideoRow(video: dl.video)
                        Text("\(dl.qualityLabel) • \(FlowFormat.byteSize(dl.byteSize))")
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    }
                }
            }
        }
        .padding(.horizontal, 14)
    }

    private var playlistRows: some View {
        VStack(spacing: 12) {
            if store.playlists.isEmpty && selectedFilter == .playlists {
                ContentUnavailableView(
                    "No Playlists Yet",
                    systemImage: "music.note.list",
                    description: Text("Tap New Playlist or import your Google Takeout ZIP.")
                )
                .padding(.vertical, 24)
            } else {
                ForEach(store.playlists) { playlist in
                    NavigationLink(value: AppRoute.localPlaylist(playlist.id)) {
                        libraryTileRow(
                            title: playlist.name,
                            subtitle: "\(playlist.items.count) videos • Private",
                            thumbURL: playlist.items.first?.highResThumbnailURL,
                            systemImage: "list.bullet.rectangle.fill",
                            tint: .secondary
                        )
                    }
                    .buttonStyle(.plain)
                }
            }
        }
        .padding(.horizontal, selectedFilter == .playlists ? 14 : 0)
    }

    private func libraryTileRow(
        title: String,
        subtitle: String,
        thumbURL: URL?,
        systemImage: String,
        tint: Color
    ) -> some View {
        HStack(spacing: 14) {
            ZStack {
                if let thumbURL {
                    AsyncThumbView(url: thumbURL, contentMode: .fill, cornerRadius: 10, maxPixelSize: 320)
                        .frame(width: 128, height: 72)
                        .clipped()
                } else {
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .fill(Color(.secondarySystemBackground))
                        .frame(width: 128, height: 72)
                        .overlay(
                            Image(systemName: systemImage)
                                .font(.title2)
                                .foregroundStyle(tint)
                        )
                }
            }

            VStack(alignment: .leading, spacing: 4) {
                Text(title)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(.primary)
                    .lineLimit(2)
                Text(subtitle)
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
            }

            Spacer()

            Image(systemName: "chevron.right")
                .font(.caption.weight(.semibold))
                .foregroundStyle(.tertiary)
        }
        .contentShape(Rectangle())
    }
}

enum LibraryCollectionKind {
    case history
    case favorites
    case downloads
    case shorts
}

struct LibraryCollectionView: View {
    let kind: LibraryCollectionKind
    @EnvironmentObject private var store: LocalStore

    private var title: String {
        switch kind {
        case .history: return "Watch History"
        case .favorites: return "Favorites"
        case .downloads: return "Offline Downloads"
        case .shorts: return "Bookmarked Shorts"
        }
    }

    var body: some View {
        List {
            switch kind {
            case .history:
                if store.history.isEmpty {
                    ContentUnavailableView("No History", systemImage: "clock")
                } else {
                    ForEach(store.history) { entry in
                        CompactVideoRow(video: entry.video)
                    }
                }
            case .favorites:
                if store.favorites.isEmpty {
                    ContentUnavailableView("No Favorites", systemImage: "heart")
                } else {
                    ForEach(store.favorites) { video in
                        CompactVideoRow(video: video)
                    }
                }
            case .downloads:
                if store.downloads.isEmpty {
                    ContentUnavailableView("No Offline Downloads", systemImage: "arrow.down.circle")
                } else {
                    ForEach(store.downloads) { dl in
                        VStack(alignment: .leading, spacing: 4) {
                            CompactVideoRow(video: dl.video)
                            Text("\(dl.qualityLabel) • \(FlowFormat.byteSize(dl.byteSize))")
                                .font(.caption2)
                                .foregroundStyle(.secondary)
                        }
                        .swipeActions {
                            Button(role: .destructive) {
                                store.removeDownload(videoId: dl.video.id)
                            } label: {
                                Label("Delete", systemImage: "trash")
                            }
                        }
                    }
                }
            case .shorts:
                if store.bookmarkedShorts.isEmpty {
                    ContentUnavailableView("No Bookmarked Shorts", systemImage: "bookmark")
                } else {
                    ForEach(store.bookmarkedShorts) { s in
                        CompactVideoRow(video: s)
                    }
                }
            }
        }
        .listStyle(.plain)
        .navigationTitle(title)
        .toolbar {
            if kind == .history && !store.history.isEmpty {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Clear", role: .destructive) {
                        store.clearHistory()
                    }
                }
            }
        }
    }
}
