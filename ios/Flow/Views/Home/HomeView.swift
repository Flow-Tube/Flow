import SwiftUI

struct HomeView: View {
    @EnvironmentObject private var store: LocalStore
    @EnvironmentObject private var neuro: FlowNeuroEngine
    @EnvironmentObject private var player: FlowPlayerManager
    @Environment(\.horizontalSizeClass) private var sizeClass

    private var isRegularWidth: Bool { sizeClass == .regular }

    @State private var selectedCategory: HomeCategoryTab = .home
    @State private var videos: [VideoItem] = []
    @State private var shorts: [VideoItem] = []
    @State private var subShelf: [VideoItem] = []
    @State private var topicLabel: String?
    @State private var engineLabel: String = "FlowNeuro"
    @State private var continuationToken: String?
    @State private var pagedCount: Int = 0
    @State private var consecutiveEmptyPages: Int = 0
    @State private var isLoading: Bool = false
    @State private var isLoadingMore: Bool = false
    @State private var errorMessage: String?
    @State private var offlineBannerMessage: String?

    @State private var feedTask: Task<Void, Never>?
    @State private var loadMoreTask: Task<Void, Never>?
    @State private var activeLoadID = UUID()
    @State private var didInitialLoad = false

    var body: some View {
        VStack(spacing: 0) {
            youtubeTopBar
            categoryTabBar
            Divider().opacity(0.25)

            ScrollView {
                LazyVStack(alignment: .leading, spacing: 20) {
                    if store.isIncognito {
                        incognitoBanner
                    } else if let offlineBannerMessage {
                        offlineBanner(offlineBannerMessage)
                            .padding(.top, 8)
                    }

                    if !store.isIncognito && store.subscriptions.isEmpty && neuro.state.totalInteractions < 5 && selectedCategory == .home {
                        onboardingBanner
                            .padding(.top, 8)
                    }

                    if !store.isIncognito && !store.continueWatching.isEmpty && selectedCategory == .home {
                        continueWatchingShelf
                    }

                    if !store.isIncognito && !subShelf.isEmpty && selectedCategory == .home {
                        subscriptionsShelf
                    }

                    if !store.isIncognito, let topicLabel, selectedCategory == .home {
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

                    if videos.isEmpty && isLoading {
                        ForEach(0..<4, id: \.self) { _ in
                            SkeletonCardView(edgeToEdge: true)
                        }
                    } else if let errorMessage, videos.isEmpty {
                        ContentUnavailableView {
                            Label("Couldn't Load Feed", systemImage: "wifi.exclamationmark")
                        } description: {
                            Text(errorMessage)
                        } actions: {
                            Button("Retry") {
                                startFeedLoad(resetExisting: true)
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
                        if isRegularWidth {
                            LazyVGrid(
                                columns: [GridItem(.flexible(), spacing: 16), GridItem(.flexible(), spacing: 16)],
                                spacing: 20
                            ) {
                                ForEach(Array(videos.enumerated()), id: \.element.id) { idx, video in
                                    VideoCardView(video: video, edgeToEdge: false) {
                                        neuro.recordNotInterested(video: video)
                                        HomeFeedCache.shared.removeVideoEverywhere(videoID: video.id)
                                        withAnimation {
                                            videos.removeAll(where: { $0.id == video.id })
                                            subShelf.removeAll(where: { $0.id == video.id })
                                        }
                                    }
                                    .onAppear {
                                        prefetchUpcoming(from: idx)
                                        if idx >= max(0, videos.count - 4) {
                                            triggerLoadMoreIfNeeded()
                                        }
                                    }
                                }
                            }
                            .padding(.horizontal, 16)

                            if !shorts.isEmpty && selectedCategory == .home {
                                shortsGridShelf
                            }
                        } else {
                            ForEach(Array(videos.enumerated()), id: \.element.id) { idx, video in
                                VideoCardView(video: video, edgeToEdge: true) {
                                    neuro.recordNotInterested(video: video)
                                    HomeFeedCache.shared.removeVideoEverywhere(videoID: video.id)
                                    withAnimation {
                                        videos.removeAll(where: { $0.id == video.id })
                                        subShelf.removeAll(where: { $0.id == video.id })
                                    }
                                }
                                .onAppear {
                                    prefetchUpcoming(from: idx)
                                    if idx >= max(0, videos.count - 4) {
                                        triggerLoadMoreIfNeeded()
                                    }
                                }

                                if idx == 1 && (!shorts.isEmpty || isLoading) && selectedCategory == .home {
                                    shortsGridShelf
                                }
                            }

                            if videos.count <= 1 && (!shorts.isEmpty || isLoading) && selectedCategory == .home {
                                shortsGridShelf
                            }
                        }

                        if isLoadingMore {
                            SkeletonCardView(edgeToEdge: !isRegularWidth)
                                .padding(.horizontal, isRegularWidth ? 16 : 0)
                        }

                        // Reliable infinite-scroll bottom sentinel (fires even on fast flings)
                        Color.clear
                            .frame(height: 24)
                            .onAppear {
                                triggerLoadMoreIfNeeded()
                            }

                        if !isLoading && !isLoadingMore && !videos.isEmpty && consecutiveEmptyPages >= 2 {
                            Button {
                                consecutiveEmptyPages = 0
                                triggerLoadMoreIfNeeded()
                            } label: {
                                Label("Load more videos", systemImage: "arrow.clockwise")
                                    .font(.caption.weight(.semibold))
                                    .padding(.horizontal, 16)
                                    .padding(.vertical, 9)
                                    .background(Color(.secondarySystemBackground), in: Capsule())
                            }
                            .buttonStyle(.plain)
                            .frame(maxWidth: .infinity)
                            .padding(.top, 4)
                        }
                    }
                }
                .padding(.bottom, 110)
            }
            .refreshable {
                await refreshAsync()
            }
        }
        .toolbar(.hidden, for: .navigationBar)
        .onAppear {
            if !didInitialLoad {
                didInitialLoad = true
                restoreFromCache(for: selectedCategory)
                // Append fresh results progressively without reordering cards already on screen!
                startFeedLoad(resetExisting: false)
            }
        }
        .onChange(of: store.profileRevision) { _, _ in
            if store.isIncognito {
                videos = []
                shorts = []
                subShelf = []
                topicLabel = nil
                continuationToken = nil
                startFeedLoad(resetExisting: true)
            } else {
                restoreFromCache(for: selectedCategory)
                startFeedLoad(resetExisting: videos.isEmpty)
            }
        }
        .onDisappear {
            // Keep cache persisted; do not leak active paging requests.
            loadMoreTask?.cancel()
        }
    }

    private var incognitoBanner: some View {
        HStack(spacing: 10) {
            Image(systemName: "eyeglasses")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(.white)
            VStack(alignment: .leading, spacing: 1) {
                Text("You're incognito")
                    .font(.caption.weight(.bold))
                    .foregroundStyle(.white)
                Text("Watch history, searches & taste learning are paused")
                    .font(.caption2)
                    .foregroundStyle(.white.opacity(0.75))
            }
            Spacer()
            Button("Turn off") {
                store.setIncognito(false)
            }
            .font(.caption.weight(.bold))
            .foregroundStyle(.white)
            .padding(.horizontal, 10)
            .padding(.vertical, 5)
            .background(Color.white.opacity(0.18), in: Capsule())
            .buttonStyle(.plain)
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
        .background(Color.black.opacity(0.88))
    }

    // MARK: - YouTube-Style Top Bar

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

    // MARK: - Underline Category Strip

    private var categoryTabBar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 22) {
                ForEach(HomeCategoryTab.allCases) { tab in
                    let isSelected = (selectedCategory == tab)
                    Button {
                        if selectedCategory != tab {
                            selectedCategory = tab
                            restoreFromCache(for: tab)
                            startFeedLoad(resetExisting: videos.isEmpty)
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

    private func offlineBanner(_ message: String) -> some View {
        HStack(spacing: 10) {
            Image(systemName: "wifi.slash")
                .foregroundStyle(.secondary)
            Text(message)
                .font(.caption.weight(.medium))
                .foregroundStyle(.secondary)
                .lineLimit(2)
            Spacer()
            Button("Retry") {
                startFeedLoad(resetExisting: false)
            }
            .font(.caption.weight(.bold))
            .foregroundStyle(.red)
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 8)
        .background(Color.secondary.opacity(0.10))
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
                Button {
                    refreshShortsShelfOnly()
                } label: {
                    Image(systemName: "arrow.clockwise")
                        .font(.caption.weight(.bold))
                        .foregroundStyle(.secondary)
                        .padding(6)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Refresh Shorts shelf")

                Text(engineLabel)
                    .font(.caption2.weight(.medium))
                    .foregroundStyle(.secondary)
            }
            .padding(.horizontal, 14)

            LazyVGrid(
                columns: Array(repeating: GridItem(.flexible(), spacing: 10), count: isRegularWidth ? 4 : 2),
                spacing: 10
            ) {
                if shorts.isEmpty {
                    ForEach(0..<(isRegularWidth ? 4 : 2), id: \.self) { _ in
                        Color.clear
                            .aspectRatio(9.0 / 14.0, contentMode: .fit)
                            .overlay(
                                RoundedRectangle(cornerRadius: 12, style: .continuous)
                                    .fill(Color.secondary.opacity(0.18))
                            )
                            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    }
                } else {
                    ForEach(shorts.prefix(isRegularWidth ? 8 : 4)) { short in
                        Button {
                            player.openShort(short, inQueue: shorts)
                        } label: {
                            Color.clear
                                .aspectRatio(9.0 / 14.0, contentMode: .fit)
                                .overlay(
                                    ZStack(alignment: .bottomLeading) {
                                        AsyncThumbView(url: short.highResThumbnailURL, cornerRadius: 0, maxPixelSize: 480)
                                            .frame(maxWidth: .infinity, maxHeight: .infinity)
                                            .clipped()

                                        LinearGradient(
                                            colors: [.clear, .clear, Color.black.opacity(0.78)],
                                            startPoint: .top,
                                            endPoint: .bottom
                                        )

                                        Text("New")
                                            .font(.caption2.weight(.bold))
                                            .foregroundStyle(.white)
                                            .padding(.horizontal, 7)
                                            .padding(.vertical, 3)
                                            .background(Color.black.opacity(0.55), in: Capsule())
                                            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                                            .padding(8)

                                        Text(short.title)
                                            .font(.caption.weight(.semibold))
                                            .foregroundStyle(.white)
                                            .lineLimit(2)
                                            .multilineTextAlignment(.leading)
                                            .padding(.horizontal, 9)
                                            .padding(.bottom, 9)
                                            .frame(maxWidth: .infinity, alignment: .leading)
                                    }
                                )
                                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                        }
                        .buttonStyle(.plain)
                    }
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
            .background(Color(.secondarySystemBackground), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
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
                                    AsyncThumbView(url: entry.video.highResThumbnailURL, cornerRadius: 12, maxPixelSize: 480)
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
                                Text("Resume at \(FlowFormat.duration(entry.positionSeconds))")
                                    .font(.caption2)
                                    .foregroundStyle(.secondary)
                                    .frame(width: 210, alignment: .leading)
                            }
                        }
                        .buttonStyle(.plain)
                        .contextMenu {
                            Button {
                                player.playVideo(entry.video)
                            } label: {
                                Label("Resume from \(FlowFormat.duration(entry.positionSeconds))", systemImage: "play.fill")
                            }
                            Button {
                                player.playVideo(entry.video, startFromBeginning: true)
                            } label: {
                                Label("Start from Beginning", systemImage: "arrow.counterclockwise")
                            }
                            Divider()
                            Button(role: .destructive) {
                                store.clearResumePosition(for: entry.video.id)
                            } label: {
                                Label("Remove from Continue Watching", systemImage: "xmark.circle")
                            }
                        }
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
                                AsyncThumbView(url: video.highResThumbnailURL, cornerRadius: 12, maxPixelSize: 480)
                                    .frame(width: 210, height: 118)
                                    .clipped()
                                Text(video.title)
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(.primary)
                                    .lineLimit(2)
                                    .frame(width: 210, alignment: .leading)
                                Text(store.resolvedChannelName(channelId: video.channelId, current: video.channelName))
                                    .font(.caption2)
                                    .foregroundStyle(.secondary)
                                    .lineLimit(1)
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

    // MARK: - Progressive Cache-First Feed Loading (cancel-safe, append-only)

    private func restoreFromCache(for category: HomeCategoryTab) {
        if store.isIncognito {
            videos = []
            shorts = []
            subShelf = []
            topicLabel = nil
            engineLabel = "Incognito"
            continuationToken = nil
            errorMessage = nil
            return
        }
        if let cached = HomeFeedCache.shared.feed(for: category) {
            videos = cached.videos.filter { !neuro.isSuppressed(videoId: $0.id, channelId: $0.channelId) }
            shorts = cached.shorts.filter { !neuro.isSuppressed(videoId: $0.id, channelId: $0.channelId) }
            subShelf = cached.subscriptionShelf.filter { !neuro.isSuppressed(videoId: $0.id, channelId: $0.channelId) }
            topicLabel = cached.topicLabel
            engineLabel = cached.engineLabel
            continuationToken = cached.continuationToken
            errorMessage = nil
        } else {
            videos = []
            shorts = []
            subShelf = []
            topicLabel = neuro.topTopics.first?.0.capitalized
            continuationToken = nil
        }
    }

    private func startFeedLoad(resetExisting: Bool) {
        feedTask?.cancel()
        loadMoreTask?.cancel()
        isLoadingMore = false

        let category = selectedCategory
        let loadID = UUID()
        activeLoadID = loadID
        errorMessage = nil
        offlineBannerMessage = nil
        isLoading = true

        if resetExisting {
            videos = []
            shorts = []
            subShelf = []
            continuationToken = nil
            pagedCount = 0
        }

        let plan = FlowFeedEngine.shared.immediateQueries(for: category, store: store, neuro: neuro)
        engineLabel = plan.label
        topicLabel = category == .home ? neuro.topTopics.first?.0.capitalized : nil

        let stream = FlowFeedEngine.shared.streamFeed(for: category, store: store, neuro: neuro)
        feedTask = Task {
            await consume(stream: stream, category: category, loadID: loadID)
        }
    }

    private func refreshAsync() async {
        feedTask?.cancel()
        loadMoreTask?.cancel()
        isLoadingMore = false
        consecutiveEmptyPages = 0

        let category = selectedCategory
        let loadID = UUID()
        activeLoadID = loadID
        errorMessage = nil
        offlineBannerMessage = nil
        isLoading = true

        let plan = FlowFeedEngine.shared.immediateQueries(for: category, store: store, neuro: neuro)
        engineLabel = plan.label
        topicLabel = category == .home ? neuro.topTopics.first?.0.capitalized : nil

        let stream = FlowFeedEngine.shared.streamFeed(
            for: category,
            store: store,
            neuro: neuro,
            isManualRefresh: true
        )

        // Detach the stream consumption from SwiftUI's volatile .refreshable Task
        // so layout updates when swapping cards never cancel or freeze the spinner!
        let task = Task { @MainActor in
            var clearedVideos = false
            var clearedShorts = false
            var clearedSubs = false
            defer {
                if activeLoadID == loadID {
                    isLoading = false
                }
            }
            for await update in stream {
                guard !Task.isCancelled, activeLoadID == loadID, selectedCategory == category else { return }
                switch update {
                case .videosBatch:
                    if !clearedVideos {
                        clearedVideos = true
                        videos = []
                        continuationToken = nil
                        pagedCount = 0
                    }
                case .shortsBatch:
                    if !clearedShorts {
                        clearedShorts = true
                        shorts = []
                    }
                case .subscriptionShelfBatch:
                    if !clearedSubs {
                        clearedSubs = true
                        subShelf = []
                    }
                case .finished:
                    break
                }
                apply(update, category: category)
            }
        }
        feedTask = task
        // Wait until the detached refresh task finishes without propagating cancellation crashes.
        await task.value
    }

    private func consume(stream: AsyncStream<HomeFeedUpdate>, category: HomeCategoryTab, loadID: UUID) async {
        defer {
            if activeLoadID == loadID {
                isLoading = false
            }
        }
        for await update in stream {
            guard !Task.isCancelled, activeLoadID == loadID, selectedCategory == category else { return }
            apply(update, category: category)
        }
    }

    private func apply(_ update: HomeFeedUpdate, category: HomeCategoryTab) {
        switch update {
        case .videosBatch(let batch, let token, _):
            let existingIDs = Set(videos.map(\.id))
            let fresh = batch.filter {
                !existingIDs.contains($0.id) && !neuro.isSuppressed(videoId: $0.id, channelId: $0.channelId)
            }
            if !fresh.isEmpty {
                // Append-only: never reorder cards already on screen!
                videos.append(contentsOf: fresh)
                neuro.recordImpressions(fresh.prefix(12).map(\.id))
            }
            if continuationToken == nil, let token, !token.isEmpty {
                continuationToken = token
            }
            persistCache(for: category)

        case .shortsBatch(let batch):
            let existingIDs = Set(shorts.map(\.id))
            let fresh = batch.filter {
                !existingIDs.contains($0.id) && !neuro.isSuppressed(videoId: $0.id, channelId: $0.channelId)
            }
            if !fresh.isEmpty {
                shorts.append(contentsOf: fresh)
                persistCache(for: category)
            }

        case .subscriptionShelfBatch(let batch):
            let existingIDs = Set(subShelf.map(\.id))
            let fresh = batch.filter {
                !existingIDs.contains($0.id) && !neuro.isSuppressed(videoId: $0.id, channelId: $0.channelId)
            }
            if !fresh.isEmpty {
                subShelf.append(contentsOf: fresh)
                persistCache(for: category)
            }

        case .finished(let hadAnySuccess, let err):
            isLoading = false
            if !hadAnySuccess {
                if videos.isEmpty {
                    errorMessage = err ?? "Offline or unable to reach YouTube."
                } else {
                    offlineBannerMessage = "Showing saved feed — couldn't refresh."
                }
            } else {
                offlineBannerMessage = nil
                persistCache(for: category)
            }
        }
    }

    private func triggerLoadMoreIfNeeded() {
        guard !isLoading, !isLoadingMore, !videos.isEmpty else { return }
        let category = selectedCategory
        let loadID = activeLoadID
        let token = continuationToken
        let nextPage = pagedCount
        pagedCount += 1
        isLoadingMore = true

        loadMoreTask?.cancel()
        loadMoreTask = Task {
            let result = await FlowFeedEngine.shared.loadMore(
                category: category,
                token: token,
                pageNumber: nextPage,
                store: store,
                neuro: neuro
            )
            guard !Task.isCancelled, activeLoadID == loadID, selectedCategory == category else {
                isLoadingMore = false
                return
            }
            let existingIDs = Set(videos.map(\.id))
            let unique = result.videos.filter {
                !existingIDs.contains($0.id) && !neuro.isSuppressed(videoId: $0.id, channelId: $0.channelId)
            }
            if unique.isEmpty {
                consecutiveEmptyPages += 1
                continuationToken = nil
                isLoadingMore = false
                persistCache(for: category)
                if consecutiveEmptyPages < 2 {
                    // Auto-retry next fallback query once if YouTube returned only duplicates.
                    triggerLoadMoreIfNeeded()
                }
            } else {
                consecutiveEmptyPages = 0
                videos.append(contentsOf: unique)
                continuationToken = result.nextToken
                isLoadingMore = false
                persistCache(for: category)
            }
        }
    }

    private func refreshShortsShelfOnly() {
        let oldIDs = Set(shorts.map(\.id))
        let topic = store.isIncognito ? nil : neuro.topTopics.randomElement()?.0
        let pool = [
            "trending shorts", "#shorts viral", "#shorts comedy",
            "#shorts tech", "#shorts science", "#shorts gaming", "#shorts music"
        ] + (topic.map { ["\($0) #shorts"] } ?? [])
        let query = pool.randomElement() ?? "trending shorts"
        let category = selectedCategory
        Task {
            guard let fetched = try? await InnerTubeService.shared.fetchShortsFeed(query: query, rotatePool: true),
                  !fetched.isEmpty else { return }
            let unseen = fetched.filter { !oldIDs.contains($0.id) && !neuro.isSuppressed(videoId: $0.id, channelId: $0.channelId) }
            let next = unseen.count >= 4 ? Array(unseen.prefix(10)) : Array(fetched.shuffled().prefix(10))
            await MainActor.run {
                guard selectedCategory == category else { return }
                shorts = next
                persistCache(for: category)
            }
        }
    }

    private func prefetchUpcoming(from index: Int) {
        let start = index + 1
        guard start < videos.count else { return }
        let end = min(videos.count, start + 4)
        let urls = videos[start..<end].compactMap(\.highResThumbnailURL)
        guard !urls.isEmpty else { return }
        Task.detached(priority: .utility) {
            await FlowImageLoader.shared.prefetch(urls: urls, maxPixelSize: 640)
        }
    }

    private func persistCache(for category: HomeCategoryTab) {
        guard !store.isIncognito else { return }
        HomeFeedCache.shared.saveFeed(
            HomeFeedCache.CachedCategoryFeed(
                videos: videos,
                shorts: shorts,
                subscriptionShelf: subShelf,
                topicLabel: topicLabel,
                engineLabel: engineLabel,
                continuationToken: continuationToken,
                cachedAt: Date()
            ),
            for: category
        )
    }
}
