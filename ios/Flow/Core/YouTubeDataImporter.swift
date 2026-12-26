import Foundation
import Compression

enum YouTubeImportSummary {
    case flowBackup
    case subscriptions(added: Int, total: Int)
    case watchHistory(added: Int, seededNeuro: Int)
    case searchHistory(added: Int)
    case playlist(name: String, count: Int)
    case takeoutZip(subscriptions: Int, watchHistory: Int, searches: Int, playlists: Int, seededNeuro: Int)
    case unknown(String)

    var message: String {
        switch self {
        case .flowBackup:
            return "Flow backup restored successfully."
        case .subscriptions(let added, let total):
            return "Imported \(added) new subscriptions (\(total) total in library)."
        case .watchHistory(let added, let seeded):
            return "Imported \(added) watch history entries and seeded FlowNeuro with \(seeded) videos."
        case .searchHistory(let added):
            return "Imported \(added) search history queries and seeded FlowNeuro."
        case .playlist(let name, let count):
            return "Created playlist \"\(name)\" with \(count) videos."
        case .takeoutZip(let subs, let history, let searches, let playlists, let seeded):
            var parts: [String] = []
            if subs > 0 { parts.append("\(subs) subscriptions") }
            if history > 0 { parts.append("\(history) watch history") }
            if searches > 0 { parts.append("\(searches) searches") }
            if playlists > 0 { parts.append("\(playlists) playlists") }
            if parts.isEmpty {
                return "Opened Takeout ZIP, but found no matching YouTube subscriptions, history, or playlist files."
            }
            let base = "Imported " + parts.joined(separator: ", ") + "."
            return seeded > 0 ? "\(base) Seeded FlowNeuro with \(seeded) videos." : base
        case .unknown(let reason):
            return reason
        }
    }
}

/// Imports Google Takeout `.zip` archives all-in-one-go, individual Takeout files
/// (`subscriptions.csv`, `watch-history.json`, `search-history.json`, playlist `.csv`),
/// NewPipe `subscriptions.json`, and Flow backups.
@MainActor
enum YouTubeDataImporter {
    static func importFile(data: Data, fileName: String, store: LocalStore, neuro: FlowNeuroEngine) -> YouTubeImportSummary {
        let lowerName = fileName.lowercased()

        // 0) Google Takeout ZIP archive — import everything in one go!
        if lowerName.hasSuffix(".zip") || isZipMagic(data) {
            return importTakeoutZip(data: data, store: store, neuro: neuro)
        }

        // 1) Try Flow native backup JSON, NewPipe subscriptions, Takeout watch/search history
        if lowerName.hasSuffix(".json") {
            if store.importBackupJSON(data) {
                return .flowBackup
            }
            if let summary = tryImportNewPipeSubscriptions(data: data, store: store) {
                return summary
            }
            if lowerName.contains("search"), let summary = tryImportTakeoutSearchHistory(data: data, store: store, neuro: neuro) {
                return summary
            }
            if let summary = tryImportTakeoutWatchHistory(data: data, store: store, neuro: neuro) {
                return summary
            }
            if let summary = tryImportTakeoutSearchHistory(data: data, store: store, neuro: neuro) {
                return summary
            }
            return .unknown("Unrecognized JSON format. Supported: Google Takeout ZIP/JSON, NewPipe subscriptions.json, or Flow backup.")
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
                let rawName = cleanPlaylistFileName(fileName)
                return importTakeoutPlaylistCSV(
                    name: rawName,
                    headers: headers,
                    rows: Array(rows.dropFirst()),
                    store: store
                )
            }
            return .unknown("Unrecognized CSV columns. Supported: Google Takeout subscriptions.csv or playlist CSV.")
        }

