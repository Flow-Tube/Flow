import SwiftUI
import UIKit
import AVFoundation

/// Compact floating draggable YouTube-style mini player card.
/// Hovers above the bottom navigation bar (no wide bar!) and snaps smoothly to screen corners.
struct FloatingMiniPlayer: View {
    @EnvironmentObject private var player: FlowPlayerManager

    private enum Corner {
        case topLeft, topRight, bottomLeft, bottomRight
    }

    @State private var corner: Corner = .bottomRight
    @State private var dragOffset: CGSize = .zero
    @State private var isDragging: Bool = false

    private var cardWidth: CGFloat {
        player.isAudioMode ? 176 : 196
    }

    private var cardHeight: CGFloat {
        player.isAudioMode ? 102 : 110
    }

    private var progress: Double {
        guard player.duration > 0 else { return 0 }
        return max(0, min(1, player.currentTime / player.duration))
    }

    var body: some View {
        GeometryReader { geo in
            let safeTop = geo.safeAreaInsets.top
            let safeBottom = geo.safeAreaInsets.bottom
            let anchor = anchorPoint(in: geo.size, safeTop: safeTop, safeBottom: safeBottom)

            miniCard
                .frame(width: cardWidth, height: cardHeight)
                .position(x: anchor.x + dragOffset.width, y: anchor.y + dragOffset.height)
                .scaleEffect(isDragging ? 1.03 : 1.0)
                .animation(.interactiveSpring(response: 0.28, dampingFraction: 0.82), value: isDragging)
                .gesture(
                    DragGesture(minimumDistance: 6)
                        .onChanged { value in
                            isDragging = true
                            dragOffset = value.translation
                        }
                        .onEnded { value in
                            let endX = anchor.x + value.translation.width
                            let endY = anchor.y + value.translation.height
                            let predictedX = anchor.x + value.predictedEndTranslation.width
                            let predictedY = anchor.y + value.predictedEndTranslation.height

                            let flungHorizontally = abs(predictedX - anchor.x) > geo.size.width * 0.58 && abs(value.velocity.width) > 450
                            let swipedDownPastBar = corner == .bottomLeft || corner == .bottomRight
                                ? (value.translation.height > 90 || predictedY > geo.size.height - safeBottom + 40)
                                : false

                            isDragging = false

                            if flungHorizontally || swipedDownPastBar {
                                withAnimation(.spring(response: 0.28, dampingFraction: 0.86)) {
                                    dragOffset = CGSize(
                                        width: flungHorizontally ? (value.translation.width > 0 ? geo.size.width : -geo.size.width) : value.translation.width,
                                        height: swipedDownPastBar ? 160 : value.translation.height
                                    )
                                }
                                Task { @MainActor in
                                    try? await Task.sleep(nanoseconds: 180_000_000)
                                    player.stop()
                                    dragOffset = .zero
                                }
                            } else {
                                let midX = geo.size.width / 2
                                let midY = geo.size.height / 2
                                let target: Corner
                                if endY < midY {
                                    target = endX < midX ? .topLeft : .topRight
                                } else {
                                    target = endX < midX ? .bottomLeft : .bottomRight
                                }
                                withAnimation(.spring(response: 0.36, dampingFraction: 0.84)) {
                                    corner = target
                                    dragOffset = .zero
                                }
                            }
                        }
                )
        }
        .ignoresSafeArea(.keyboard)
    }

    private func anchorPoint(in size: CGSize, safeTop: CGFloat, safeBottom: CGFloat) -> CGPoint {
        let edgePadding: CGFloat = 12
        let topOffset: CGFloat = max(safeTop, 12) + 56
        // Clear the pinned floating tab bar cleanly without overlapping it.
        let bottomOffset: CGFloat = max(safeBottom, 16) + 78

        let leftX = edgePadding + cardWidth / 2
        let rightX = size.width - edgePadding - cardWidth / 2
        let topY = topOffset + cardHeight / 2
        let bottomY = size.height - bottomOffset - cardHeight / 2

        switch corner {
        case .topLeft: return CGPoint(x: leftX, y: topY)
        case .topRight: return CGPoint(x: rightX, y: topY)
        case .bottomLeft: return CGPoint(x: leftX, y: bottomY)
        case .bottomRight: return CGPoint(x: rightX, y: bottomY)
        }
    }

