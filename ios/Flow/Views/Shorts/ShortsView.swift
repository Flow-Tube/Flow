import SwiftUI
import AVFoundation
import Combine

@MainActor
private final class ShortsPlaybackController: ObservableObject {
    let player = AVPlayer()

    @Published var isPlaying = false
    @Published var isLoading = false
    @Published var isMuted = false
    @Published var activeID: String?
    @Published var errorMessage: String?

    private var endObserver: NSObjectProtocol?
    private var statusObservation: NSKeyValueObservation?
    private var loadToken = UUID()
    private var fallbackOption: StreamOption?
    private var triedFallback = false

    init() {
        player.automaticallyWaitsToMinimizeStalling = true
        endObserver = NotificationCenter.default.addObserver(
            forName: .AVPlayerItemDidPlayToEndTime,
            object: nil,
            queue: .main
        ) { [weak self] notification in
            guard let self,
                  let endedItem = notification.object as? AVPlayerItem,
                  endedItem === self.player.currentItem else { return }
            self.player.seek(to: .zero)
            self.player.play()
        }
    }

    func activate(short: VideoItem) {
        if activeID == short.id && player.currentItem != nil && errorMessage == nil {
            player.isMuted = isMuted
            player.play()
            isPlaying = true
            return
        }

        let token = UUID()
        loadToken = token
        activeID = short.id
        isLoading = true
        errorMessage = nil
        fallbackOption = nil
        triedFallback = false
        statusObservation?.invalidate()
        player.pause()
        player.replaceCurrentItem(with: nil)

        Task {
            do {
                let res = try await InnerTubeService.shared.resolveStreams(videoId: short.id, preferHLS: true)
                guard self.loadToken == token else { return }

                let primary = res.videoOptions.first(where: { $0.isHLS })
                    ?? res.videoOptions.first
                    ?? res.audioOptions.first
                self.fallbackOption = res.videoOptions.first(where: { !$0.isHLS && $0.id != primary?.id })

                guard let chosen = primary, let url = chosen.parsedURL else {
                    self.errorMessage = "Stream unavailable"
                    self.isLoading = false
                    return
                }
                self.start(option: chosen, url: url, token: token)
            } catch {
                guard self.loadToken == token else { return }
                self.isLoading = false
                self.errorMessage = "Couldn't load this Short."
            }
        }
    }

    private func start(option: StreamOption, url: URL, token: UUID) {
        statusObservation?.invalidate()
        let options: [String: Any] = ["AVURLAssetHTTPHeaderFieldsKey": ["User-Agent": option.userAgent]]
        let item = AVPlayerItem(asset: AVURLAsset(url: url, options: options))

        statusObservation = item.observe(\.status, options: [.new]) { [weak self] observed, _ in
            Task { @MainActor in
                guard let self, self.loadToken == token else { return }
                if observed.status == .readyToPlay {
                    self.isLoading = false
                    self.errorMessage = nil
                    self.player.isMuted = self.isMuted
                    self.player.play()
                    self.isPlaying = true
                } else if observed.status == .failed {
                    if !self.triedFallback, let fb = self.fallbackOption, let fbURL = fb.parsedURL {
                        self.triedFallback = true
                        self.start(option: fb, url: fbURL, token: token)
                    } else {
                        self.isLoading = false
                        self.errorMessage = "Playback failed"
                        self.isPlaying = false
                    }
                }
            }
        }

        player.replaceCurrentItem(with: item)
        player.isMuted = isMuted
        player.play()
    }

    func togglePlayPause() {
        if isPlaying {
            player.pause()
            isPlaying = false
        } else {
            player.play()
            isPlaying = true
        }
    }

    func toggleMute() {
        isMuted.toggle()
        player.isMuted = isMuted
    }

    func pause() {
        player.pause()
        isPlaying = false
    }

    func resumeIfReady() {
        guard player.currentItem != nil, errorMessage == nil else { return }
        player.isMuted = isMuted
        player.play()
        isPlaying = true
    }

    func stop() {
        loadToken = UUID()
        statusObservation?.invalidate()
        player.pause()
        player.replaceCurrentItem(with: nil)
        activeID = nil
        isPlaying = false
    }
}

struct ShortsView: View {
    @EnvironmentObject private var store: LocalStore
    @EnvironmentObject private var player: FlowPlayerManager
    @Environment(\.scenePhase) private var scenePhase

