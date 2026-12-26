import Foundation

enum YouTubeImportSummary {
    case flowBackup
    case subscriptions(added: Int, total: Int)
    case watchHistory(added: Int, seededNeuro: Int)
    case playlist(name: String, count: Int)
    case unknown(String)

    var message: String {
        switch self {
        case .flowBackup:
            return "Flow backup restored successfully."
        case .subscriptions(let added, let total):
            return "Imported \(added) new subscriptions (\(total) total in library)."
        case .watchHistory(let added, let seeded):
            return "Imported \(added) watch history entries and seeded FlowNeuro with \(seeded) videos."
        case .playlist(let name, let count):
            return "Created playlist \"\(name)\" with \(count) videos."
        case .unknown(let reason):
            return reason
        }
    }
}

/// Imports Google Takeout (subscriptions.csv, watch-history.json, playlist CSV),
/// NewPipe subscriptions.json (mirroring `NewPipeSubscriptionCodec.kt`), and Flow backups.
@MainActor
enum YouTubeDataImporter {
    static func importFile(data: Data, fileName: String, store: LocalStore, neuro: FlowNeuroEngine) -> YouTubeImportSummary {
        let lowerName = fileName.lowercased()

        // 1) Try Flow native backup JSON first
        if lowerName.hasSuffix(".json") {
            if store.importBackupJSON(data) {
                return .flowBackup
            }
            if let summary = tryImportNewPipeSubscriptions(data: data, store: store) {
                return summary
            }
            if let summary = tryImportTakeoutWatchHistory(data: data, store: store, neuro: neuro) {
                return summary
            }
            return .unknown("Unrecognized JSON format. Supported: Flow backup, NewPipe subscriptions.json, or Google Takeout watch-history.json.")
        }

        // 2) CSV files (Google Takeout subscriptions.csv or playlist CSV)
        if lowerName.hasSuffix(".csv") || lowerName.hasSuffix(".txt") {
            guard let text = String(data: data, encoding: .utf8) ?? String(data: data, encoding: .utf16) else {
                return .unknown("Could not decode text file.")
            }
            let rows = parseCSV(text)
            guard let headerRow = rows.first, !headerRow.isEmpty else {
                return .unknown("CSV file is empty.")
            }
            let headers = headerRow.map { $0.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() }

            if headers.contains(where: { $0.contains("channel id") || $0.contains("channel url") }) {
                return importTakeoutSubscriptionsCSV(headers: headers, rows: Array(rows.dropFirst()), store: store)
            }
            if headers.contains(where: { $0.contains("video id") }) {
                let rawName = URL(fileURLWithPath: fileName).deletingPathExtension().lastPathComponent
                    .replacingOccurrences(of: "-videos", with: "")
                    .replacingOccurrences(of: "_", with: " ")
                    .trimmingCharacters(in: .whitespacesAndNewlines)
                return importTakeoutPlaylistCSV(
                    name: rawName.isEmpty ? "Imported Playlist" : rawName,
                    headers: headers,
                    rows: Array(rows.dropFirst()),
                    store: store
                )
            }
            return .unknown("Unrecognized CSV columns. Supported: Google Takeout subscriptions.csv or playlist CSV.")
        }

        return .unknown("Unsupported file type. Pick a .json or .csv file.")
    }

    // MARK: - NewPipe Subscriptions JSON

    private struct NewPipeImport: Decodable {
        struct Item: Decodable {
            let service_id: Int?
            let url: String?
            let name: String?
        }
        let subscriptions: [Item]
    }

