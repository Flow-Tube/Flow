import SwiftUI

struct VideoCardView: View {
    let video: VideoItem
    var edgeToEdge: Bool = false
    var onNotInterested: (() -> Void)? = nil

    @EnvironmentObject private var store: LocalStore
    @EnvironmentObject private var player: FlowPlayerManager
    @EnvironmentObject private var downloads: DownloadManager

    @State private var branding: DeArrowBranding?
    @State private var showWhySheet: Bool = false

    private var displayTitle: String {
        if store.settings.deArrowEnabled, let t = branding?.title, !t.isEmpty {
            return t
        }
        return video.title
    }

    private var displayThumbURL: URL? {
        if store.settings.deArrowEnabled, let u = branding?.thumbnailURL, let url = URL(string: u) {
            return url
        }
        return video.highResThumbnailURL
    }

    private var watchProgress: Double {
        guard let entry = store.history.first(where: { $0.video.id == video.id }) else { return 0 }
        return entry.completionRatio > 0.05 ? min(1.0, entry.completionRatio) : 0
    }

    var body: some View {
        Button {
            player.playVideo(video)
        } label: {
            VStack(alignment: .leading, spacing: 10) {
                Color.clear
                    .aspectRatio(16.0 / 9.0, contentMode: .fit)
                    .overlay(
                        ZStack(alignment: .bottomTrailing) {
                            AsyncThumbView(url: displayThumbURL, cornerRadius: edgeToEdge ? 0 : 12)
                                .frame(maxWidth: .infinity, maxHeight: .infinity)
                                .clipped()

                            if !video.durationText.isEmpty {
                                Text(video.durationText)
                                    .font(.caption2.weight(.bold).monospacedDigit())
                                    .foregroundStyle(.white)
                                    .padding(.horizontal, 6)
                                    .padding(.vertical, 3)
                                    .background(
                                        video.isLive ? Color.red : Color.black.opacity(0.80),
                                        in: RoundedRectangle(cornerRadius: 5, style: .continuous)
                                    )
                                    .padding(8)
                            }

                            if watchProgress > 0 {
                                GeometryReader { geo in
                                    Rectangle()
                                        .fill(Color.red)
                                        .frame(width: geo.size.width * watchProgress, height: 3)
                                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomLeading)
                                }
                                .allowsHitTesting(false)
                            }
                        }
                    )
                    .clipShape(RoundedRectangle(cornerRadius: edgeToEdge ? 0 : 12, style: .continuous))

                HStack(alignment: .top, spacing: 11) {
                    channelAvatarView(size: 36)

                    VStack(alignment: .leading, spacing: 3) {
                        Text(displayTitle)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(.primary)
                            .lineLimit(2)
                            .multilineTextAlignment(.leading)

                        Text(metadataLine)
                            .font(.caption)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)

                    Menu {
                        Button {
                            player.addToQueue(video)
                        } label: {
                            Label("Add to Queue", systemImage: "text.badge.plus")
                        }
                        Button {
                            store.toggleFavorite(video)
                        } label: {
                            Label(
                                store.isFavorite(video.id) ? "Remove Favorite" : "Save to Favorites",
                                systemImage: store.isFavorite(video.id) ? "heart.slash" : "heart"
                            )
                        }
                        if !store.playlists.isEmpty {
                            Menu("Add to Playlist") {
                                ForEach(store.playlists) { pl in
                                    Button(pl.name) {
                                        store.addVideo(video, toPlaylist: pl.id)
                                    }
                                }
                            }
                        }
                        Button {
                            Task { await downloads.download(video: video, audioOnly: false) }
                        } label: {
                            Label("Download Video", systemImage: "arrow.down.circle")
                        }
                        Button {
                            Task { await downloads.download(video: video, audioOnly: true) }
                        } label: {
                            Label("Download Audio", systemImage: "waveform.circle")
                        }
                        if !video.channelId.isEmpty {
                            NavigationLink(value: AppRoute.channel(video.channelId, video.channelName)) {
                                Label("Open Channel", systemImage: "person.crop.circle")
                            }
                        }
                        Button {
                            showWhySheet = true
                        } label: {
                            Label("Why this video?", systemImage: "info.circle")
                        }
                        if let onNotInterested {
                            Divider()
                            Button(role: .destructive) {
                                onNotInterested()
                            } label: {
                                Label("Not Interested", systemImage: "hand.thumbsdown")
                            }
                        }
                    } label: {
                        Image(systemName: "ellipsis")
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                            .frame(width: 32, height: 32)
                    }
                    .accessibilityLabel("More actions for \(displayTitle)")
                }
                .padding(.horizontal, edgeToEdge ? 14 : 0)
            }
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .combine)
        .accessibilityLabel("\(displayTitle), \(metadataLine)")
        .sheet(isPresented: $showWhySheet) {
            WhyThisVideoSheet(
                video: video,
                explanation: FlowFeedEngine.shared.explanation(for: video.id)
            )
            .presentationDetents([.medium, .large])
        }
        .task(id: video.id) {
            if store.settings.deArrowEnabled {
                if let cached = await DeArrowService.shared.cachedBranding(for: video.id) {
                    branding = cached
                } else {
                    branding = await DeArrowService.shared.fetchBranding(for: video.id)
                }
            }
        }
    }

    @ViewBuilder
    private func channelAvatarView(size: CGFloat) -> some View {
        ChannelAvatarView(
            channelId: video.channelId,
            channelName: video.channelName,
            avatarURL: video.channelAvatarURL,
            size: size
        )
    }

    private var metadataLine: String {
        let name = store.resolvedChannelName(channelId: video.channelId, current: video.channelName)
        return [name, video.viewCountText, video.publishedText]
            .filter { !$0.isEmpty }
            .joined(separator: " • ")
    }
}

struct CompactVideoRow: View {
    let video: VideoItem

    @EnvironmentObject private var player: FlowPlayerManager

    var body: some View {
        Button {
            player.playVideo(video)
        } label: {
            HStack(spacing: 12) {
                ZStack(alignment: .bottomTrailing) {
                    AsyncThumbView(url: video.highResThumbnailURL, cornerRadius: 10)
                        .frame(width: video.isMusic ? 56 : 132, height: video.isMusic ? 56 : 74)
                        .clipped()
                    if !video.isMusic && !video.durationText.isEmpty {
                        Text(video.durationText)
                            .font(.caption2.weight(.bold).monospacedDigit())
                            .foregroundStyle(.white)
                            .padding(.horizontal, 5)
                            .padding(.vertical, 2)
                            .background(.black.opacity(0.78), in: Capsule())
                            .padding(4)
                    }
                }
                VStack(alignment: .leading, spacing: 4) {
                    Text(video.title)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.primary)
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                    Text([video.channelName, video.viewCountText].filter { !$0.isEmpty }.joined(separator: " • "))
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
                Spacer()
            }
        }
        .buttonStyle(.plain)
    }
}
