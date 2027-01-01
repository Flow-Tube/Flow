import SwiftUI

struct SearchView: View {
    @EnvironmentObject private var store: LocalStore
    @EnvironmentObject private var neuro: FlowNeuroEngine
    @EnvironmentObject private var player: FlowPlayerManager

    @State private var query: String = ""
    @State private var submittedQuery: String = ""
    @State private var filter: SearchFilter = .all
    @State private var suggestions: [String] = []
    @State private var results = SearchResultsBundle(videos: [], channels: [], playlists: [])
    @State private var isLoading: Bool = false
    @State private var errorMessage: String?

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 14) {
                filterBar

                if !suggestions.isEmpty && submittedQuery.isEmpty && !query.isEmpty {
                    suggestionsList
                } else if isLoading {
                    ProgressView("Searching…")
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 48)
                } else if let errorMessage {
                    ContentUnavailableView("Search Failed", systemImage: "exclamationmark.triangle", description: Text(errorMessage))
                } else if submittedQuery.isEmpty {
                    recentSearchesSection
                } else {
                    resultsList
                }
            }
            .padding(.top, 8)
            .padding(.bottom, 100)
        }
        .navigationTitle("Search")
        .searchable(text: $query, prompt: "Videos, music, channels…")
        .onSubmit(of: .search) {
            runSearch(query)
        }
        .onChange(of: query) { _, newValue in
            if newValue.trimmingCharacters(in: .whitespaces).isEmpty {
                submittedQuery = ""
                suggestions = []
                results = SearchResultsBundle(videos: [], channels: [], playlists: [])
            } else if submittedQuery != newValue {
                Task {
                    try? await Task.sleep(nanoseconds: 220_000_000)
                    guard query == newValue else { return }
                    suggestions = await InnerTubeService.shared.searchSuggestions(query: newValue)
                }
            }
        }
    }

    private var filterBar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(SearchFilter.allCases) { item in
                    Button {
                        filter = item
                        if !submittedQuery.isEmpty {
                            runSearch(submittedQuery)
                        }
                    } label: {
                        Text(item.rawValue)
                            .font(.subheadline.weight(.medium))
                            .padding(.horizontal, 14)
                            .padding(.vertical, 7)
                            .foregroundStyle(filter == item ? Color.white : Color.primary)
                            .background(filter == item ? AnyShapeStyle(.tint) : AnyShapeStyle(Color.clear), in: Capsule())
                    }
                    .buttonStyle(.plain)
                    .flowGlassCapsule(interactive: true)
                }
            }
            .padding(.horizontal)
        }
    }

    private var suggestionsList: some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(suggestions, id: \.self) { text in
                Button {
                    query = text
                    runSearch(text)
                } label: {
                    HStack(spacing: 12) {
                        Image(systemName: "magnifyingglass")
                            .foregroundStyle(.secondary)
                        Text(text)
                            .foregroundStyle(.primary)
                        Spacer()
                        Image(systemName: "arrow.up.left")
                            .font(.caption)
                            .foregroundStyle(.tertiary)
                    }
                    .padding(.horizontal)
                    .padding(.vertical, 12)
                }
                .buttonStyle(.plain)
                Divider().padding(.leading, 44)
            }
        }
    }

    private var recentSearchesSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            if store.recentSearches.isEmpty {
                ContentUnavailableView(
                    "Search YouTube & Music",
                    systemImage: "magnifyingglass",
                    description: Text("Ad-free, private, zero Google account required.")
                )
                .padding(.top, 48)
            } else {
                HStack {
                    Text("Recent")
                        .font(.headline)
                    Spacer()
                    Button("Clear") {
                        store.clearRecentSearches()
                    }
                    .font(.subheadline)
                }
                .padding(.horizontal)

                ForEach(store.recentSearches, id: \.self) { item in
                    Button {
                        query = item
                        runSearch(item)
                    } label: {
                        HStack(spacing: 12) {
                            Image(systemName: "clock.arrow.circlepath")
                                .foregroundStyle(.secondary)
                            Text(item)
                                .foregroundStyle(.primary)
                            Spacer()
                        }
                        .padding(.horizontal)
                        .padding(.vertical, 10)
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    private var resultsList: some View {
        VStack(alignment: .leading, spacing: 14) {
            if results.videos.isEmpty && results.channels.isEmpty && results.playlists.isEmpty {
                ContentUnavailableView.search(text: submittedQuery)
            } else {
                if !results.channels.isEmpty {
                    ForEach(results.channels) { ch in
                        NavigationLink(value: AppRoute.channel(ch.id, ch.name)) {
                            HStack(spacing: 12) {
                                AsyncThumbView(url: URL(string: ch.avatarURL), cornerRadius: 26)
                                    .frame(width: 52, height: 52)
                                    .clipShape(Circle())
                                VStack(alignment: .leading, spacing: 3) {
                                    Text(ch.name)
                                        .font(.subheadline.weight(.semibold))
                                        .foregroundStyle(.primary)
                                    Text(ch.subscriberCountText)
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                }
                                Spacer()
                                Image(systemName: "chevron.right")
                                    .font(.caption)
                                    .foregroundStyle(.tertiary)
                            }
                            .padding(.horizontal)
                        }
                    }
                }

                if !results.playlists.isEmpty {
                    ForEach(results.playlists) { pl in
                        NavigationLink(value: AppRoute.playlist(pl.id, pl.title)) {
                            HStack(spacing: 12) {
                                AsyncThumbView(url: URL(string: pl.thumbnailURL), cornerRadius: 10)
                                    .frame(width: 96, height: 54)
                                    .clipped()
                                VStack(alignment: .leading, spacing: 3) {
                                    Text(pl.title)
                                        .font(.subheadline.weight(.semibold))
                                        .foregroundStyle(.primary)
                                        .lineLimit(2)
                                    Text([pl.author, pl.videoCountText].filter { !$0.isEmpty }.joined(separator: " • "))
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                }
                                Spacer()
                            }
                            .padding(.horizontal)
                        }
                    }
                }

                ForEach(results.videos) { video in
                    if filter == .music {
                        Button {
                            player.playMusic(video, inQueue: results.videos)
                        } label: {
                            HStack(spacing: 12) {
                                AsyncThumbView(url: video.highResThumbnailURL, cornerRadius: 10)
                                    .frame(width: 56, height: 56)
                                    .clipped()
                                VStack(alignment: .leading, spacing: 3) {
                                    Text(video.title)
                                        .font(.subheadline.weight(.semibold))
                                        .foregroundStyle(.primary)
                                        .lineLimit(1)
                                    Text(video.channelName)
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                        .lineLimit(1)
                                }
                                Spacer()
                                Text(video.durationText)
                                    .font(.caption.monospacedDigit())
                                    .foregroundStyle(.secondary)
                            }
                            .padding(.horizontal)
                        }
                        .buttonStyle(.plain)
                    } else {
                        VideoCardView(video: video)
                            .padding(.horizontal)
                    }
                }
            }
        }
    }

    private func runSearch(_ raw: String) {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        submittedQuery = trimmed
        suggestions = []
        errorMessage = nil
        isLoading = true
        store.addRecentSearch(trimmed)
        neuro.recordSearch(query: trimmed)

        Task {
            do {
                results = try await InnerTubeService.shared.search(query: trimmed, filter: filter)
            } catch {
                errorMessage = error.localizedDescription
            }
            isLoading = false
        }
    }
}