        return .unknown("Unsupported file type. Pick a Google Takeout .zip, .json, or .csv file.")
    }

    // MARK: - All-in-One Google Takeout ZIP Importer

    private static func importTakeoutZip(data: Data, store: LocalStore, neuro: FlowNeuroEngine) -> YouTubeImportSummary {
        let entries = ZipArchiveReader.readEntries(from: data)
        guard !entries.isEmpty else {
            return .unknown("Could not read ZIP archive (file may be empty or corrupted).")
        }

        var subsAdded = 0
        var historyAdded = 0
        var searchesAdded = 0
        var playlistsAdded = 0
        var seededNeuro = 0

        for entry in entries {
            let lower = entry.path.lowercased()
            guard !lower.hasSuffix("/") else { continue }

            // Only extract the files we actually import (skips large uploaded videos/assets inside Takeout).
            let isSubsCSV = lower.hasSuffix("subscriptions/subscriptions.csv") || lower.hasSuffix("/subscriptions.csv") || lower == "subscriptions.csv"
            let isWatchJSON = lower.hasSuffix("watch-history.json")
            let isSearchJSON = lower.hasSuffix("search-history.json")
            let isPlaylistCSV = lower.contains("/playlists/") && lower.hasSuffix(".csv")
            let isNewPipeSubs = lower.hasSuffix("subscriptions.json")

            guard isSubsCSV || isWatchJSON || isSearchJSON || isPlaylistCSV || isNewPipeSubs else {
                continue
            }
            guard let fileData = ZipArchiveReader.extract(entry, from: data) else { continue }

            if isSubsCSV, let text = String(data: fileData, encoding: .utf8) ?? String(data: fileData, encoding: .utf16) {
                let rows = parseCSV(text)
                if let headerRow = rows.first {
                    let headers = headerRow.map { $0.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() }
                    if case .subscriptions(let added, _) = importTakeoutSubscriptionsCSV(headers: headers, rows: Array(rows.dropFirst()), store: store) {
                        subsAdded += added
                    }
                }
            } else if isNewPipeSubs {
                if case .subscriptions(let added, _) = tryImportNewPipeSubscriptions(data: fileData, store: store) {
                    subsAdded += added
                }
            } else if isWatchJSON {
                if case .watchHistory(let added, let seeded) = tryImportTakeoutWatchHistory(data: fileData, store: store, neuro: neuro) {
                    historyAdded += added
                    seededNeuro += seeded
                }
            } else if isSearchJSON {
                if case .searchHistory(let added) = tryImportTakeoutSearchHistory(data: fileData, store: store, neuro: neuro) {
                    searchesAdded += added
                }
            } else if isPlaylistCSV, let text = String(data: fileData, encoding: .utf8) ?? String(data: fileData, encoding: .utf16) {
                let rows = parseCSV(text)
                if let headerRow = rows.first {
                    let headers = headerRow.map { $0.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() }
                    let name = cleanPlaylistFileName(entry.path)
                    if case .playlist(_, let count) = importTakeoutPlaylistCSV(name: name, headers: headers, rows: Array(rows.dropFirst()), store: store), count > 0 {
                        playlistsAdded += 1
                    }
                }
            }
        }

        return .takeoutZip(
            subscriptions: subsAdded,
            watchHistory: historyAdded,
            searches: searchesAdded,
            playlists: playlistsAdded,
            seededNeuro: seededNeuro
        )
    }

    private static func cleanPlaylistFileName(_ path: String) -> String {
        let name = URL(fileURLWithPath: path).deletingPathExtension().lastPathComponent
            .replacingOccurrences(of: "-videos", with: "")
            .replacingOccurrences(of: "_", with: " ")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return name.isEmpty ? "Imported Playlist" : name
    }

    private static func isZipMagic(_ data: Data) -> Bool {
        guard data.count >= 4 else { return false }
        let bytes = [UInt8](data.prefix(4))
        return bytes[0] == 0x50 && bytes[1] == 0x4B && (bytes[2] == 0x03 || bytes[2] == 0x05)
    }

    // MARK: - Google Takeout Search History JSON

    private struct TakeoutSearchEntry: Decodable {
        let title: String?
        let titleUrl: String?
        let time: String?
    }

    private static func tryImportTakeoutSearchHistory(data: Data, store: LocalStore, neuro: FlowNeuroEngine) -> YouTubeImportSummary? {
        guard let entries = try? JSONDecoder().decode([TakeoutSearchEntry].self, from: data),
              entries.contains(where: { ($0.title ?? "").lowercased().hasPrefix("searched for ") }) else {
            return nil
        }

        var added = 0
        var seen = Set(store.recentSearches.map { $0.lowercased() })
        var queriesForNeuro: [String] = []
        for raw in entries {
            guard let title = raw.title, title.lowercased().hasPrefix("searched for ") else { continue }
            let query = String(title.dropFirst("Searched for ".count)).trimmingCharacters(in: .whitespacesAndNewlines)
            guard !query.isEmpty else { continue }
            if seen.insert(query.lowercased()).inserted {
                if store.recentSearches.count < 50 {
                    store.recentSearches.append(query)
                }
                queriesForNeuro.append(query)
                added += 1
            }
        }
        if !queriesForNeuro.isEmpty {
            store.save()
            neuro.recordBatchSearches(queriesForNeuro)
        }
        return .searchHistory(added: added)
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
        var neuroBatch: [(video: VideoItem, date: Date)] = []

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
            neuroBatch.append((video: video, date: watchedDate))
        }

        if !newEntries.isEmpty {
            store.history.append(contentsOf: newEntries)
            store.history.sort { $0.lastWatchedAt > $1.lastWatchedAt }
            if store.history.count > 25000 {
                store.history = Array(store.history.prefix(25000))
            }
            store.save()
            // Learn from the ENTIRE imported history in one fast batch write.
            neuro.recordBatchWatches(neuroBatch)
        }
        return .watchHistory(added: newEntries.count, seededNeuro: neuroBatch.count)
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

