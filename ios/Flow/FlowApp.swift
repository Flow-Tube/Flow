import SwiftUI
import AVFoundation

@main
struct FlowApp: App {
    @StateObject private var store = LocalStore.shared
    @StateObject private var player = FlowPlayerManager.shared
    @StateObject private var neuro = FlowNeuroEngine.shared
    @StateObject private var downloads = DownloadManager.shared
    @StateObject private var notifier = SubscriptionNotificationManager.shared

    init() {
        configureAudioSession()
        SubscriptionNotificationManager.shared.registerBackgroundTask()
    }

    var body: some Scene {
        WindowGroup {
            let palette = FlowPalette.forTheme(store.settings.theme)
            RootTabView()
                .environmentObject(store)
                .environmentObject(player)
                .environmentObject(neuro)
                .environmentObject(downloads)
                .environmentObject(notifier)
                .tint(palette.accent)
                .preferredColorScheme(palette.colorScheme)
                .task {
                    await InnerTubeService.shared.updateLocale(
                        gl: store.settings.regionCode,
                        hl: store.settings.languageCode
                    )
                    if store.settings.subscriptionNotificationsEnabled {
                        notifier.scheduleBackgroundRefresh()
                        await notifier.checkForNewUploads(sendLocalAlerts: true)
                    }
                }
        }
    }

    private func configureAudioSession() {
        do {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.playback, mode: .moviePlayback, options: [])
            try session.setActive(true)
        } catch {
            // Audio session failure is non-fatal at launch; playback retries if needed.
        }
    }
}
