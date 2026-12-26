import SwiftUI

struct MiniPlayerBar: View {
    @EnvironmentObject private var player: FlowPlayerManager

    var body: some View {
        if #available(iOS 26.0, *) {
            AdaptiveAccessoryContent()
        } else {
            miniBarBody(isInline: false)
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .flowGlassCapsule(interactive: true)
        }
    }

    @available(iOS 26.0, *)
    private struct AdaptiveAccessoryContent: View {
        @Environment(\.tabViewBottomAccessoryPlacement) private var placement
        @EnvironmentObject private var player: FlowPlayerManager

        var body: some View {
            HStack(spacing: 10) {
                AsyncThumbView(url: player.currentVideo?.highResThumbnailURL, cornerRadius: 6)
                    .frame(width: placement == .inline ? 28 : 40, height: placement == .inline ? 28 : 40)

                VStack(alignment: .leading, spacing: 1) {
                    Text(player.currentVideo?.title ?? "")
                        .font(.subheadline.weight(.semibold))
                        .lineLimit(1)
                    if placement != .inline, let ch = player.currentVideo?.channelName, !ch.isEmpty {
                        Text(ch)
                            .font(.caption)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }
                }
                Spacer(minLength: 4)

                Button {
                    player.togglePlayPause()
                } label: {
                    Image(systemName: player.isPlaying ? "pause.fill" : "play.fill")
                        .font(.body.weight(.semibold))
                        .frame(width: 30, height: 30)
                }
                .buttonStyle(.plain)

                if placement != .inline {
                    Button {
                        player.playNext()
                    } label: {
                        Image(systemName: "forward.fill")
                            .font(.subheadline)
                            .frame(width: 30, height: 30)
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 12)
            .contentShape(Rectangle())
            .onTapGesture {
                if player.isAudioMode {
                    player.isMusicSheetPresented = true
                } else {
                    player.isVideoSheetPresented = true
                }
            }
        }
    }

    private func miniBarBody(isInline: Bool) -> some View {
        HStack(spacing: 10) {
            AsyncThumbView(url: player.currentVideo?.highResThumbnailURL, cornerRadius: 8)
                .frame(width: 42, height: 42)
            VStack(alignment: .leading, spacing: 2) {
                Text(player.currentVideo?.title ?? "")
                    .font(.subheadline.weight(.semibold))
                    .lineLimit(1)
                Text(player.currentVideo?.channelName ?? "")
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
            }
            Spacer()
            Button {
                player.togglePlayPause()
            } label: {
                Image(systemName: player.isPlaying ? "pause.fill" : "play.fill")
                    .font(.title3)
            }
            .buttonStyle(.plain)
            Button {
                player.playNext()
            } label: {
                Image(systemName: "forward.fill")
                    .font(.body)
            }
            .buttonStyle(.plain)
        }
        .contentShape(Rectangle())
        .onTapGesture {
            if player.isAudioMode {
                player.isMusicSheetPresented = true
            } else {
                player.isVideoSheetPresented = true
            }
        }
    }
}