    @StateObject private var shortsPlayer = ShortsPlaybackController()
    @State private var shorts: [VideoItem] = []
    @State private var activeShortID: String?
    @State private var isLoading: Bool = false
    @State private var isLoadingMore: Bool = false
    @State private var errorMessage: String?
    @State private var pageIndex: Int = 0

    private let extraQueries = [
        "trending shorts",
        "#shorts funny",
        "#shorts technology",
        "#shorts music",
        "#shorts science",
        "#shorts gaming",
        "#shorts cooking",
        "#shorts sports",
        "#shorts travel",
        "#shorts movies",
        "#shorts facts",
        "#shorts diy",
        "#shorts design",
        "#shorts history",
        "#shorts viral"
    ]

    var body: some View {
        GeometryReader { geo in
            let pageSize = geo.size
            let topInset = geo.safeAreaInsets.top
            let bottomInset = geo.safeAreaInsets.bottom

            ZStack(alignment: .top) {
                Color.black.ignoresSafeArea()

                if isLoading && shorts.isEmpty {
                    ProgressView("Loading Shorts…")
                        .tint(.white)
                        .foregroundStyle(.white)
                        .frame(width: pageSize.width, height: pageSize.height)
                } else if let errorMessage, shorts.isEmpty {
                    ContentUnavailableView {
                        Label("Couldn't Load Shorts", systemImage: "play.square.stack")
                    } description: {
                        Text(errorMessage)
                    } actions: {
                        Button("Retry") {
                            Task { await loadInitialShorts() }
                        }
                        .flowGlassProminentButtonStyle()
                    }
                    .foregroundStyle(.white)
                    .frame(width: pageSize.width, height: pageSize.height)
                } else {
                    ScrollView(.vertical) {
                        LazyVStack(spacing: 0) {
                            ForEach(Array(shorts.enumerated()), id: \.element.id) { idx, item in
                                ShortCardView(
                                    short: item,
                                    isActive: activeShortID == item.id,
                                    shortsPlayer: shortsPlayer,
                                    viewportSize: pageSize,
                                    topInset: topInset,
                                    bottomInset: bottomInset,
                                    onDismissShort: { dismissAndAdvance(from: item.id) }
                                )
                                .frame(width: pageSize.width, height: pageSize.height)
                                .clipped()
                                .id(item.id)
                                .onAppear {
                                    if idx >= max(0, shorts.count - 3) {
                                        Task { await loadMoreShorts() }
                                    }
                                }
                            }
                        }
                        .scrollTargetLayout()
                    }
                    .scrollTargetBehavior(.paging)
                    .scrollPosition(id: $activeShortID)
                    .scrollIndicators(.hidden)
                    .frame(width: pageSize.width, height: pageSize.height)
                }

                // Clean pinned top header aligned below Dynamic Island / status bar
                HStack(spacing: 10) {
                    Text("Shorts")
                        .font(.title3.weight(.heavy))
                        .foregroundStyle(.white)
                    Spacer()
                    Button {
                        Task { await refreshShorts() }
                    } label: {
                        Group {
                            if isLoading {
                                ProgressView()
                                    .tint(.white)
                                    .scaleEffect(0.8)
                            } else {
                                Image(systemName: "arrow.clockwise")
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(.white)
                            }
                        }
                        .frame(width: 36, height: 36)
                    }
                    .buttonStyle(.plain)
                    .disabled(isLoading)
                    .flowGlassCapsule(interactive: true)
                    .accessibilityLabel("Refresh Shorts")

                    Button {
                        shortsPlayer.toggleMute()
                    } label: {
                        Image(systemName: shortsPlayer.isMuted ? "speaker.slash.fill" : "speaker.wave.2.fill")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(.white)
                            .frame(width: 36, height: 36)
                    }
                    .buttonStyle(.plain)
                    .flowGlassCapsule(interactive: true)
                    .accessibilityLabel(shortsPlayer.isMuted ? "Unmute Shorts" : "Mute Shorts")
                }
                .padding(.horizontal, 16)
                .padding(.top, max(topInset, 12) + 6)
            }
            .onAppear {
                if consumePendingShort() {
                    return
                }
                if shorts.isEmpty {
                    Task { await loadInitialShorts() }
                } else {
                    player.player.pause()
                    player.isPlaying = false
                    if let active = shorts.first(where: { $0.id == activeShortID }) {
                        if shortsPlayer.activeID == active.id {
                            shortsPlayer.resumeIfReady()
                        } else {
                            shortsPlayer.activate(short: active)
                        }
                    }
                }
            }
            .onChange(of: player.pendingShortID) { _, _ in
                _ = consumePendingShort()
            }
            .onChange(of: activeShortID) { _, newID in
                guard let newID, let match = shorts.first(where: { $0.id == newID }) else { return }
                player.player.pause()
                player.isPlaying = false
                shortsPlayer.activate(short: match)
            }
            .onChange(of: store.profileRevision) { _, _ in
                Task { await refreshShorts() }
            }
            .onChange(of: scenePhase) { _, newPhase in
                if newPhase != .active {
                    shortsPlayer.pause()
                }
            }
            .onDisappear {
                // Keep active short buffered when switching tabs so returning is instant.
                shortsPlayer.pause()
            }
        }
        .ignoresSafeArea()
    }

