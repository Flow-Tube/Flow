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
        if activeID == short.id && player.currentItem != nil {
            player.play()
            isPlaying = true
            return
        }

        let token = UUID()
        loadToken = token
        activeID = short.id
        isLoading = true
        errorMessage = nil
        statusObservation?.invalidate()
        player.pause()
        player.replaceCurrentItem(with: nil)

        Task {
            do {
                let res = try await InnerTubeService.shared.resolveStreams(videoId: short.id, preferHLS: true)
                guard self.loadToken == token else { return }
                let option = res.videoOptions.first(where: { $0.isHLS })
                    ?? res.videoOptions.first
                    ?? res.audioOptions.first
                guard let chosen = option, let url = chosen.parsedURL else {
                    self.errorMessage = "Stream unavailable"
                    self.isLoading = false
                    return
                }
                let options: [String: Any] = ["AVURLAssetHTTPHeaderFieldsKey": ["User-Agent": chosen.userAgent]]
                let item = AVPlayerItem(asset: AVURLAsset(url: url, options: options))
                self.statusObservation = item.observe(\.status, options: [.new]) { [weak self] observed, _ in
                    Task { @MainActor in
                        guard let self, self.loadToken == token else { return }
                        if observed.status == .readyToPlay {
                            self.isLoading = false
                            self.player.isMuted = self.isMuted
                            self.player.play()
                            self.isPlaying = true
                        } else if observed.status == .failed {
                            self.isLoading = false
                            self.errorMessage = "Playback failed"
                            self.isPlaying = false
                        }
                    }
                }
                self.player.replaceCurrentItem(with: item)
                self.player.isMuted = self.isMuted
                self.player.play()
            } catch {
                guard self.loadToken == token else { return }
                self.isLoading = false
                self.errorMessage = error.localizedDescription
            }
        }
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
    @State private var errorMessage: String?

    var body: some View {
        NavigationStack {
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
                            Task { await loadShorts() }
                        }
                        .flowGlassProminentButtonStyle()
                    }
                    .foregroundStyle(.white)
                } else {
                    ScrollView(.vertical) {
                        LazyVStack(spacing: 0) {
                            ForEach(shorts) { item in
                                ShortCardView(
                                    short: item,
                                    isActive: activeShortID == item.id,
                                    shortsPlayer: shortsPlayer
                                )
                                .containerRelativeFrame([.horizontal, .vertical])
                                .id(item.id)
                            }
                        }
                        .scrollTargetLayout()
                    }
                    .scrollTargetBehavior(.paging)
                    .scrollPosition(id: $activeShortID)
                    .scrollIndicators(.hidden)
                    .ignoresSafeArea(edges: .top)
                }
            }
            .task {
                if shorts.isEmpty {
                    await loadShorts()
                } else if let active = shorts.first(where: { $0.id == activeShortID }) ?? shorts.first {
                    player.player.pause()
                    player.isPlaying = false
                    shortsPlayer.activate(short: active)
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
                shortsPlayer.stop()
            }
        }
    }

    private func loadShorts() async {
        isLoading = true
        errorMessage = nil
        defer { isLoading = false }
        do {
            let fetched = try await InnerTubeService.shared.fetchShortsFeed()
            shorts = fetched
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
}

private struct ShortCardView: View {
    let short: VideoItem
    let isActive: Bool
    @ObservedObject var shortsPlayer: ShortsPlaybackController

    @EnvironmentObject private var store: LocalStore
    @EnvironmentObject private var player: FlowPlayerManager
    @EnvironmentObject private var neuro: FlowNeuroEngine

    @State private var togglePiP = false

    var body: some View {
        ZStack(alignment: .bottom) {
            AsyncThumbView(url: short.highResThumbnailURL, contentMode: .fill, cornerRadius: 0)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(Color.black)
                .clipped()

            if isActive {
                VideoSurfaceView(
                    player: shortsPlayer.player,
                    togglePiPTrigger: $togglePiP,
                    videoGravity: .resizeAspectFill
                )
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .clipped()
            }

            // Subtle dark bottom scrim for legibility
            LinearGradient(
                colors: [.clear, .clear, Color.black.opacity(0.65)],
                startPoint: .top,
                endPoint: .bottom
            )
            .allowsHitTesting(false)

            // Tap layer for play/pause
            Color.clear
                .contentShape(Rectangle())
                .onTapGesture {
                    if isActive {
                        shortsPlayer.togglePlayPause()
                    }
                }

            if isActive && shortsPlayer.isLoading {
                ProgressView()
                    .tint(.white)
                    .scaleEffect(1.3)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .allowsHitTesting(false)
            } else if isActive && !shortsPlayer.isPlaying && shortsPlayer.errorMessage == nil {
                Image(systemName: "play.fill")
                    .font(.system(size: 40))
                    .foregroundStyle(.white)
                    .padding(22)
                    .flowGlassCapsule()
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .allowsHitTesting(false)
            }

            if isActive, let err = shortsPlayer.errorMessage {
                VStack(spacing: 10) {
                    Text(err)
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(.white)
                    Button("Open in Full Player") {
                        shortsPlayer.stop()
                        player.playVideo(short)
                    }
                    .flowGlassProminentButtonStyle()
                }
                .padding()
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            }

            HStack(alignment: .bottom, spacing: 12) {
                VStack(alignment: .leading, spacing: 6) {
                    if !short.channelName.isEmpty {
                        Text(short.channelName)
                            .font(.caption.weight(.bold))
                            .foregroundStyle(.white.opacity(0.92))
                    }
                    Text(short.title)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.white)
                        .lineLimit(3)
                    if !short.viewCountText.isEmpty {
                        Text(short.viewCountText)
                            .font(.caption2)
                            .foregroundStyle(.white.opacity(0.8))
                    }
                }
                Spacer(minLength: 8)

                VStack(spacing: 14) {
                    shortActionButton(
                        icon: shortsPlayer.isMuted ? "speaker.slash.fill" : "speaker.wave.2.fill",
                        label: shortsPlayer.isMuted ? "Muted" : "Sound"
                    ) {
                        shortsPlayer.toggleMute()
                    }

                    shortActionButton(
                        icon: store.isFavorite(short.id) ? "heart.fill" : "heart",
                        label: "Like",
                        tint: store.isFavorite(short.id) ? .red : .white
                    ) {
                        store.toggleFavorite(short)
                        neuro.recordLike(video: short)
                    }

                    shortActionButton(
                        icon: store.isShortBookmarked(short.id) ? "bookmark.fill" : "bookmark",
                        label: "Save"
                    ) {
                        store.toggleShortBookmark(short)
                    }

                    shortActionButton(
                        icon: "arrow.up.left.and.arrow.down.right",
                        label: "Full"
                    ) {
                        shortsPlayer.stop()
                        player.playVideo(short)
                    }
                }
            }
            .padding(.horizontal, 16)
            .padding(.bottom, 108)
        }
    }

    private func shortActionButton(
        icon: String,
        label: String,
        tint: Color = .white,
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
            .frame(width: 50, height: 50)
        }
        .buttonStyle(.plain)
        .flowGlassCapsule(interactive: true)
    }
}
