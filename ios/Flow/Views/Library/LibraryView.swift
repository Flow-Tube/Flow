import SwiftUI

struct LibraryView: View {
    @EnvironmentObject private var store: LocalStore
    @EnvironmentObject private var neuro: FlowNeuroEngine

    @State private var showNewPlaylistAlert = false
    @State private var newPlaylistName = ""

    var body: some View {
        List {
            Section("Your Library") {
                NavigationLink(value: AppRoute.history) {
                    Label("Watch History (\(store.history.count))", systemImage: "clock.arrow.circlepath")
                }
                NavigationLink(value: AppRoute.favorites) {
                    Label("Favorites (\(store.favorites.count))", systemImage: "heart.fill")
                }
                NavigationLink(value: AppRoute.downloads) {
                    Label("Offline Downloads (\(store.downloads.count))", systemImage: "arrow.down.circle.fill")
                }
                NavigationLink(value: AppRoute.bookmarkedShorts) {
                    Label("Bookmarked Shorts (\(store.bookmarkedShorts.count))", systemImage: "bookmark.fill")
                }
                NavigationLink(value: AppRoute.subscriptions) {
                    Label("Subscriptions (\(store.subscriptions.count))", systemImage: "person.2.fill")
                }
            }

            Section {
                ForEach(store.playlists) { playlist in
                    NavigationLink(value: AppRoute.localPlaylist(playlist.id)) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(playlist.name)
                                .font(.body.weight(.medium))
                            Text("\(playlist.items.count) items")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    }
                }
                .onDelete { offsets in
                    for idx in offsets {
                        store.deletePlaylist(id: store.playlists[idx].id)
                    }
                }

                Button {
                    newPlaylistName = ""
                    showNewPlaylistAlert = true
                } label: {
                    Label("New Playlist", systemImage: "plus.circle")
                }
            } header: {
                Text("Playlists")
            }

            Section("Intelligence & Settings") {
                NavigationLink(value: AppRoute.tasteDashboard) {
                    Label("Your Taste (\(neuro.state.totalInteractions) signals)", systemImage: "sparkles")
                }
                NavigationLink(value: AppRoute.settings) {
                    Label("Settings", systemImage: "gearshape.fill")
                }
            }
        }
        .navigationTitle("Library")
        .alert("New Playlist", isPresented: $showNewPlaylistAlert) {
            TextField("Playlist name", text: $newPlaylistName)
            Button("Create") {
                store.createPlaylist(name: newPlaylistName)
            }
            Button("Cancel", role: .cancel) {}
        }
    }
}

enum LibraryCollectionKind {
    case history
    case favorites
    case downloads
    case shorts
}

struct LibraryCollectionView: View {
    let kind: LibraryCollectionKind
    @EnvironmentObject private var store: LocalStore

    private var title: String {
        switch kind {
        case .history: return "Watch History"
        case .favorites: return "Favorites"
        case .downloads: return "Offline Downloads"
        case .shorts: return "Bookmarked Shorts"
        }
    }

    var body: some View {
        List {
            switch kind {
            case .history:
                if store.history.isEmpty {
                    ContentUnavailableView("No History", systemImage: "clock")
                } else {
                    ForEach(store.history) { entry in
                        CompactVideoRow(video: entry.video)
                    }
                }
            case .favorites:
                if store.favorites.isEmpty {
                    ContentUnavailableView("No Favorites", systemImage: "heart")
                } else {
                    ForEach(store.favorites) { video in
                        CompactVideoRow(video: video)
                    }
                }
            case .downloads:
                if store.downloads.isEmpty {
                    ContentUnavailableView("No Offline Downloads", systemImage: "arrow.down.circle")
                } else {
                    ForEach(store.downloads) { dl in
                        VStack(alignment: .leading, spacing: 4) {
                            CompactVideoRow(video: dl.video)
                            Text("\(dl.qualityLabel) • \(FlowFormat.byteSize(dl.byteSize))")
                                .font(.caption2)
                                .foregroundStyle(.secondary)
                        }
                        .swipeActions {
                            Button(role: .destructive) {
                                store.removeDownload(videoId: dl.video.id)
                            } label: {
                                Label("Delete", systemImage: "trash")
                            }
                        }
                    }
                }
            case .shorts:
                if store.bookmarkedShorts.isEmpty {
                    ContentUnavailableView("No Bookmarked Shorts", systemImage: "bookmark")
                } else {
                    ForEach(store.bookmarkedShorts) { s in
                        CompactVideoRow(video: s)
                    }
                }
            }
        }
        .listStyle(.plain)
        .navigationTitle(title)
        .toolbar {
            if kind == .history && !store.history.isEmpty {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Clear", role: .destructive) {
                        store.clearHistory()
                    }
                }
            }
        }
    }
}
