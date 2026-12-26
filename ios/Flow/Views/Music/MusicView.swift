import SwiftUI

struct MusicView: View {
    @EnvironmentObject private var player: FlowPlayerManager

    @State private var shelves: [(title: String, items: [VideoItem])] = []
    @State private var isLoading: Bool = false
    @State private var errorMessage: String?

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 24) {
                if isLoading && shelves.isEmpty {
                    ProgressView("Loading YouTube Music…")
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 60)
                } else if let errorMessage, shelves.isEmpty {
                    ContentUnavailableView("Couldn't Load Music", systemImage: "music.note", description: Text(errorMessage))
                } else {
                    ForEach(shelves, id: \.title) { shelf in
                        VStack(alignment: .leading, spacing: 12) {
                            HStack {
                                Text(shelf.title)
                                    .font(.title3.bold())
                                Spacer()
                                Button {
                                    if let first = shelf.items.first {
                                        player.playMusic(first, inQueue: shelf.items)
                                    }
                                } label: {
                                    Label("Play", systemImage: "play.fill")
                                        .font(.caption.weight(.semibold))
                                }
                                .flowGlassButtonStyle()
                            }
                            .padding(.horizontal)

                            ScrollView(.horizontal, showsIndicators: false) {
                                HStack(alignment: .top, spacing: 14) {
                                    ForEach(shelf.items) { track in
                                        Button {
                                            player.playMusic(track, inQueue: shelf.items)
                                        } label: {
                                            VStack(alignment: .leading, spacing: 6) {
                                                AsyncThumbView(url: track.highResThumbnailURL, cornerRadius: 12)
                                                    .frame(width: 148, height: 148)
                                                    .clipped()
                                                Text(track.title)
                                                    .font(.subheadline.weight(.semibold))
                                                    .foregroundStyle(.primary)
                                                    .lineLimit(1)
                                                    .frame(width: 148, alignment: .leading)
                                                Text(track.channelName)
                                                    .font(.caption)
                                                    .foregroundStyle(.secondary)
                                                    .lineLimit(1)
                                                    .frame(width: 148, alignment: .leading)
                                            }
                                        }
                                        .buttonStyle(.plain)
                                    }
                                }
                                .padding(.horizontal)
                            }
                        }
                    }
                }
            }
            .padding(.top, 8)
            .padding(.bottom, 100)
        }
        .navigationTitle("Music")
        .refreshable {
            await loadMusic()
        }
        .task {
            if shelves.isEmpty {
                await loadMusic()
            }
        }
    }

    private func loadMusic() async {
        guard !isLoading else { return }
        isLoading = true
        errorMessage = nil
        let task = Task {
            try await InnerTubeService.shared.fetchMusicHome()
        }
        defer { isLoading = false }
        do {
            let fetched = try await task.value
            if !fetched.isEmpty {
                shelves = fetched
            } else if shelves.isEmpty {
                errorMessage = "No music results returned right now."
            }
        } catch is CancellationError {
            return
        } catch {
            if (error as NSError).code == NSURLErrorCancelled { return }
            if shelves.isEmpty {
                errorMessage = error.localizedDescription
            }
        }
    }
}
