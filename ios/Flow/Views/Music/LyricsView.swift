import SwiftUI

struct LyricsView: View {
    @EnvironmentObject private var player: FlowPlayerManager

    private var activeIndex: Int? {
        guard let lyrics = player.lyrics, lyrics.isSynced else { return nil }
        let t = player.currentTime
        return lyrics.lines.lastIndex(where: { $0.timeSeconds <= t + 0.25 })
    }

    var body: some View {
        Group {
            if player.isLoadingLyrics {
                ProgressView("Finding lyrics…")
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else if let lyrics = player.lyrics, !lyrics.lines.isEmpty {
                ScrollViewReader { proxy in
                    ScrollView {
                        LazyVStack(alignment: .leading, spacing: 18) {
                            ForEach(Array(lyrics.lines.enumerated()), id: \.element.id) { index, line in
                                let isCurrent = (activeIndex == index)
                                Button {
                                    if lyrics.isSynced {
                                        player.seek(to: line.timeSeconds)
                                    }
                                } label: {
                                    Text(line.text)
                                        .font(isCurrent ? .title2.bold() : .title3.weight(.medium))
                                        .foregroundStyle(isCurrent ? Color.primary : Color.secondary.opacity(0.6))
                                        .multilineTextAlignment(.leading)
                                        .frame(maxWidth: .infinity, alignment: .leading)
                                        .scaleEffect(isCurrent ? 1.02 : 1.0, anchor: .leading)
                                        .animation(.easeOut(duration: 0.2), value: isCurrent)
                                }
                                .buttonStyle(.plain)
                                .id(index)
                            }
                            Text("Source: \(lyrics.source)")
                                .font(.caption)
                                .foregroundStyle(.tertiary)
                                .padding(.top, 16)
                        }
                        .padding(.horizontal, 24)
                        .padding(.vertical, 32)
                    }
                    .onChange(of: activeIndex) { _, newIdx in
                        if let newIdx {
                            withAnimation(.easeInOut(duration: 0.3)) {
                                proxy.scrollTo(newIdx, anchor: .center)
                            }
                        }
                    }
                }
            } else {
                ContentUnavailableView(
                    "No Lyrics Found",
                    systemImage: "quote.bubble",
                    description: Text("Try searching another version of this track.")
                )
            }
        }
        .task(id: player.currentVideo?.id) {
            if player.lyrics == nil {
                await player.fetchLyricsForCurrent()
            }
        }
    }
}
