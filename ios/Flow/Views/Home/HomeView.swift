import SwiftUI

struct HomeView: View {
    @EnvironmentObject private var store: LocalStore
    @EnvironmentObject private var neuro: FlowNeuroEngine
    @EnvironmentObject private var player: FlowPlayerManager

    @State private var videos: [VideoItem] = []
    @State private var selectedChip: String = "For You"
    @State private var isLoading: Bool = false
    @State private var errorMessage: String?

    private var chips: [String] {
        ["For You"] + neuro.discoveryChips(limit: 7)
    }

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 18) {
                chipStrip

                if store.subscriptions.isEmpty && neuro.state.totalInteractions < 5 && selectedChip == "For You" {
                    onboardingBanner
                }

                if !store.continueWatching.isEmpty && selectedChip == "For You" {
                    continueWatchingShelf
                }

                if isLoading && videos.isEmpty {
                    ProgressView("Loading feed…")
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 60)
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
                } else {
                    ForEach(videos) { video in
                        VideoCardView(video: video) {
                            neuro.recordNotInterested(video: video)
                            withAnimation {
                                videos.removeAll(where: { $0.id == video.id })
                            }
                        }
                        .padding(.horizontal)
                    }
                }
            }
            .padding(.top, 8)
            .padding(.bottom, 100)
        }
        .navigationTitle("Flow")
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                NavigationLink(value: AppRoute.subscriptions) {
                    Image(systemName: "person.2.fill")
                }
                .accessibilityLabel("Subscriptions")
            }
            ToolbarItem(placement: .topBarTrailing) {
                NavigationLink(value: AppRoute.settings) {
                    Image(systemName: "gearshape.fill")
                }
                .accessibilityLabel("Settings")
            }
        }
        .refreshable {
            await loadFeed(force: true)
        }
        .task {
            if videos.isEmpty {
                await loadFeed(force: false)
            }
        }
    }

    private var chipStrip: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            FlowGlassGroup(spacing: 8) {
                HStack(spacing: 8) {
                    ForEach(chips, id: \.self) { chip in
                        Button {
                            selectedChip = chip
                            Task { await loadFeed(force: true) }
                        } label: {
                            Text(chip)
                                .font(.subheadline.weight(.medium))
                                .padding(.horizontal, 14)
                                .padding(.vertical, 8)
                                .foregroundStyle(selectedChip == chip ? Color.white : Color.primary)
                                .background(
                                    selectedChip == chip ? AnyShapeStyle(.tint) : AnyShapeStyle(Color.clear),
                                    in: Capsule()
                                )
                        }
                        .buttonStyle(.plain)
                        .flowGlassCapsule(interactive: true)
                    }
                }
                .padding(.horizontal)
            }
        }
    }

    private var onboardingBanner: some View {
        NavigationLink(value: AppRoute.settings) {
            HStack(spacing: 12) {
                Image(systemName: "square.and.arrow.down.on.square.fill")
                    .font(.title2)
                    .foregroundStyle(.tint)
                VStack(alignment: .leading, spacing: 2) {
                    Text("Import Your YouTube Data")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.primary)
                    Text("Bring subscriptions, history, or NewPipe lists privately — no Google login.")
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
            .flowGlassRounded(cornerRadius: 18, interactive: true)
            .padding(.horizontal)
        }
        .buttonStyle(.plain)
    }

    private var continueWatchingShelf: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Continue Watching")
                .font(.headline)
                .padding(.horizontal)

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
                                            .fill(.tint)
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
                .padding(.horizontal)
            }
        }
    }

    private func loadFeed(force: Bool) async {
        if isLoading && !force { return }
        isLoading = true
        errorMessage = nil
        defer { isLoading = false }
        do {
            let query = selectedChip == "For You" ? nil : selectedChip
            let fetched = try await InnerTubeService.shared.fetchHomeFeed(topicQuery: query)
            let ranked = neuro.rank(candidates: fetched, subscribedChannelIDs: store.subscribedChannelIDs)
            videos = ranked
            neuro.recordImpressions(ranked.prefix(12).map(\.id))
        } catch {
            errorMessage = error.localizedDescription
        }
    }
}
