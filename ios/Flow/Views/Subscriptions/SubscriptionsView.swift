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
                                        AsyncThumbView(url: URL(string: ch.avatarURL), cornerRadius: 28)
                                            .frame(width: 56, height: 56)
                                            .clipShape(Circle())
                                        Text(ch.name)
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
        }
    }

    private func loadFeed() async {
        isLoading = true
        defer { isLoading = false }
        var collected: [VideoItem] = []
        let targets = Array(store.subscriptions.prefix(12))
        await withTaskGroup(of: [VideoItem].self) { group in
            for ch in targets {
                group.addTask {
                    let page = try? await InnerTubeService.shared.fetchChannel(channelId: ch.id, fallbackName: ch.name)
                    return Array((page?.videos ?? []).prefix(5))
                }
            }
            for await batch in group {
                collected.append(contentsOf: batch)
            }
        }
        var seen = Set<String>()
        feed = collected.filter { seen.insert($0.id).inserted }
    }
}
