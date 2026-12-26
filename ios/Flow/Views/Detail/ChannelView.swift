import SwiftUI

struct ChannelView: View {
    let channelId: String
    let fallbackName: String

    @EnvironmentObject private var store: LocalStore

    @State private var data: ChannelPageData?
    @State private var tab: ChannelTab = .videos
    @State private var isLoading = false
    @State private var errorMessage: String?

    enum ChannelTab: String, CaseIterable {
        case videos = "Videos"
        case shorts = "Shorts"
        case playlists = "Playlists"
    }

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 16) {
                if let info = data?.info {
                    header(info)
                }

                Picker("Tab", selection: $tab) {
                    ForEach(ChannelTab.allCases, id: \.self) { t in
                        Text(t.rawValue).tag(t)
                    }
                }
                .pickerStyle(.segmented)
                .padding(.horizontal)

                if isLoading && data == nil {
                    ProgressView("Loading channel…")
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 48)
                } else if let errorMessage, data == nil {
                    ContentUnavailableView("Couldn't Load Channel", systemImage: "person.crop.circle.badge.exclamationmark", description: Text(errorMessage))
                } else if let data {
                    switch tab {
                    case .videos:
                        ForEach(data.videos) { v in
                            VideoCardView(video: v).padding(.horizontal)
                        }
                    case .shorts:
                        LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 12) {
                            ForEach(data.shorts) { s in
                                CompactShortTile(video: s, queue: data.shorts)
                            }
                        }
                        .padding(.horizontal)
                    case .playlists:
                        ForEach(data.playlists) { pl in
                            NavigationLink(value: AppRoute.playlist(pl.id, pl.title)) {
                                HStack(spacing: 12) {
                                    AsyncThumbView(url: URL(string: pl.thumbnailURL), cornerRadius: 10)
                                        .frame(width: 96, height: 54)
                                    VStack(alignment: .leading, spacing: 3) {
                                        Text(pl.title)
                                            .font(.subheadline.weight(.semibold))
                                            .foregroundStyle(.primary)
                                        Text(pl.videoCountText)
                                            .font(.caption)
                                            .foregroundStyle(.secondary)
                                    }
                                    Spacer()
                                }
                                .padding(.horizontal)
                            }
                        }
                    }
                }
            }
            .padding(.bottom, 100)
        }
        .navigationTitle(data?.info.name ?? fallbackName)
        .navigationBarTitleDisplayMode(.inline)
        .task {
            if data == nil {
                await load()
            }
        }
    }

    private func header(_ info: ChannelInfo) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            if !info.bannerURL.isEmpty {
                AsyncThumbView(url: URL(string: info.bannerURL), cornerRadius: 0)
                    .frame(height: 120)
                    .frame(maxWidth: .infinity)
                    .clipped()
            }
            HStack(spacing: 14) {
                ChannelAvatarView(
                    channelId: info.id,
                    channelName: info.name,
                    avatarURL: info.avatarURL,
                    size: 64
                )
                VStack(alignment: .leading, spacing: 3) {
                    Text(info.name).font(.title3.bold())
                    if !info.handle.isEmpty {
                        Text(info.handle).font(.caption).foregroundStyle(.secondary)
                    }
                    if !info.subscriberCountText.isEmpty {
                        Text(info.subscriberCountText).font(.caption).foregroundStyle(.secondary)
                    }
                }
                Spacer()
                Button {
                    store.toggleSubscription(info)
                } label: {
                    Text(store.isSubscribed(info.id) ? "Subscribed" : "Subscribe")
                        .font(.subheadline.weight(.semibold))
                }
                .flowGlassProminentButtonStyle()
            }
            .padding(.horizontal)

            if !info.descriptionText.isEmpty {
                Text(info.descriptionText)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .lineLimit(3)
                    .padding(.horizontal)
            }
        }
    }

    private func load() async {
        isLoading = true
        errorMessage = nil
        defer { isLoading = false }
        do {
            let page = try await InnerTubeService.shared.fetchChannel(channelId: channelId, fallbackName: fallbackName)
            data = page
            if store.isSubscribed(page.info.id) {
                store.updateChannelInfo(page.info)
            }
        } catch {
            errorMessage = error.localizedDescription
        }
    }
}

private struct CompactShortTile: View {
    let video: VideoItem
    var queue: [VideoItem] = []
    @EnvironmentObject private var player: FlowPlayerManager

    var body: some View {
        Button {
            player.openShort(video, inQueue: queue.isEmpty ? [video] : queue)
        } label: {
            ZStack(alignment: .bottomLeading) {
                AsyncThumbView(url: video.highResThumbnailURL, cornerRadius: 12)
                    .aspectRatio(9.0 / 16.0, contentMode: .fill)
                    .clipped()
                Text(video.title)
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(.white)
                    .lineLimit(2)
                    .padding(8)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(Color.black.opacity(0.45))
            }
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
        }
        .buttonStyle(.plain)
    }
}
