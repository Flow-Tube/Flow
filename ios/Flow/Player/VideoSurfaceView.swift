import SwiftUI
import UIKit
import AVKit
import AVFoundation

/// Hosts AVPlayerLayer + Picture-in-Picture controller with strong reference retention.
struct VideoSurfaceView: UIViewRepresentable {
    let player: AVPlayer
    @Binding var togglePiPTrigger: Bool
    var videoGravity: AVLayerVideoGravity = .resizeAspect

    func makeUIView(context: Context) -> PlayerContainerUIView {
        let view = PlayerContainerUIView(player: player)
        view.playerLayer.videoGravity = videoGravity
        return view
    }

    func updateUIView(_ uiView: PlayerContainerUIView, context: Context) {
        if uiView.playerLayer.player !== player {
            uiView.playerLayer.player = player
        }
        uiView.playerLayer.videoGravity = videoGravity
        if togglePiPTrigger {
            DispatchQueue.main.async {
                uiView.togglePiP()
                togglePiPTrigger = false
            }
        }
    }

    final class PlayerContainerUIView: UIView {
        let playerLayer: AVPlayerLayer
        private var pipController: AVPictureInPictureController?

        init(player: AVPlayer) {
            self.playerLayer = AVPlayerLayer(player: player)
            super.init(frame: .zero)
            backgroundColor = .black
            layer.addSublayer(playerLayer)
            if AVPictureInPictureController.isPictureInPictureSupported() {
                let controller = AVPictureInPictureController(playerLayer: playerLayer)
                controller?.canStartPictureInPictureAutomaticallyFromInline = true
                self.pipController = controller
            }
        }

        required init?(coder: NSCoder) {
            fatalError("init(coder:) has not been implemented")
        }

        override func layoutSubviews() {
            super.layoutSubviews()
            playerLayer.frame = bounds
        }

        func togglePiP() {
            guard let pip = pipController else { return }
            if pip.isPictureInPictureActive {
                pip.stopPictureInPicture()
            } else {
                pip.startPictureInPicture()
            }
        }
    }
}

/// Native AirPlay route picker button.
struct AirPlayButton: UIViewRepresentable {
    var tintColor: UIColor = .white

    func makeUIView(context: Context) -> AVRoutePickerView {
        let picker = AVRoutePickerView()
        picker.activeTintColor = .systemIndigo
        picker.tintColor = tintColor
        picker.prioritizesVideoDevices = true
        return picker
    }

    func updateUIView(_ uiView: AVRoutePickerView, context: Context) {
        uiView.tintColor = tintColor
    }
}
