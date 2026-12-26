import SwiftUI

struct PlaylistView: View {
    let playlistId: String?
    let fallbackTitle: String
    let localPlaylistId: String?

    @EnvironmentObject private var store: LocalStore
    @EnvironmentObject private var player: FlowPlayerManager

    @State private var remoteDetail: PlaylistDetail?
    @State private var isLoading = false
    @State private var errorMessage: String?

    private var localPlaylist: UserPlaylist? {
        guard let localPlaylistId else { return nil }
        return store.playlists.first(where: { $0.id == localPlaylistId })
    }

    private var items: [VideoItem] {
        localPlaylist?.items ?? remoteDetail?.items ?? []
    }

    private var titleText: String {
        localPlaylist?.name ?? remoteDetail?.title ?? fallbackTitle
    }

    var body: some View {
        List {
            if !items.isEmpty {
                Section {
                    HStack(spacing: 12) {
                        Button {
                            if let first = items.first {
                                player.playVideo(first, queue: items)
                            }
                        } label: {
                            Label("Play All", systemImage: "play.fill")
                                .frame(maxWidth: .infinity)
                        }
                        .flowGlassProminentButtonStyle()

                        Button {
                            let shuffled = items.shuffled()
                            if let first = shuffled.first {
                                player.shuffleEnabled = true
                                player.playVideo(first, queue: shuffled)
                            }
                        } label: {
                            Label("Shuffle", systemImage: "shuffle")
                                .frame(maxWidth: .infinity)
                        }
                        .flowGlassButtonStyle()
                    }
                    .listRowBackground(Color.clear)
                }
            }

            if isLoading && items.isEmpty {
                ProgressView("Loading playlist…")
                    .frame(maxWidth: .infinity)
            } else if let errorMessage, items.isEmpty {
                Text(errorMessage).foregroundStyle(.secondary)
            } else {
                ForEach(items) { item in
                    CompactVideoRow(video: item)
                }
                .onDelete { offsets in
                    if let localPlaylistId {
                        store.removeVideo(at: offsets, fromPlaylist: localPlaylistId)
                    }
                }
                .onMove { source, destination in
                    if let localPlaylistId {
                        store.moveVideo(from: source, to: destination, inPlaylist: localPlaylistId)
                    }
                }
            }
        }
        .listStyle(.plain)
        .navigationTitle(titleText)
        .toolbar {
            if localPlaylistId != nil {
                ToolbarItem(placement: .topBarTrailing) {
                    EditButton()
                }
            }
        }
        .task {
            if let playlistId, remoteDetail == nil {
                isLoading = true
                errorMessage = nil
                do {
                    remoteDetail = try await InnerTubeService.shared.fetchPlaylist(playlistId: playlistId, fallbackTitle: fallbackTitle)
                } catch {
                    errorMessage = error.localizedDescription
                }
                isLoading = false
            }
        }
    }
}