    private var miniCard: some View {
        ZStack {
            // Live video layer for video playback; album art backdrop for audio mode.
            if player.isAudioMode {
                ZStack {
                    AsyncThumbView(
                        url: player.currentVideo?.highResThumbnailURL,
                        contentMode: .fill,
                        cornerRadius: 0,
                        maxPixelSize: 480
                    )
                    .frame(width: cardWidth, height: cardHeight)
                    .clipped()

                    Color.black.opacity(0.32)

                    if let title = player.currentVideo?.title, !title.isEmpty {
                        VStack {
                            Spacer()
                            Text(title)
                                .font(.system(size: 10, weight: .semibold))
                                .foregroundStyle(.white)
                                .lineLimit(1)
                                .padding(.horizontal, 8)
                                .padding(.bottom, 7)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .background(Color.black.opacity(0.45))
                        }
                    }
                }
            } else {
                MiniVideoLayerView(player: player.player)
                    .frame(width: cardWidth, height: cardHeight)
                    .allowsHitTesting(false)
            }

            // Center circular translucent play/pause button
            Button {
                player.togglePlayPause()
            } label: {
                Image(systemName: player.isPlaying ? "pause.fill" : "play.fill")
                    .font(.system(size: 17, weight: .bold))
                    .foregroundStyle(.white)
                    .frame(width: 40, height: 40)
                    .background(Color.black.opacity(0.48), in: Circle())
                    .overlay(
                        Circle()
                            .stroke(Color.white.opacity(0.22), lineWidth: 0.75)
                    )
            }
            .buttonStyle(.plain)
            .accessibilityLabel(player.isPlaying ? "Pause" : "Play")

            // Top-right circular close button
            VStack {
                HStack {
                    Spacer()
                    Button {
                        player.stop()
                    } label: {
                        Image(systemName: "xmark")
                            .font(.system(size: 10.5, weight: .bold))
                            .foregroundStyle(.white)
                            .frame(width: 24, height: 24)
                            .background(Color.black.opacity(0.62), in: Circle())
                    }
                    .buttonStyle(.plain)
                    .padding(6)
                    .accessibilityLabel("Close mini player")
                }
                Spacer()
            }

            // Thin red progress bar flush at the bottom edge
            VStack {
                Spacer()
                GeometryReader { pGeo in
                    ZStack(alignment: .leading) {
                        Rectangle()
                            .fill(Color.white.opacity(0.28))
                        Rectangle()
                            .fill(Color.red)
                            .frame(width: max(0, pGeo.size.width * progress))
                    }
                }
                .frame(height: 2.5)
            }
            .allowsHitTesting(false)
        }
        .background(Color.black)
        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .stroke(Color.white.opacity(0.18), lineWidth: 0.75)
        )
        .shadow(color: Color.black.opacity(0.42), radius: 14, x: 0, y: 6)
        .contentShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
        .onTapGesture {
            if player.isAudioMode {
                player.isMusicSheetPresented = true
            } else {
                player.isVideoSheetPresented = true
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityLabel("Mini player: \(player.currentVideo?.title ?? "")")
    }
}

/// Lightweight AVPlayerLayer wrapper without a competing AVPictureInPictureController,
/// so the floating mini player never interferes with VideoPlayerView's system PiP.
private struct MiniVideoLayerView: UIViewRepresentable {
    let player: AVPlayer

    func makeUIView(context: Context) -> MiniPlayerLayerUIView {
        MiniPlayerLayerUIView(player: player)
    }

    func updateUIView(_ uiView: MiniPlayerLayerUIView, context: Context) {
        if uiView.playerLayer.player !== player {
            uiView.playerLayer.player = player
        }
    }

    final class MiniPlayerLayerUIView: UIView {
        let playerLayer: AVPlayerLayer

        init(player: AVPlayer) {
            self.playerLayer = AVPlayerLayer(player: player)
            super.init(frame: .zero)
            backgroundColor = .black
            playerLayer.videoGravity = .resizeAspectFill
            layer.addSublayer(playerLayer)
        }

        required init?(coder: NSCoder) {
            fatalError("init(coder:) has not been implemented")
        }

        override func layoutSubviews() {
            super.layoutSubviews()
            playerLayer.frame = bounds
        }
    }
}