    @discardableResult
    private func consumePendingShort() -> Bool {
        guard let targetID = player.pendingShortID else { return false }
        let incoming = player.pendingShortQueue
        player.pendingShortID = nil
        player.pendingShortQueue = []

        var seen = Set<String>()
        var merged: [VideoItem] = []
        for item in incoming where seen.insert(item.id).inserted {
            merged.append(item)
        }
        for existing in shorts where seen.insert(existing.id).inserted {
            merged.append(existing)
        }
        shorts = merged
        activeShortID = targetID
        errorMessage = nil
        isLoading = false

        if let match = shorts.first(where: { $0.id == targetID }) {
            player.player.pause()
            player.isPlaying = false
            shortsPlayer.activate(short: match)
        }
        // Top up feed in the background if opened from a single Short or small shelf.
        if shorts.count < 8 {
            Task { await loadMoreShorts() }
        }
        return true
    }

    private func refreshShorts() async {
        guard !isLoading else { return }
        isLoading = true
        errorMessage = nil
        let previousIDs = Set(shorts.map(\.id))
        let query = extraQueries[pageIndex % extraQueries.count]
        pageIndex += 1
        defer { isLoading = false }
        do {
            let fetched = try await InnerTubeService.shared.fetchShortsFeed(query: query, rotatePool: true)
            guard !fetched.isEmpty else { return }
            let unseen = fetched.filter { !previousIDs.contains($0.id) }
            let ordered = unseen.isEmpty ? fetched.shuffled() : (unseen + fetched.filter { previousIDs.contains($0.id) })
            shorts = ordered
            if let first = ordered.first {
                activeShortID = first.id
                player.player.pause()
                player.isPlaying = false
                shortsPlayer.activate(short: first)
            }
        } catch {
            if shorts.isEmpty {
                errorMessage = error.localizedDescription
            }
        }
    }

