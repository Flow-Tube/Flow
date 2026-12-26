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
        "#shorts gaming"
    ]

    var body: some View {
        GeometryReader { geo in
            let pageSize = geo.size

            ZStack {
                Color.black.ignoresSafeArea()

                if isLoading && shorts.isEmpty {
                    ProgressView("Loading Shorts…")
                        .tint(.white)
                        .foregroundStyle(.white)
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
                } else {
                    ScrollView(.vertical) {
                        LazyVStack(spacing: 0) {
                            ForEach(Array(shorts.enumerated()), id: \.element.id) { idx, item in
                                ShortCardView(
                                    short: item,
                                    isActive: activeShortID == item.id,
                                    shortsPlayer: shortsPlayer,
                                    viewportSize: pageSize
                                )
                                .frame(width: pageSize.width, height: pageSize.height)
                                .id(item.id)
                                .onAppear {
                                    if idx >= max(0, shorts.count - 2) {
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
            }
            .onAppear {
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
            .onChange(of: activeShortID) { _, newID in
                guard let newID, let match = shorts.first(where: { $0.id == newID }) else { return }
                player.player.pause()
                player.isPlaying = false
                shortsPlayer.activate(short: match)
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
        .ignoresSafeArea(edges: .top)
    }

    private func loadInitialShorts() async {
        guard !isLoading else { return }
        isLoading = true
        errorMessage = nil
        defer { isLoading = false }
        do {
            let fetched = try await InnerTubeService.shared.fetchShortsFeed(query: extraQueries[0])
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

    private func loadMoreShorts() async {
        guard !isLoading, !isLoadingMore else { return }
        isLoadingMore = true
        defer { isLoadingMore = false }
        let query = extraQueries[pageIndex % extraQueries.count]
        pageIndex += 1
        if let more = try? await InnerTubeService.shared.fetchShortsFeed(query: query) {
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

    @EnvironmentObject private var store: LocalStore
    @EnvironmentObject private var player: FlowPlayerManager
    @EnvironmentObject private var neuro: FlowNeuroEngine

    @State private var togglePiP = false
    @State private var showLikeBurst = false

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
                            player.playVideo(short)
                        }
                        .flowGlassProminentButtonStyle()
                    }
                }
                .padding()
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            }

            HStack(alignment: .bottom, spacing: 12) {
                VStack(alignment: .leading, spacing: 6) {
                    if !short.channelName.isEmpty {
                        Text(short.channelName)
                            .font(.caption.weight(.bold))
                            .foregroundStyle(.white.opacity(0.95))
                    }
                    Text(short.title)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.white)
                        .lineLimit(3)
                    if !short.viewCountText.isEmpty {
                        Text(short.viewCountText)
                            .font(.caption2)
                            .foregroundStyle(.white.opacity(0.85))
                    }
                }
                Spacer(minLength: 8)

                VStack(spacing: 14) {
                    shortActionButton(
                        icon: shortsPlayer.isMuted ? "speaker.slash.fill" : "speaker.wave.2.fill",
                        label: shortsPlayer.isMuted ? "Muted" : "Sound",
                        accessibility: shortsPlayer.isMuted ? "Unmute Short" : "Mute Short"
                    ) {
                        shortsPlayer.toggleMute()
                    }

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
                        player.playVideo(short)
                    }
                }
            }
            .padding(.horizontal, 16)
            .padding(.bottom, 112)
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
            VStack(spacing: 3) {
                Image(systemName: icon)
                    .font(.title3)
                    .foregroundStyle(tint)
                Text(label)
                    .font(.caption2.weight(.medium))
                    .foregroundStyle(.white)
            }
            .frame(width: 52, height: 52)
        }
        .buttonStyle(.plain)
        .flowGlassCapsule(interactive: true)
        .accessibilityLabel(accessibility)
    }
}
