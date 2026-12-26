import SwiftUI
import UIKit
import AVKit
import AVFoundation

/// Hosts AVPlayerLayer + Picture-in-Picture controller with strong reference retention,
/// optional automatic PiP on app exit, and clean UI restoration when returning from PiP.
struct VideoSurfaceView: UIViewRepresentable {
    let player: AVPlayer
    @Binding var togglePiPTrigger: Bool
    var videoGravity: AVLayerVideoGravity = .resizeAspect
    var autoPiPEnabled: Bool = false
    var onRestoreFromPiP: (() -> Void)? = nil

    func makeUIView(context: Context) -> PlayerContainerUIView {
        let view = PlayerContainerUIView(player: player, autoPiPEnabled: autoPiPEnabled)
        view.playerLayer.videoGravity = videoGravity
        view.onRestoreFromPiP = onRestoreFromPiP
        return view
    }

    func updateUIView(_ uiView: PlayerContainerUIView, context: Context) {
        if uiView.playerLayer.player !== player {
            uiView.playerLayer.player = player
        }
        uiView.playerLayer.videoGravity = videoGravity
        uiView.setAutoPiPEnabled(autoPiPEnabled)
        uiView.onRestoreFromPiP = onRestoreFromPiP
        if togglePiPTrigger {
            DispatchQueue.main.async {
                uiView.togglePiP()
                togglePiPTrigger = false
            }
        }
    }

    final class PlayerContainerUIView: UIView, AVPictureInPictureControllerDelegate {
        let playerLayer: AVPlayerLayer
        private var pipController: AVPictureInPictureController?
        var onRestoreFromPiP: (() -> Void)?

        init(player: AVPlayer, autoPiPEnabled: Bool) {
            self.playerLayer = AVPlayerLayer(player: player)
            super.init(frame: .zero)
            backgroundColor = .black
            layer.addSublayer(playerLayer)
            if AVPictureInPictureController.isPictureInPictureSupported() {
                let controller = AVPictureInPictureController(playerLayer: playerLayer)
                controller?.delegate = self
                controller?.requiresLinearPlayback = false
                controller?.canStartPictureInPictureAutomaticallyFromInline = autoPiPEnabled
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

        func setAutoPiPEnabled(_ enabled: Bool) {
            guard let pip = pipController else { return }
            if pip.canStartPictureInPictureAutomaticallyFromInline != enabled {
                pip.canStartPictureInPictureAutomaticallyFromInline = enabled
            }
        }

        func togglePiP() {
            guard let pip = pipController else { return }
            if pip.isPictureInPictureActive {
                pip.stopPictureInPicture()
            } else if pip.isPictureInPicturePossible {
                pip.startPictureInPicture()
            }
        }

        // MARK: - AVPictureInPictureControllerDelegate

        func pictureInPictureController(
            _ pictureInPictureController: AVPictureInPictureController,
            restoreUserInterfaceForPictureInPictureStopWithCompletionHandler completionHandler: @escaping (Bool) -> Void
        ) {
            DispatchQueue.main.async { [weak self] in
                self?.onRestoreFromPiP?()
                completionHandler(true)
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