    private func loadInitialShorts() async {
        guard !isLoading else { return }
        isLoading = true
        errorMessage = nil
        defer { isLoading = false }
        do {
            let fetched = try await InnerTubeService.shared.fetchShortsFeed(query: extraQueries[0], rotatePool: true)
            guard !fetched.isEmpty else {
                errorMessage = "No Shorts returned right now."
                return
            }
            shorts = fetched
            pageIndex = 1
            if let first = fetched.first {
                activeShortID = first.id
                player.player.pause()
                player.isPlaying = false
                shortsPlayer.activate(short: first)
            }
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    private func dismissAndAdvance(from shortID: String) {
        guard let idx = shorts.firstIndex(where: { $0.id == shortID }) else { return }
        let nextID: String?
        if idx + 1 < shorts.count {
            nextID = shorts[idx + 1].id
        } else if idx > 0 {
            nextID = shorts[idx - 1].id
        } else {
            nextID = nil
        }
        shorts.remove(at: idx)
        activeShortID = nextID
        if let nextID, let match = shorts.first(where: { $0.id == nextID }) {
            shortsPlayer.activate(short: match)
        } else {
            shortsPlayer.pause()
        }
    }

    private func loadMoreShorts() async {
        guard !isLoading, !isLoadingMore else { return }
        isLoadingMore = true
        defer { isLoadingMore = false }
        let query = extraQueries[pageIndex % extraQueries.count]
        pageIndex += 1
        if let more = try? await InnerTubeService.shared.fetchShortsFeed(query: query, rotatePool: true) {
            let existing = Set(shorts.map(\.id))
            let fresh = more.filter { !existing.contains($0.id) }
            shorts.append(contentsOf: fresh)
        }
    }
}

private struct ShortCardView: View {
    let short: VideoItem
    let isActive: Bool
    @ObservedObject var shortsPlayer: ShortsPlaybackController
    let viewportSize: CGSize
    let topInset: CGFloat
    let bottomInset: CGFloat
    let onDismissShort: () -> Void

    @EnvironmentObject private var store: LocalStore
    @EnvironmentObject private var player: FlowPlayerManager
    @EnvironmentObject private var neuro: FlowNeuroEngine
    @EnvironmentObject private var downloads: DownloadManager

    @State private var togglePiP = false
    @State private var showLikeBurst = false
    @State private var showChannelSheet = false

    var body: some View {
        ZStack(alignment: .bottom) {
            AsyncThumbView(url: short.highResThumbnailURL, contentMode: .fill, cornerRadius: 0, maxPixelSize: 720)
                .frame(width: viewportSize.width, height: viewportSize.height)
                .background(Color.black)
                .clipped()

            if isActive {
                VideoSurfaceView(
                    player: shortsPlayer.player,
                    togglePiPTrigger: $togglePiP,
                    videoGravity: .resizeAspectFill
                )
                .frame(width: viewportSize.width, height: viewportSize.height)
                .clipped()
            }

            // Readability scrim for white text over video
            LinearGradient(
                colors: [Color.black.opacity(0.28), .clear, .clear, Color.black.opacity(0.72)],
                startPoint: .top,
                endPoint: .bottom
            )
            .allowsHitTesting(false)

            // Tap layer: single tap play/pause, double tap like burst
            Color.clear
                .contentShape(Rectangle())
                .onTapGesture(count: 2) {
                    if !store.isFavorite(short.id) {
                        store.toggleFavorite(short)
                        neuro.recordLike(video: short)
                    }
                    withAnimation(.spring(duration: 0.3)) { showLikeBurst = true }
                    Task {
                        try? await Task.sleep(nanoseconds: 650_000_000)
                        withAnimation(.easeOut(duration: 0.25)) { showLikeBurst = false }
                    }
                }
                .onTapGesture(count: 1) {
                    if isActive {
                        shortsPlayer.togglePlayPause()
                    }
                }

            if showLikeBurst {
                Image(systemName: "heart.fill")
                    .font(.system(size: 84))
                    .foregroundStyle(.red)
                    .shadow(radius: 10)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .allowsHitTesting(false)
            }

            if isActive && shortsPlayer.isLoading {
                ProgressView()
                    .tint(.white)
                    .scaleEffect(1.3)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .allowsHitTesting(false)
            } else if isActive && !shortsPlayer.isPlaying && shortsPlayer.errorMessage == nil {
                Image(systemName: "play.fill")
                    .font(.system(size: 38))
                    .foregroundStyle(.white)
                    .padding(22)
                    .flowGlassCapsule()
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .allowsHitTesting(false)
            }

            if isActive, let err = shortsPlayer.errorMessage {
                VStack(spacing: 10) {
                    Text(err)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.white)
                    HStack(spacing: 10) {
                        Button("Retry") {
                            shortsPlayer.activate(short: short)
                        }
                        .flowGlassButtonStyle()

                        Button("Full Player") {
                            shortsPlayer.pause()
                            player.playVideo(short, forceVideoPlayer: true)
                        }
                        .flowGlassProminentButtonStyle()
                    }
                }
                .padding()
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            }

            HStack(alignment: .bottom, spacing: 14) {
                VStack(alignment: .leading, spacing: 6) {
                    if !short.channelName.isEmpty {
                        Button {
                            if !short.channelId.isEmpty {
                                showChannelSheet = true
                            }
                        } label: {
                            HStack(spacing: 8) {
                                ChannelAvatarView(
                                    channelId: short.channelId,
                                    channelName: short.channelName,
                                    avatarURL: short.channelAvatarURL,
                                    size: 28
                                )
                                Text(store.resolvedChannelName(channelId: short.channelId, current: short.channelName))
                                    .font(.subheadline.weight(.bold))
                                    .foregroundStyle(.white)
                                    .lineLimit(1)
                            }
                        }
                        .buttonStyle(.plain)
                    }
                    Text(short.title)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.white)
                        .lineLimit(3)
                        .fixedSize(horizontal: false, vertical: true)
                    if !short.viewCountText.isEmpty {
                        Text(short.viewCountText)
                            .font(.caption2.weight(.medium))
                            .foregroundStyle(.white.opacity(0.85))
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)

                VStack(spacing: 16) {
                    shortActionButton(
                        icon: store.isFavorite(short.id) ? "heart.fill" : "heart",
                        label: "Like",
                        tint: store.isFavorite(short.id) ? .red : .white,
                        accessibility: store.isFavorite(short.id) ? "Remove like" : "Like Short"
                    ) {
                        store.toggleFavorite(short)
                        neuro.recordLike(video: short)
                    }

                    shortActionButton(
                        icon: store.isShortBookmarked(short.id) ? "bookmark.fill" : "bookmark",
                        label: "Save",
                        accessibility: store.isShortBookmarked(short.id) ? "Remove bookmark" : "Bookmark Short"
                    ) {
                        store.toggleShortBookmark(short)
                    }

                    shortActionButton(
                        icon: "arrow.up.left.and.arrow.down.right",
                        label: "Full",
                        accessibility: "Open Short in full video player"
                    ) {
                        shortsPlayer.pause()
                        player.playVideo(short, forceVideoPlayer: true)
                    }

                    Menu {
                        Button {
                            shortsPlayer.pause()
                            player.playVideo(short, forceVideoPlayer: true)
                        } label: {
                            Label("Open in Full Player", systemImage: "play.rectangle.fill")
                        }

                        Button {
                            store.toggleShortBookmark(short)
                        } label: {
                            Label(
                                store.isShortBookmarked(short.id) ? "Remove Bookmark" : "Save Short",
                                systemImage: store.isShortBookmarked(short.id) ? "bookmark.slash" : "bookmark"
                            )
                        }

                        if !store.playlists.isEmpty {
                            Menu("Add to Playlist") {
                                ForEach(store.playlists) { pl in
                                    Button(pl.name) {
                                        store.addVideo(short, toPlaylist: pl.id)
                                    }
                                }
                            }
                        }

                        if !short.channelId.isEmpty {
                            Button {
                                showChannelSheet = true
                            } label: {
                                Label("Open Channel", systemImage: "person.crop.circle")
                            }
                        }

                        Button {
                            Task { await downloads.download(video: short, audioOnly: false) }
                        } label: {
                            Label("Download Video", systemImage: "arrow.down.circle")
                        }

                        Button {
                            Task { await downloads.download(video: short, audioOnly: true) }
                        } label: {
                            Label("Download Audio", systemImage: "waveform.circle")
                        }

                        if let shareURL = URL(string: "https://youtube.com/shorts/\(short.id)") {
                            ShareLink(item: shareURL) {
                                Label("Share Short", systemImage: "square.and.arrow.up")
                            }
                        }

                        Button {
                            shortsPlayer.toggleMute()
                        } label: {
                            Label(shortsPlayer.isMuted ? "Unmute" : "Mute", systemImage: shortsPlayer.isMuted ? "speaker.wave.2" : "speaker.slash")
                        }

                        Divider()

                        Button(role: .destructive) {
                            neuro.recordNotInterested(video: short)
                            onDismissShort()
                        } label: {
                            Label("Not Interested", systemImage: "hand.thumbsdown")
                        }

                        if !short.channelId.isEmpty {
                            Button(role: .destructive) {
                                neuro.blockChannel(channelId: short.channelId, name: short.channelName)
                                onDismissShort()
                            } label: {
                                Label("Don't Recommend Channel", systemImage: "person.crop.circle.badge.xmark")
                            }
                        }
                    } label: {
                        VStack(spacing: 4) {
                            Image(systemName: "ellipsis")
                                .font(.system(size: 21, weight: .semibold))
                                .foregroundStyle(.white)
                                .frame(width: 46, height: 46)
                                .flowGlassCapsule(interactive: true)
                            Text("More")
                                .font(.caption2.weight(.semibold))
                                .foregroundStyle(.white)
                        }
                        .frame(width: 54)
                    }
                    .accessibilityLabel("More options for Short")
                }
            }
            .padding(.horizontal, 16)
            .padding(.bottom, max(bottomInset, 34) + 74)
        }
        .sheet(isPresented: $showChannelSheet) {
            NavigationStack {
                ChannelView(channelId: short.channelId, fallbackName: short.channelName)
                    .environmentObject(store)
                    .environmentObject(player)
                    .toolbar {
                        ToolbarItem(placement: .topBarTrailing) {
                            Button("Done") { showChannelSheet = false }
                        }
                    }
            }
        }
    }

    private func shortActionButton(
        icon: String,
        label: String,
        tint: Color = .white,
        accessibility: String,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            VStack(spacing: 4) {
                Image(systemName: icon)
                    .font(.system(size: 21, weight: .semibold))
                    .foregroundStyle(tint)
                    .frame(width: 46, height: 46)
                    .flowGlassCapsule(interactive: true)
                Text(label)
                    .font(.caption2.weight(.semibold))
                    .foregroundStyle(.white)
            }
            .frame(width: 54)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(accessibility)
    }
}