    private static func tryImportNewPipeSubscriptions(data: Data, store: LocalStore) -> YouTubeImportSummary? {
        guard let decoded = try? JSONDecoder().decode(NewPipeImport.self, from: data) else {
            return nil
        }
        var existingIDs = store.subscribedChannelIDs
        var added = 0
        for item in decoded.subscriptions {
            let serviceID = item.service_id ?? 0
            guard serviceID == 0, let rawURL = item.url else { continue }
            guard let channelID = extractChannelID(from: rawURL), !channelID.isEmpty else { continue }
            if existingIDs.insert(channelID).inserted {
                let name = (item.name ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                store.subscriptions.append(
                    ChannelInfo(
                        id: channelID,
                        name: name.isEmpty ? channelID : name,
                        handle: channelID.hasPrefix("@") ? channelID : "",
                        avatarURL: "",
                        bannerURL: "",
                        subscriberCountText: "",
                        descriptionText: "",
                        isSubscribed: true
                    )
                )
                added += 1
            }
        }
        store.save()
        return .subscriptions(added: added, total: store.subscriptions.count)
    }

    // MARK: - Google Takeout Watch History JSON

    private struct TakeoutWatchEntry: Decodable {
        struct Subtitle: Decodable {
            let name: String?
            let url: String?
        }
        let title: String?
        let titleUrl: String?
        let subtitles: [Subtitle]?
        let time: String?
    }

    private static func tryImportTakeoutWatchHistory(data: Data, store: LocalStore, neuro: FlowNeuroEngine) -> YouTubeImportSummary? {
        guard let entries = try? JSONDecoder().decode([TakeoutWatchEntry].self, from: data),
              entries.contains(where: { $0.titleUrl != nil }) else {
            return nil
        }

        let iso = ISO8601DateFormatter()
        iso.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let isoNoFrac = ISO8601DateFormatter()
        isoNoFrac.formatOptions = [.withInternetDateTime]

        var seenIDs = Set(store.history.map { $0.video.id })
        var newEntries: [HistoryEntry] = []
        var seededNeuro = 0

        for raw in entries {
            guard let urlStr = raw.titleUrl, let videoID = extractVideoID(from: urlStr) else { continue }
            guard seenIDs.insert(videoID).inserted else { continue }

            let cleanedTitle = (raw.title ?? "Video")
                .replacingOccurrences(of: "Watched ", with: "")
                .trimmingCharacters(in: .whitespacesAndNewlines)
            let channelName = raw.subtitles?.first?.name ?? ""
            let channelID = raw.subtitles?.first?.url.flatMap(extractChannelID(from:)) ?? ""
            let watchedDate = raw.time.flatMap { iso.date(from: $0) ?? isoNoFrac.date(from: $0) } ?? Date()
            let isShort = urlStr.lowercased().contains("/shorts/")

            let video = VideoItem(
                id: videoID,
                title: cleanedTitle.isEmpty ? "Video" : cleanedTitle,
                channelName: channelName,
                channelId: channelID,
                isShort: isShort
            )
            newEntries.append(
                HistoryEntry(
                    video: video,
                    lastWatchedAt: watchedDate,
                    positionSeconds: 0,
                    completionRatio: 0.75,
                    watchCount: 1
                )
            )
            if seededNeuro < 120 {
                neuro.recordWatch(video: video, completionRatio: 0.75)
                seededNeuro += 1
            }
            if newEntries.count >= 1500 { break }
        }

        if !newEntries.isEmpty {
            store.history.append(contentsOf: newEntries)
            store.history.sort { $0.lastWatchedAt > $1.lastWatchedAt }
            if store.history.count > 2000 {
                store.history = Array(store.history.prefix(2000))
            }
            store.save()
        }
        return .watchHistory(added: newEntries.count, seededNeuro: seededNeuro)
    }

    // MARK: - Google Takeout Subscriptions CSV

    private static func importTakeoutSubscriptionsCSV(headers: [String], rows: [[String]], store: LocalStore) -> YouTubeImportSummary {
        let idIdx = headers.firstIndex(where: { $0.contains("channel id") })
        let urlIdx = headers.firstIndex(where: { $0.contains("channel url") })
        let titleIdx = headers.firstIndex(where: { $0.contains("channel title") || $0 == "title" })

        var existingIDs = store.subscribedChannelIDs
        var added = 0
        for row in rows {
            var chID = idIdx.flatMap { $0 < row.count ? row[$0] : nil }?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
            if chID.isEmpty, let uIdx = urlIdx, uIdx < row.count {
                chID = extractChannelID(from: row[uIdx]) ?? ""
            }
            guard !chID.isEmpty else { continue }
            if existingIDs.insert(chID).inserted {
                let rawTitle = titleIdx.flatMap { $0 < row.count ? row[$0] : nil }?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
                store.subscriptions.append(
                    ChannelInfo(
                        id: chID,
                        name: rawTitle.isEmpty ? chID : rawTitle,
                        handle: chID.hasPrefix("@") ? chID : "",
                        avatarURL: "",
                        bannerURL: "",
                        subscriberCountText: "",
                        descriptionText: "",
                        isSubscribed: true
                    )
                )
                added += 1
            }
        }
        store.save()
        return .subscriptions(added: added, total: store.subscriptions.count)
    }

    // MARK: - Google Takeout Playlist CSV

    private static func importTakeoutPlaylistCSV(name: String, headers: [String], rows: [[String]], store: LocalStore) -> YouTubeImportSummary {
        guard let vidIdx = headers.firstIndex(where: { $0.contains("video id") }) else {
            return .unknown("Playlist CSV missing Video ID column.")
        }
        var items: [VideoItem] = []
        var seen = Set<String>()
        for row in rows where vidIdx < row.count {
            let vid = row[vidIdx].trimmingCharacters(in: .whitespacesAndNewlines)
            guard vid.count == 11, seen.insert(vid).inserted else { continue }
            items.append(VideoItem(id: vid, title: "YouTube Video (\(vid))"))
        }
        guard !items.isEmpty else {
            return .unknown("No valid video IDs found in playlist CSV.")
        }
        store.playlists.insert(UserPlaylist(name: name, items: items), at: 0)
        store.save()
        return .playlist(name: name, count: items.count)
    }

    // MARK: - URL & RFC-4180 CSV Helpers

    static func extractVideoID(from urlString: String) -> String? {
        guard let url = URL(string: urlString) else { return nil }
        if let comps = URLComponents(url: url, resolvingAgainstBaseURL: false),
           let v = comps.queryItems?.first(where: { $0.name == "v" })?.value,
           v.count == 11 {
            return v
        }
        let pathParts = url.pathComponents.filter { $0 != "/" }
        if let shortIdx = pathParts.firstIndex(of: "shorts"), shortIdx + 1 < pathParts.count {
            let candidate = pathParts[shortIdx + 1]
            if candidate.count == 11 { return candidate }
        }
        if url.host?.contains("youtu.be") == true, let first = pathParts.first, first.count == 11 {
            return first
        }
        return nil
    }

    static func extractChannelID(from urlString: String) -> String? {
        let trimmed = urlString.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.hasPrefix("UC") && trimmed.count == 24 { return trimmed }
        guard let url = URL(string: trimmed.contains("://") ? trimmed : "https://\(trimmed)") else { return nil }
        let parts = url.pathComponents.filter { $0 != "/" }
        if let chIdx = parts.firstIndex(of: "channel"), chIdx + 1 < parts.count {
            return parts[chIdx + 1]
        }
        if let first = parts.first, first.hasPrefix("@") {
            return first
        }
        return nil
    }

    static func parseCSV(_ input: String) -> [[String]] {
        var rows: [[String]] = []
        var row: [String] = []
        var field = ""
        var inQuotes = false
        let chars = Array(input)
        var i = 0

        while i < chars.count {
            let c = chars[i]
            if inQuotes {
                if c == "\"" {
                    if i + 1 < chars.count && chars[i + 1] == "\"" {
                        field.append("\"")
                        i += 1
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(c)
                }
            } else {
                if c == "\"" {
                    inQuotes = true
                } else if c == "," {
                    row.append(field)
                    field = ""
                } else if c == "\n" {
                    row.append(field)
                    if row.contains(where: { !$0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }) {
                        rows.append(row)
                    }
                    row = []
                    field = ""
                } else if c == "\r" {
                    // ignore CR
                } else {
                    field.append(c)
                }
            }
            i += 1
        }
        if !field.isEmpty || !row.isEmpty {
            row.append(field)
            if row.contains(where: { !$0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }) {
                rows.append(row)
            }
        }
        return rows
    }
}