// MARK: - Minimal Zero-Dependency ZIP Reader (Central Directory + Apple Compression)

private enum ZipArchiveReader {
    struct Entry {
        let path: String
        let compressionMethod: UInt16
        let compressedSize: Int
        let uncompressedSize: Int
        let localHeaderOffset: Int
    }

    static func readEntries(from data: Data) -> [Entry] {
        guard data.count >= 22 else { return [] }
        let bytes = [UInt8](data)

        // Locate End of Central Directory (0x06054b50) within last 65KB
        let minOffset = max(0, bytes.count - 65557)
        var eocdOffset: Int?
        var i = bytes.count - 22
        while i >= minOffset {
            if readUInt32(bytes, at: i) == 0x06054b50 {
                eocdOffset = i
                break
            }
            i -= 1
        }
        guard let eocd = eocdOffset else { return [] }

        let totalEntries = Int(readUInt16(bytes, at: eocd + 10))
        let cdOffset = Int(readUInt32(bytes, at: eocd + 16))
        guard cdOffset >= 0 && cdOffset < bytes.count else { return [] }

        var entries: [Entry] = []
        var pos = cdOffset
        for _ in 0..<totalEntries {
            guard pos + 46 <= bytes.count, readUInt32(bytes, at: pos) == 0x02014b50 else { break }
            let method = readUInt16(bytes, at: pos + 10)
            let compSize = Int(readUInt32(bytes, at: pos + 20))
            let uncompSize = Int(readUInt32(bytes, at: pos + 24))
            let nameLen = Int(readUInt16(bytes, at: pos + 28))
            let extraLen = Int(readUInt16(bytes, at: pos + 30))
            let commentLen = Int(readUInt16(bytes, at: pos + 32))
            let localOffset = Int(readUInt32(bytes, at: pos + 42))

            let nameStart = pos + 46
            let nameEnd = nameStart + nameLen
            guard nameEnd <= bytes.count else { break }
            let path = String(bytes: bytes[nameStart..<nameEnd], encoding: .utf8) ?? ""

            entries.append(
                Entry(
                    path: path,
                    compressionMethod: method,
                    compressedSize: compSize,
                    uncompressedSize: uncompSize,
                    localHeaderOffset: localOffset
                )
            )
            pos = nameEnd + extraLen + commentLen
        }
        return entries
    }

    static func extract(_ entry: Entry, from data: Data) -> Data? {
        let base = entry.localHeaderOffset
        guard base >= 0 && base + 30 <= data.count else { return nil }
        let headerBytes = [UInt8](data.subdata(in: base..<(base + 30)))
        guard readUInt32(headerBytes, at: 0) == 0x04034b50 else { return nil }

        let localNameLen = Int(readUInt16(headerBytes, at: 26))
        let localExtraLen = Int(readUInt16(headerBytes, at: 28))
        let payloadStart = base + 30 + localNameLen + localExtraLen
        let payloadEnd = payloadStart + entry.compressedSize
        guard payloadStart >= 0 && payloadEnd <= data.count else { return nil }

        let payload = data.subdata(in: payloadStart..<payloadEnd)
        if entry.compressionMethod == 0 {
            return payload
        }
        if entry.compressionMethod == 8 {
            return inflateRawDeflate(payload, expectedSize: max(entry.uncompressedSize, payload.count * 4))
        }
        return nil
    }

    private static func inflateRawDeflate(_ compressed: Data, expectedSize: Int) -> Data? {
        let capacity = max(64, expectedSize + 1024)
        let dest = UnsafeMutablePointer<UInt8>.allocate(capacity: capacity)
        defer { dest.deallocate() }

        let decodedSize = compressed.withUnsafeBytes { rawPtr -> Int in
            guard let src = rawPtr.bindMemory(to: UInt8.self).baseAddress else { return 0 }
            return compression_decode_buffer(dest, capacity, src, compressed.count, nil, COMPRESSION_ZLIB)
        }
        guard decodedSize > 0 else { return nil }
        return Data(bytes: dest, count: decodedSize)
    }

    private static func readUInt16(_ bytes: [UInt8], at offset: Int) -> UInt16 {
        UInt16(bytes[offset]) | (UInt16(bytes[offset + 1]) << 8)
    }

    private static func readUInt32(_ bytes: [UInt8], at offset: Int) -> UInt32 {
        UInt32(bytes[offset])
            | (UInt32(bytes[offset + 1]) << 8)
            | (UInt32(bytes[offset + 2]) << 16)
            | (UInt32(bytes[offset + 3]) << 24)
    }
}
