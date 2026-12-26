import SwiftUI

struct ShortsView: View {
    @EnvironmentObject private var store: LocalStore
    @EnvironmentObject private var player: FlowPlayerManager

    @State private var shorts: [VideoItem] = []
    @State private var isLoading: Bool = false
    @State private var errorMessage: String?

    var body: some View {
        NavigationStack {
            Group {
                if isLoading && shorts.isEmpty {
                    ProgressView("Loading Shorts…")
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
                } else {
                    ScrollView(.vertical) {
                        LazyVStack(spacing: 0) {
                            ForEach(shorts) { item in
                                ShortCardView(short: item)
                                    .containerRelativeFrame([.horizontal, .vertical])
                            }
                        }
                        .scrollTargetLayout()
                    }
                    .scrollTargetBehavior(.paging)
                    .scrollIndicators(.hidden)
                    .ignoresSafeArea(edges: .top)
                }
            }
            .task {
                if shorts.isEmpty {
                    await loadShorts()
                }
            }
        }
    }

    private func loadShorts() async {
        isLoading = true
        errorMessage = nil
        defer { isLoading = false }
        do {
            shorts = try await InnerTubeService.shared.fetchShortsFeed()
        } catch {
            errorMessage = error.localizedDescription
        }
    }
}

private struct ShortCardView: View {
    let short: VideoItem

    @EnvironmentObject private var store: LocalStore
    @EnvironmentObject private var player: FlowPlayerManager

    var body: some View {
        ZStack(alignment: .bottom) {
            AsyncThumbView(url: short.highResThumbnailURL, contentMode: .fill, cornerRadius: 0)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(Color.black)
                .clipped()

            Color.black.opacity(0.28)

            HStack(alignment: .bottom) {
                VStack(alignment: .leading, spacing: 8) {
                    Text(short.title)
                        .font(.headline)
                        .foregroundStyle(.white)
                        .lineLimit(3)
                    if !short.viewCountText.isEmpty {
                        Text(short.viewCountText)
                            .font(.caption)
                            .foregroundStyle(.white.opacity(0.85))
                    }
                    Button {
                        player.playVideo(short)
                    } label: {
                        Label("Watch Short", systemImage: "play.fill")
                            .font(.subheadline.weight(.semibold))
                            .padding(.horizontal, 16)
                            .padding(.vertical, 8)
                    }
                    .flowGlassProminentButtonStyle()
                }
                Spacer()

                VStack(spacing: 16) {
                    Button {
                        store.toggleShortBookmark(short)
                    } label: {
                        VStack(spacing: 4) {
                            Image(systemName: store.isShortBookmarked(short.id) ? "bookmark.fill" : "bookmark")
                                .font(.title2)
                            Text("Save")
                                .font(.caption2)
                        }
                        .foregroundStyle(.white)
                        .padding(10)
                    }
                    .buttonStyle(.plain)
                    .flowGlassCapsule(interactive: true)

                    Button {
                        store.toggleFavorite(short)
                    } label: {
                        VStack(spacing: 4) {
                            Image(systemName: store.isFavorite(short.id) ? "heart.fill" : "heart")
                                .font(.title2)
                                .foregroundStyle(store.isFavorite(short.id) ? .red : .white)
                            Text("Like")
                                .font(.caption2)
                        }
                        .foregroundStyle(.white)
                        .padding(10)
                    }
                    .buttonStyle(.plain)
                    .flowGlassCapsule(interactive: true)
                }
            }
            .padding(.horizontal, 18)
            .padding(.bottom, 108)
        }
    }
}
