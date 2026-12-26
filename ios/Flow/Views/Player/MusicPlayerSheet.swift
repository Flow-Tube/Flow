import SwiftUI

struct MusicPlayerSheet: View {
    @EnvironmentObject private var store: LocalStore
    @EnvironmentObject private var player: FlowPlayerManager
    @EnvironmentObject private var neuro: FlowNeuroEngine

    @State private var selectedPanel: MusicPanel = .player
    @State private var isScrubbing: Bool = false
    @State private var scrubValue: Double = 0

    enum MusicPanel: String, CaseIterable {
        case player = "Now Playing"
        case lyrics = "Lyrics"
        case queue = "Queue"
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 16) {
                Picker("View", selection: $selectedPanel) {
                    ForEach(MusicPanel.allCases, id: \.self) { panel in
                        Text(panel.rawValue).tag(panel)
                    }
                }
                .pickerStyle(.segmented)
                .padding(.horizontal)

                switch selectedPanel {
                case .player:
                    nowPlayingPanel
                case .lyrics:
                    LyricsView()
                case .queue:
                    queuePanel
                }
            }
            .padding(.top, 12)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    AirPlayButton(tintColor: .label)
                        .frame(width: 28, height: 28)
                }
            }
        }
    }

    private var nowPlayingPanel: some View {
        VStack(spacing: 20) {
            Spacer(minLength: 4)
            AsyncThumbView(url: player.currentVideo?.highResThumbnailURL, cornerRadius: 24)
                .frame(width: 290, height: 290)
                .clipped()
                .shadow(color: .black.opacity(0.25), radius: 22, y: 12)

            VStack(spacing: 6) {
                Text(player.currentVideo?.title ?? "Nothing Playing")
                    .font(.title2.bold())
                    .lineLimit(2)
                    .multilineTextAlignment(.center)
                Text(player.currentVideo?.channelName ?? "")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
            }
            .padding(.horizontal, 24)

            VStack(spacing: 4) {
                Slider(
                    value: Binding(
                        get: { isScrubbing ? scrubValue : player.currentTime },
                        set: { scrubValue = $0 }
                    ),
                    in: 0...max(1, player.duration),
                    onEditingChanged: { editing in
                        isScrubbing = editing
                        if !editing { player.seek(to: scrubValue) }
                    }
                )
                HStack {
                    Text(FlowFormat.duration(isScrubbing ? scrubValue : player.currentTime))
                    Spacer()
                    Text(FlowFormat.duration(player.duration))
                }
                .font(.caption.monospacedDigit())
                .foregroundStyle(.secondary)
            }
            .padding(.horizontal, 24)

            HStack(spacing: 34) {
                Button { player.toggleShuffle() } label: {
                    Image(systemName: "shuffle")
                        .foregroundStyle(player.shuffleEnabled ? AnyShapeStyle(.tint) : AnyShapeStyle(.secondary))
                }
                Button { player.playPrevious() } label: {
                    Image(systemName: "backward.fill").font(.title2)
                }
                Button { player.togglePlayPause() } label: {
                    Image(systemName: player.isPlaying ? "pause.circle.fill" : "play.circle.fill")
                        .font(.system(size: 64))
                }
                Button { player.playNext() } label: {
                    Image(systemName: "forward.fill").font(.title2)
                }
                Button { player.cycleRepeatMode() } label: {
                    Image(systemName: player.repeatMode == .one ? "repeat.1" : "repeat")
                        .foregroundStyle(player.repeatMode != .off ? AnyShapeStyle(.tint) : AnyShapeStyle(.secondary))
                }
            }
            .buttonStyle(.plain)

            HStack(spacing: 24) {
                if let video = player.currentVideo {
                    Button {
                        store.toggleFavorite(video)
                        neuro.recordLike(video: video)
                    } label: {
                        Image(systemName: store.isFavorite(video.id) ? "heart.fill" : "heart")
                            .foregroundStyle(store.isFavorite(video.id) ? .red : .primary)
                    }
                    .flowGlassButtonStyle()
                }
                Menu {
                    ForEach([0.75, 1.0, 1.25, 1.5, 2.0], id: \.self) { speed in
                        Button(String(format: "%.2gx", speed)) {
                            player.setSpeed(speed)
                        }
                    }
                } label: {
                    Text(String(format: "%.2gx", player.playbackSpeed))
                        .font(.caption.weight(.semibold))
                }
                .flowGlassButtonStyle()

                Menu {
                    Button("Off") { player.startSleepTimer(minutes: 0) }
                    Button("15 min") { player.startSleepTimer(minutes: 15) }
                    Button("30 min") { player.startSleepTimer(minutes: 30) }
                    Button("60 min") { player.startSleepTimer(minutes: 60) }
                } label: {
                    Label(
                        player.sleepTimerRemaining.map { FlowFormat.duration($0) } ?? "Timer",
                        systemImage: "moon.zzz"
                    )
                    .font(.caption.weight(.semibold))
                }
                .flowGlassButtonStyle()
            }

            Spacer(minLength: 16)
        }
    }

    private var queuePanel: some View {
        List {
            ForEach(Array(player.queue.enumerated()), id: \.element.id) { idx, item in
                Button {
                    player.queueIndex = idx
                    player.playVideo(item, openPlayer: false)
                } label: {
                    HStack(spacing: 12) {
                        AsyncThumbView(url: item.highResThumbnailURL, cornerRadius: 8)
                            .frame(width: 44, height: 44)
                            .clipped()
                        VStack(alignment: .leading, spacing: 2) {
                            Text(item.title)
                                .font(.subheadline.weight(player.currentVideo?.id == item.id ? .bold : .regular))
                                .foregroundStyle(player.currentVideo?.id == item.id ? AnyShapeStyle(.tint) : AnyShapeStyle(.primary))
                                .lineLimit(1)
                            Text(item.channelName)
                                .font(.caption)
                                .foregroundStyle(.secondary)
                                .lineLimit(1)
                        }
                        Spacer()
                    }
                }
                .buttonStyle(.plain)
            }
            .onDelete { offsets in
                player.removeFromQueue(at: offsets)
            }
            .onMove { source, destination in
                player.moveInQueue(from: source, to: destination)
            }
        }
        .listStyle(.plain)
        .toolbar {
            ToolbarItem(placement: .topBarLeading) {
                EditButton()
            }
        }
    }
}
