import SwiftUI

struct SubscriptionsView: View {
    @EnvironmentObject private var store: LocalStore

    @State private var feed: [VideoItem] = []
    @State private var isLoading = false

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 18) {
                if store.subscriptions.isEmpty {
                    ContentUnavailableView(
                        "No Subscriptions Yet",
                        systemImage: "person.2.slash",
                        description: Text("Subscribe to channels locally — zero Google account needed.")
                    )
                    .padding(.top, 60)
                } else {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 14) {
                            ForEach(store.subscriptions) { ch in
                                NavigationLink(value: AppRoute.channel(ch.id, ch.name)) {
                                    VStack(spacing: 6) {
                                        ChannelAvatarView(
                                            channelId: ch.id,
                                            channelName: ch.name,
                                            avatarURL: ch.avatarURL,
                                            size: 56
                                        )
                                        Text(store.resolvedChannelName(channelId: ch.id, current: ch.name))
                                            .font(.caption2)
                                            .foregroundStyle(.primary)
                                            .lineLimit(1)
                                            .frame(width: 68)
                                    }
                                }
                            }
                        }
                        .padding(.horizontal)
                    }

                    if isLoading && feed.isEmpty {
                        ProgressView("Fetching latest uploads…")
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 40)
                    } else {
                        ForEach(feed) { video in
                            VideoCardView(video: video)
                                .padding(.horizontal)
                        }
                    }
                }
            }
            .padding(.top, 8)
            .padding(.bottom, 100)
        }
        .navigationTitle("Subscriptions")
        .refreshable {
            await loadFeed()
        }
        .task {
            if feed.isEmpty && !store.subscriptions.isEmpty {
                await loadFeed()
            }
            await store.hydrateMissingChannelMetadata(maxCount: 24)
        }
    }

    private func loadFeed() async {
        guard !isLoading else { return }
        isLoading = true
        defer { isLoading = false }

        let targets = Array(store.subscriptions.prefix(12))
        let task = Task { () -> ([ChannelInfo], [VideoItem]) in
            var collected: [VideoItem] = []
            var hydratedInfos: [ChannelInfo] = []
            await withTaskGroup(of: (ChannelInfo?, [VideoItem]).self) { group in
                for ch in targets {
                    group.addTask {
                        let page = try? await InnerTubeService.shared.fetchChannel(channelId: ch.id, fallbackName: ch.name)
                        return (page?.info, Array((page?.videos ?? []).prefix(5)))
                    }
                }
                for await (info, batch) in group {
                    if let info { hydratedInfos.append(info) }
                    collected.append(contentsOf: batch)
                }
            }
            return (hydratedInfos, collected)
        }

        let (hydratedInfos, collected) = await task.value
        store.updateChannelInfoBatch(hydratedInfos)
        var seen = Set<String>()
        let unique = collected.filter { seen.insert($0.id).inserted }
        if !unique.isEmpty {
            feed = unique
        }
    }
}
