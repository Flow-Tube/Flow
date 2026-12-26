import Foundation
import SwiftUI
import Combine

@MainActor
final class LocalStore: ObservableObject {
    static let shared = LocalStore()

    @Published var history: [HistoryEntry] = []
    @Published var favorites: [VideoItem] = []
    @Published var subscriptions: [ChannelInfo] = []
    @Published var playlists: [UserPlaylist] = []
    @Published var bookmarkedShorts: [VideoItem] = []
    @Published var downloads: [OfflineDownload] = []
    @Published var recentSearches: [String] = []
    @Published var notifications: [NotificationItem] = []
    @Published var seenUploadIDs: [String: [String]] = [:]
    @Published var settings: AppSettings = AppSettings()

    var unreadNotificationCount: Int {
        notifications.filter { !$0.isRead }.count
    }

    private let fm = FileManager.default
    private var isHydratingChannels = false
    private let encoder: JSONEncoder = {
        let e = JSONEncoder()
        e.dateEncodingStrategy = .iso8601
        return e
    }()
    private let decoder: JSONDecoder = {
        let d = JSONDecoder()
        d.dateDecodingStrategy = .iso8601
        return d
    }()

    private var baseDirectory: URL {
        let dir = fm.urls(for: .applicationSupportDirectory, in: .userDomainMask).first!
            .appendingPathComponent("FlowData", isDirectory: true)
        if !fm.fileExists(atPath: dir.path) {
            try? fm.createDirectory(at: dir, withIntermediateDirectories: true)
        }
        return dir
    }

    var downloadsDirectory: URL {
        let dir = baseDirectory.appendingPathComponent("Downloads", isDirectory: true)
        if !fm.fileExists(atPath: dir.path) {
            try? fm.createDirectory(at: dir, withIntermediateDirectories: true)
        }
        return dir
    }

    private var stateFileURL: URL {
        baseDirectory.appendingPathComponent("store.json")
    }

    private struct Snapshot: Codable {
        var history: [HistoryEntry]
        var favorites: [VideoItem]
        var subscriptions: [ChannelInfo]
        var playlists: [UserPlaylist]
        var bookmarkedShorts: [VideoItem]
        var downloads: [OfflineDownload]
        var recentSearches: [String]
        var notifications: [NotificationItem]?
        var seenUploadIDs: [String: [String]]?
        var settings: AppSettings
    }

    private init() {
        load()
    }

    func load() {
        guard let data = try? Data(contentsOf: stateFileURL),
              let snap = try? decoder.decode(Snapshot.self, from: data) else {
            return
        }
        history = snap.history
        favorites = snap.favorites
        subscriptions = snap.subscriptions
        playlists = snap.playlists
        bookmarkedShorts = snap.bookmarkedShorts
        downloads = snap.downloads.filter {
            fm.fileExists(atPath: downloadsDirectory.appendingPathComponent($0.localFileName).path)
        }
        recentSearches = snap.recentSearches
        notifications = snap.notifications ?? []
        seenUploadIDs = snap.seenUploadIDs ?? [:]
        settings = snap.settings
    }

    func save() {
        let snap = Snapshot(
            history: history,
            favorites: favorites,
            subscriptions: subscriptions,
            playlists: playlists,
            bookmarkedShorts: bookmarkedShorts,
            downloads: downloads,
            recentSearches: recentSearches,
            notifications: notifications,
            seenUploadIDs: seenUploadIDs,
            settings: settings
        )
        guard let data = try? encoder.encode(snap) else { return }
        try? data.write(to: stateFileURL, options: [.atomic])
    }

    func markAllNotificationsRead() {
        for idx in notifications.indices {
            notifications[idx].isRead = true
        }
        save()
    }

    func addNotification(video: VideoItem, channelName: String) {
        guard !notifications.contains(where: { $0.video.id == video.id }) else { return }
        notifications.insert(NotificationItem(video: video, channelName: channelName, receivedAt: Date(), isRead: false), at: 0)
        if notifications.count > 100 {
            notifications = Array(notifications.prefix(100))
        }
        save()
    }

    // MARK: - History & Resume Positions

    func recordHistory(video: VideoItem, positionSeconds: Double, durationSeconds: Double) {
        let ratio = durationSeconds > 0 ? min(1.0, max(0.0, positionSeconds / durationSeconds)) : 0
        if let idx = history.firstIndex(where: { $0.video.id == video.id }) {
            var entry = history.remove(at: idx)
            entry.video = video
            entry.lastWatchedAt = Date()
            entry.positionSeconds = positionSeconds
            entry.completionRatio = max(entry.completionRatio, ratio)
            entry.watchCount += 1
            history.insert(entry, at: 0)
        } else {
            history.insert(
                HistoryEntry(
                    video: video,
                    lastWatchedAt: Date(),
                    positionSeconds: positionSeconds,
                    completionRatio: ratio,
                    watchCount: 1
                ),
                at: 0
            )
        }
        if history.count > 25000 {
            history = Array(history.prefix(25000))
        }
        save()
    }

