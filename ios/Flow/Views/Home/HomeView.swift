import SwiftUI

struct HomeView: View {
    @EnvironmentObject private var store: LocalStore
    @EnvironmentObject private var neuro: FlowNeuroEngine
    @EnvironmentObject private var player: FlowPlayerManager

    @State private var selectedCategory: HomeCategoryTab = .home
    @State private var videos: [VideoItem] = []
    @State private var shorts: [VideoItem] = []
    @State private var subShelf: [VideoItem] = []
    @State private var topicLabel: String?
    @State private var engineLabel: String = "FlowNeuro"
    @State private var isLoading: Bool = false
    @State private var errorMessage: String?

    var body: some View {
        VStack(spacing: 0) {
            youtubeTopBar
            categoryTabBar
            Divider().opacity(0.25)

            ScrollView {
                LazyVStack(alignment: .leading, spacing: 20) {
                    if store.subscriptions.isEmpty && neuro.state.totalInteractions < 5 && selectedCategory == .home {
                        onboardingBanner
                            .padding(.top, 8)
                    }

                    if !store.continueWatching.isEmpty && selectedCategory == .home {
                        continueWatchingShelf
                    }

                    if !subShelf.isEmpty && selectedCategory == .home {
                        subscriptionsShelf
                    }

                    if let topicLabel, selectedCategory == .home {
                        HStack(spacing: 6) {
                            Image(systemName: "sparkles")
                                .font(.caption2)
                                .foregroundStyle(.red)
                            Text("For your taste: \(topicLabel)")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(.secondary)
                            Spacer()
                            Text(engineLabel)
                                .font(.caption2)
                                .foregroundStyle(.tertiary)
                        }
                        .padding(.horizontal, 14)
                    }

                    if isLoading && videos.isEmpty {
                        ProgressView("Building your feed…")
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 64)
                    } else if let errorMessage, videos.isEmpty {
                        ContentUnavailableView {
                            Label("Couldn't Load Feed", systemImage: "wifi.exclamationmark")
                        } description: {
                            Text(errorMessage)
                        } actions: {
                            Button("Retry") {
                                Task { await loadFeed(force: true) }
                            }
                            .flowGlassProminentButtonStyle()
                        }
                        .padding(.vertical, 40)
                    } else if selectedCategory == .subs && store.subscriptions.isEmpty {
                        ContentUnavailableView(
                            "No Subscriptions Yet",
                            systemImage: "person.2.slash",
                            description: Text("Import your Google Takeout ZIP in Settings or subscribe to channels locally.")
                        )
                        .padding(.vertical, 52)
                    } else {
                        // First video(s), then 2-column Shorts shelf (YouTube vibe, zero ads!)
                        ForEach(Array(videos.enumerated()), id: \.element.id) { idx, video in
                            VideoCardView(video: video, edgeToEdge: true) {
                                neuro.recordNotInterested(video: video)
                                withAnimation {
                                    videos.removeAll(where: { $0.id == video.id })
                                }
                            }

                            if idx == 1 && !shorts.isEmpty && selectedCategory == .home {
                                shortsGridShelf
                            }
                        }

                        if videos.count <= 1 && !shorts.isEmpty && selectedCategory == .home {
                            shortsGridShelf
                        }
                    }
                }
                .padding(.bottom, 110)
            }
            .refreshable {
                await loadFeed(force: true)
            }
        }
        .toolbar(.hidden, for: .navigationBar)
        .task {
            if videos.isEmpty {
                await loadFeed(force: false)
            }
        }
    }

    // MARK: - YouTube-Style Top Bar (Logo + Bell Badge + Search — NO ads, NO "+" button)

    private var youtubeTopBar: some View {
        HStack(spacing: 10) {
            HStack(spacing: 6) {
                ZStack {
                    RoundedRectangle(cornerRadius: 7, style: .continuous)
                        .fill(Color.red)
                        .frame(width: 30, height: 21)
                    Image(systemName: "play.fill")
                        .font(.system(size: 11, weight: .bold))
                        .foregroundStyle(.white)
                }
                Text("Flow")
                    .font(.title3.weight(.heavy))
                    .tracking(-0.4)
            }

            Spacer()

            NavigationLink(value: AppRoute.notifications) {
                ZStack(alignment: .topTrailing) {
                    Image(systemName: "bell")
                        .font(.system(size: 20, weight: .medium))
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
                    .font(.system(size: 20, weight: .medium))
                    .foregroundStyle(.primary)
                    .padding(6)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Search")
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 8)
    }

    // MARK: - Underline Category Strip (Home | Subs | Music | Live | Podcasts | ...)

    private var categoryTabBar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 22) {
                ForEach(HomeCategoryTab.allCases) { tab in
                    let isSelected = (selectedCategory == tab)
                    Button {
                        if selectedCategory != tab {
                            selectedCategory = tab
                            Task { await loadFeed(force: true) }
                        }
                    } label: {
                        VStack(spacing: 8) {
                            Text(tab.rawValue)
                                .font(.system(size: 15, weight: isSelected ? .bold : .medium))
                                .foregroundStyle(isSelected ? Color.primary : Color.secondary)
                            Rectangle()
                                .fill(isSelected ? Color.red : Color.clear)
                                .frame(height: 2.5)
                        }
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 14)
            .padding(.top, 4)
        }
    }

    // MARK: - 2-Column Shorts Shelf inside Home

    private var shortsGridShelf: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 6) {
                Image(systemName: "play.square.stack.fill")
                    .foregroundStyle(.red)
                Text("Shorts")
                    .font(.headline.bold())
                Spacer()
                Text(engineLabel)
                    .font(.caption2.weight(.medium))
                    .foregroundStyle(.secondary)
            }
            .padding(.horizontal, 14)

            LazyVGrid(columns: [GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10)], spacing: 10) {
                ForEach(shorts.prefix(4)) { short in
                    Button {
                        player.playVideo(short)
                    } label: {
                        ZStack(alignment: .bottomLeading) {
                            AsyncThumbView(url: short.highResThumbnailURL, cornerRadius: 12)
                                .aspectRatio(9.0 / 15.0, contentMode: .fill)
                                .clipped()

                            LinearGradient(
                                colors: [.clear, .clear, Color.black.opacity(0.75)],
                                startPoint: .top,
                                endPoint: .bottom
                            )

                            VStack(alignment: .leading, spacing: 4) {
                                Text("New")
                                    .font(.caption2.weight(.bold))
                                    .foregroundStyle(.white)
                                    .padding(.horizontal, 7)
                                    .padding(.vertical, 2)
                                    .background(Color.black.opacity(0.55), in: Capsule())
                                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                                    .padding(8)

                                Text(short.title)
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(.white)
                                    .lineLimit(2)
                                    .multilineTextAlignment(.leading)
                                    .padding(.horizontal, 8)
                                    .padding(.bottom, 8)
                            }
                        }
                        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 14)
        }
    }

    private var onboardingBanner: some View {
        NavigationLink(value: AppRoute.settings) {
            HStack(spacing: 12) {
                Image(systemName: "square.and.arrow.down.on.square.fill")
                    .font(.title2)
                    .foregroundStyle(.red)
                VStack(alignment: .leading, spacing: 2) {
                    Text("Import Your YouTube Takeout ZIP")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.primary)
                    Text("Bring your whole watch history, subs & playlists in one go — seeds your feed privately.")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .lineLimit(2)
                }
                Spacer()
                Image(systemName: "chevron.right")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(.tertiary)
            }
            .padding(14)
            .flowGlassRounded(cornerRadius: 16, interactive: true)
            .padding(.horizontal, 14)
        }
        .buttonStyle(.plain)
    }

    private var continueWatchingShelf: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Continue Watching")
                .font(.headline.bold())
                .padding(.horizontal, 14)

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 12) {
                    ForEach(store.continueWatching.prefix(10)) { entry in
                        Button {
                            player.playVideo(entry.video)
                        } label: {
                            VStack(alignment: .leading, spacing: 6) {
                                ZStack(alignment: .bottom) {
                                    AsyncThumbView(url: entry.video.highResThumbnailURL, cornerRadius: 12)
                                        .frame(width: 210, height: 118)
                                        .clipped()
                                    GeometryReader { geo in
                                        Rectangle()
                                            .fill(Color.red)
                                            .frame(width: geo.size.width * max(0.05, min(1, entry.completionRatio)), height: 3)
                                            .frame(maxHeight: .infinity, alignment: .bottom)
                                    }
                                    .frame(width: 210, height: 118)
                                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                                }
                                Text(entry.video.title)
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(.primary)
                                    .lineLimit(2)
                                    .frame(width: 210, alignment: .leading)
                            }
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.horizontal, 14)
            }
        }
    }

    private var subscriptionsShelf: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("Latest from Subscriptions")
                    .font(.headline.bold())
                Spacer()
                NavigationLink(value: AppRoute.subscriptions) {
                    Text("View all")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(.red)
                }
            }
            .padding(.horizontal, 14)

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 12) {
                    ForEach(subShelf.prefix(10)) { video in
                        Button {
                            player.playVideo(video)
                        } label: {
                            VStack(alignment: .leading, spacing: 6) {
                                AsyncThumbView(url: video.highResThumbnailURL, cornerRadius: 12)
                                    .frame(width: 210, height: 118)
                                    .clipped()
                                Text(video.title)
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(.primary)
                                    .lineLimit(2)
                                    .frame(width: 210, alignment: .leading)
                                Text(video.channelName)
                                    .font(.caption2)
                                    .foregroundStyle(.secondary)
                                    .lineLimit(1)
                            }
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.horizontal, 14)
            }
        }
    }

    private func loadFeed(force: Bool) async {
        if isLoading && !force { return }
        isLoading = true
        errorMessage = nil
        defer { isLoading = false }
        do {
            let result = try await FlowFeedEngine.shared.buildFeed(
                for: selectedCategory,
                store: store,
                neuro: neuro
            )
            videos = result.videos
            shorts = result.shorts
            subShelf = result.subscriptionShelf
            topicLabel = result.topicLabel
            engineLabel = result.engineLabel
        } catch {
            errorMessage = error.localizedDescription
        }
    }
}
