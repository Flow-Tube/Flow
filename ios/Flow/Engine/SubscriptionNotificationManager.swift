import Foundation
import UserNotifications
import BackgroundTasks
import Combine

@MainActor
final class SubscriptionNotificationManager: ObservableObject {
    static let shared = SubscriptionNotificationManager()
    static let backgroundTaskID = "io.github.aedev.flow.ios.refresh"

    @Published var isAuthorized = false
    @Published var isChecking = false
    @Published var lastCheckedAt: Date?

    private init() {
        Task { await refreshAuthorizationStatus() }
    }

    func refreshAuthorizationStatus() async {
        let settings = await UNUserNotificationCenter.current().notificationSettings()
        isAuthorized = settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional
    }

    func requestPermissionAndEnable() async -> Bool {
        do {
            let granted = try await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge])
            isAuthorized = granted
            LocalStore.shared.settings.subscriptionNotificationsEnabled = granted
            LocalStore.shared.save()
            if granted {
                scheduleBackgroundRefresh()
            }
            return granted
        } catch {
            return false
        }
    }

    func registerBackgroundTask() {
        BGTaskScheduler.shared.register(forTaskWithIdentifier: Self.backgroundTaskID, using: nil) { task in
            guard let refreshTask = task as? BGAppRefreshTask else {
                task.setTaskCompleted(success: false)
                return
            }
            self.handleBackgroundRefresh(task: refreshTask)
        }
    }

    func scheduleBackgroundRefresh() {
        guard LocalStore.shared.settings.subscriptionNotificationsEnabled else { return }
        let request = BGAppRefreshTaskRequest(identifier: Self.backgroundTaskID)
        request.earliestBeginDate = Date(timeIntervalSinceNow: 60 * 60) // ~1 hour
        try? BGTaskScheduler.shared.submit(request)
    }

    private func handleBackgroundRefresh(task: BGAppRefreshTask) {
        scheduleBackgroundRefresh()
        let work = Task { @MainActor in
            let count = await self.checkForNewUploads(sendLocalAlerts: true)
            task.setTaskCompleted(success: count >= 0)
        }
        task.expirationHandler = {
            work.cancel()
        }
    }

    @discardableResult
    func checkForNewUploads(sendLocalAlerts: Bool = true) async -> Int {
        let store = LocalStore.shared
        guard !store.subscriptions.isEmpty, !isChecking else { return 0 }
        isChecking = true
        defer {
            isChecking = false
            lastCheckedAt = Date()
        }

        let targets = Array(store.subscriptions.prefix(15))
        var foundCount = 0

        var hydratedInfos: [ChannelInfo] = []

        await withTaskGroup(of: (ChannelInfo, ChannelInfo?, [VideoItem]).self) { group in
            for channel in targets {
                group.addTask {
                    let page = try? await InnerTubeService.shared.fetchChannel(channelId: channel.id, fallbackName: channel.name)
                    return (channel, page?.info, Array((page?.videos ?? []).prefix(3)))
                }
            }

            for await (channel, info, latestVideos) in group {
                if let info { hydratedInfos.append(info) }
                let resolvedName = info?.name.isEmpty == false ? info!.name : channel.name
                guard !latestVideos.isEmpty else { continue }
                let previousSeen = Set(store.seenUploadIDs[channel.id] ?? [])
                let isFirstSeed = previousSeen.isEmpty

                for video in latestVideos {
                    if !previousSeen.contains(video.id) {
                        if !isFirstSeed {
                            store.addNotification(video: video, channelName: resolvedName)
                            foundCount += 1
                            if sendLocalAlerts && store.settings.subscriptionNotificationsEnabled && isAuthorized {
                                await postLocalNotification(video: video, channelName: resolvedName)
                            }
                        } else if store.notifications.count < 12 {
                            // Seed initial inbox gently so the bell isn't blank on first setup.
                            store.addNotification(video: video, channelName: resolvedName)
                        }
                    }
                }

                var updatedSeen = store.seenUploadIDs[channel.id] ?? []
                for video in latestVideos where !updatedSeen.contains(video.id) {
                    updatedSeen.insert(video.id, at: 0)
                }
                if updatedSeen.count > 40 {
                    updatedSeen = Array(updatedSeen.prefix(40))
                }
                store.seenUploadIDs[channel.id] = updatedSeen
            }
        }

        store.updateChannelInfoBatch(hydratedInfos)
        store.save()
        return foundCount
    }

    private func postLocalNotification(video: VideoItem, channelName: String) async {
        let content = UNMutableNotificationContent()
        content.title = channelName.isEmpty ? "New Upload" : channelName
        content.body = video.title
        content.sound = .default
        content.userInfo = ["videoID": video.id]

        let req = UNNotificationRequest(
            identifier: "flow-upload-\(video.id)",
            content: content,
            trigger: UNTimeIntervalNotificationTrigger(timeInterval: 1, repeats: false)
        )
        try? await UNUserNotificationCenter.current().add(req)
    }
}