    func resumePosition(for videoId: String) -> Double {
        guard let entry = history.first(where: { $0.video.id == videoId }) else { return 0 }
        if entry.completionRatio >= 0.92 { return 0 }
        return entry.positionSeconds
    }

    var continueWatching: [HistoryEntry] {
        history.filter { !$0.video.isShort && !$0.video.isMusic && $0.positionSeconds > 15 && $0.completionRatio < 0.88 }
    }

    func clearHistory() {
        history.removeAll()
        save()
    }

    // MARK: - Favorites

    func isFavorite(_ videoId: String) -> Bool {
        favorites.contains(where: { $0.id == videoId })
    }

    func toggleFavorite(_ video: VideoItem) {
        if let idx = favorites.firstIndex(where: { $0.id == video.id }) {
            favorites.remove(at: idx)
        } else {
            favorites.insert(video, at: 0)
        }
        save()
    }

    // MARK: - Bookmarked Shorts

    func isShortBookmarked(_ videoId: String) -> Bool {
        bookmarkedShorts.contains(where: { $0.id == videoId })
    }

    func toggleShortBookmark(_ video: VideoItem) {
        if let idx = bookmarkedShorts.firstIndex(where: { $0.id == video.id }) {
            bookmarkedShorts.remove(at: idx)
        } else {
            bookmarkedShorts.insert(video, at: 0)
        }
        save()
    }

    // MARK: - Subscriptions

    func isSubscribed(_ channelId: String) -> Bool {
        subscriptions.contains(where: { $0.id == channelId })
    }

    func toggleSubscription(_ channel: ChannelInfo) {
        if let idx = subscriptions.firstIndex(where: { $0.id == channel.id }) {
            subscriptions.remove(at: idx)
        } else {
            var copy = channel
            copy.isSubscribed = true
            subscriptions.insert(copy, at: 0)
        }
        save()
    }

    var subscribedChannelIDs: Set<String> {
        Set(subscriptions.map(\.id))
    }

    func resolvedChannelAvatar(channelId: String, current: String) -> String {
        if !current.isEmpty { return current }
        guard !channelId.isEmpty, let match = subscriptions.first(where: { $0.id == channelId }) else {
            return ""
        }
        return match.avatarURL
    }

    func resolvedChannelName(channelId: String, current: String) -> String {
        let trimmed = current.trimmingCharacters(in: .whitespacesAndNewlines)
        if !trimmed.isEmpty && !trimmed.hasPrefix("UC") && trimmed.lowercased() != "unknown" {
            return trimmed
        }
        if !channelId.isEmpty, let match = subscriptions.first(where: { $0.id == channelId }),
           !match.name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            return match.name
        }
        return trimmed
    }

    func updateChannelInfo(_ info: ChannelInfo) {
        updateChannelInfoBatch([info])
    }

    func updateChannelInfoBatch(_ infos: [ChannelInfo]) {
        guard !infos.isEmpty else { return }
        var changed = false
        for info in infos {
            guard !info.id.isEmpty,
                  let idx = subscriptions.firstIndex(where: { $0.id == info.id }) else {
                continue
            }
            var existing = subscriptions[idx]
            let newName = info.name.trimmingCharacters(in: .whitespacesAndNewlines)
            if !newName.isEmpty && !newName.hasPrefix("UC") && existing.name != newName {
                existing.name = newName
                changed = true
            }
            if !info.avatarURL.isEmpty && existing.avatarURL != info.avatarURL {
                existing.avatarURL = info.avatarURL
                changed = true
            }
            if !info.handle.isEmpty && existing.handle != info.handle {
                existing.handle = info.handle
                changed = true
            }
            if !info.subscriberCountText.isEmpty && existing.subscriberCountText != info.subscriberCountText {
                existing.subscriberCountText = info.subscriberCountText
                changed = true
            }
            if !info.descriptionText.isEmpty && existing.descriptionText != info.descriptionText {
                existing.descriptionText = info.descriptionText
                changed = true
            }
            subscriptions[idx] = existing
        }
        if changed {
            save()
        }
    }

    /// Lazily fetches missing profile pictures / real names for imported or subscribed channels
    /// in bounded parallel batches of 6 so we never flood InnerTube.
    func hydrateMissingChannelMetadata(maxCount: Int = 24) async {
        guard !isHydratingChannels else { return }
        let missing = Array(subscriptions.filter { ch in
            ch.avatarURL.isEmpty ||
            ch.name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ||
            ch.name.hasPrefix("UC")
        }.prefix(maxCount))
        guard !missing.isEmpty else { return }

        isHydratingChannels = true
        defer { isHydratingChannels = false }

        let chunkSize = 6
        var offset = 0
        while offset < missing.count && !Task.isCancelled {
            let end = min(missing.count, offset + chunkSize)
            let chunk = Array(missing[offset..<end])
            offset = end

            var fetched: [ChannelInfo] = []
            await withTaskGroup(of: ChannelInfo?.self) { group in
                for ch in chunk {
                    group.addTask {
                        guard !Task.isCancelled else { return nil }
                        let page = try? await InnerTubeService.shared.fetchChannel(channelId: ch.id, fallbackName: ch.name)
                        return page?.info
                    }
                }
                for await info in group {
                    if let info { fetched.append(info) }
                }
            }
            updateChannelInfoBatch(fetched)
        }
    }

    // MARK: - Playlists

    func createPlaylist(name: String, initialVideo: VideoItem? = nil) {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        let items = initialVideo.map { [$0] } ?? []
        playlists.insert(UserPlaylist(name: trimmed, items: items), at: 0)
        save()
    }

    func deletePlaylist(id: String) {
        playlists.removeAll(where: { $0.id == id })
        save()
    }

    func addVideo(_ video: VideoItem, toPlaylist id: String) {
        guard let idx = playlists.firstIndex(where: { $0.id == id }) else { return }
        if !playlists[idx].items.contains(where: { $0.id == video.id }) {
            playlists[idx].items.append(video)
            save()
        }
    }

    func removeVideo(at offsets: IndexSet, fromPlaylist id: String) {
        guard let idx = playlists.firstIndex(where: { $0.id == id }) else { return }
        playlists[idx].items.remove(atOffsets: offsets)
        save()
    }

    func moveVideo(from source: IndexSet, to destination: Int, inPlaylist id: String) {
        guard let idx = playlists.firstIndex(where: { $0.id == id }) else { return }
        playlists[idx].items.move(fromOffsets: source, toOffset: destination)
        save()
    }

    // MARK: - Offline Downloads

    func download(for videoId: String) -> OfflineDownload? {
        downloads.first(where: { $0.video.id == videoId })
    }

    func localURL(for download: OfflineDownload) -> URL {
        downloadsDirectory.appendingPathComponent(download.localFileName)
    }

    func addDownload(_ item: OfflineDownload) {
        downloads.removeAll(where: { $0.video.id == item.video.id })
        downloads.insert(item, at: 0)
        save()
    }

    func removeDownload(videoId: String) {
        if let existing = downloads.first(where: { $0.video.id == videoId }) {
            try? fm.removeItem(at: localURL(for: existing))
        }
        downloads.removeAll(where: { $0.video.id == videoId })
        save()
    }

    // MARK: - Recent Searches

    func addRecentSearch(_ query: String) {
        let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        recentSearches.removeAll { $0.caseInsensitiveCompare(trimmed) == .orderedSame }
        recentSearches.insert(trimmed, at: 0)
        if recentSearches.count > 20 {
            recentSearches = Array(recentSearches.prefix(20))
        }
        save()
    }

    func clearRecentSearches() {
        recentSearches.removeAll()
        save()
    }

    // MARK: - Export / Import Backup

    func exportBackupJSON() -> Data? {
        let bundle = FlowBackupBundle(
            history: history,
            favorites: favorites,
            subscriptions: subscriptions,
            playlists: playlists,
            bookmarkedShorts: bookmarkedShorts,
            settings: settings,
            neuroProfileJSON: FlowNeuroEngine.shared.exportJSONString()
        )
        let enc = JSONEncoder()
        enc.outputFormatting = [.prettyPrinted, .sortedKeys]
        enc.dateEncodingStrategy = .iso8601
        return try? enc.encode(bundle)
    }

    func importBackupJSON(_ data: Data) -> Bool {
        let dec = JSONDecoder()
        dec.dateDecodingStrategy = .iso8601
        guard let bundle = try? dec.decode(FlowBackupBundle.self, from: data) else { return false }
        history = bundle.history
        favorites = bundle.favorites
        subscriptions = bundle.subscriptions
        playlists = bundle.playlists
        bookmarkedShorts = bundle.bookmarkedShorts
        settings = bundle.settings
        if let neuroJSON = bundle.neuroProfileJSON {
            _ = FlowNeuroEngine.shared.importJSONString(neuroJSON)
        }
        save()
        return true
    }

    func wipeAllData() {
        for item in downloads {
            try? fm.removeItem(at: localURL(for: item))
        }
        history.removeAll()
        favorites.removeAll()
        subscriptions.removeAll()
        playlists.removeAll()
        bookmarkedShorts.removeAll()
        downloads.removeAll()
        recentSearches.removeAll()
        FlowNeuroEngine.shared.reset()
        save()
    }
}
