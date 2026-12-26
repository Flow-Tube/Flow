import Foundation

/// Synchronized lyrics client mirroring Flow's `LrcLibLyricsProvider.kt`.
actor LyricsService {
    static let shared = LyricsService()

    private let maxDurationGapSeconds: Double = 10
    private let session: URLSession = {
        let cfg = URLSessionConfiguration.default
        cfg.timeoutIntervalForRequest = 6
        return URLSession(configuration: cfg)
    }()

    private struct LrcLibResult: Decodable {
        let trackName: String?
        let artistName: String?
        let plainLyrics: String?
        let syncedLyrics: String?
        let duration: Double?
    }

    func fetchLyrics(title: String, artist: String, durationSeconds: Int) async -> LyricsResult? {
        let cleanedArtist = cleanArtist(artist)
        let cleanedTitle = cleanTitle(title)

        if let exact = await fetchExact(title: cleanedTitle, artist: cleanedArtist, duration: durationSeconds),
           let parsed = parseResult(exact) {
            return parsed
        }
        if let searched = await searchBest(title: cleanedTitle, artist: cleanedArtist, duration: durationSeconds),
           let parsed = parseResult(searched) {
            return parsed
        }
        return nil
    }

    private func fetchExact(title: String, artist: String, duration: Int) async -> LrcLibResult? {
        guard !artist.isEmpty,
              var comps = URLComponents(string: "https://lrclib.net/api/get") else {
            return nil
        }
        var items = [
            URLQueryItem(name: "artist_name", value: artist),
            URLQueryItem(name: "track_name", value: title)
        ]
        if duration > 0 {
            items.append(URLQueryItem(name: "duration", value: "\(duration)"))
        }
        comps.queryItems = items
        guard let url = comps.url,
              let (data, resp) = try? await session.data(from: url),
              let http = resp as? HTTPURLResponse, http.statusCode == 200 else {
            return nil
        }
        return try? JSONDecoder().decode(LrcLibResult.self, from: data)
    }

    private func searchBest(title: String, artist: String, duration: Int) async -> LrcLibResult? {
        let q = artist.isEmpty ? title : "\(artist) \(title)"
        guard var comps = URLComponents(string: "https://lrclib.net/api/search") else { return nil }
        comps.queryItems = [URLQueryItem(name: "q", value: q)]
        guard let url = comps.url,
              let (data, resp) = try? await session.data(from: url),
              let http = resp as? HTTPURLResponse, http.statusCode == 200,
              let list = try? JSONDecoder().decode([LrcLibResult].self, from: data),
              !list.isEmpty else {
            return nil
        }
        let targetTitle = title.lowercased()
        let filtered = list.filter { item in
            let matchesDuration: Bool
            if duration > 0, let d = item.duration {
                matchesDuration = abs(d - Double(duration)) <= maxDurationGapSeconds
            } else {
                matchesDuration = true
            }
            let nameMatch = (item.trackName ?? "").lowercased().contains(targetTitle)
                || targetTitle.contains((item.trackName ?? "").lowercased())
            return matchesDuration && nameMatch
        }
        return filtered.first(where: { !($0.syncedLyrics ?? "").isEmpty })
            ?? filtered.first
            ?? list.first(where: { !($0.syncedLyrics ?? "").isEmpty })
            ?? list.first
    }

    private func parseResult(_ res: LrcLibResult) -> LyricsResult? {
        if let synced = res.syncedLyrics, !synced.isEmpty {
            let lines = FlowFormat.parseLRC(synced)
            if !lines.isEmpty {
                return LyricsResult(source: "LRCLIB", lines: lines, isSynced: true)
            }
        }
        if let plain = res.plainLyrics, !plain.isEmpty {
            let lines = plain.components(separatedBy: .newlines)
                .filter { !$0.trimmingCharacters(in: .whitespaces).isEmpty }
                .enumerated()
                .map { LyricLine(timeSeconds: Double($0.offset), text: $0.element) }
            return LyricsResult(source: "LRCLIB", lines: lines, isSynced: false)
        }
        return nil
    }

    private func cleanArtist(_ raw: String) -> String {
        raw
            .replacingOccurrences(of: " - Topic", with: "")
            .replacingOccurrences(of: "VEVO", with: "")
            .components(separatedBy: CharacterSet(charactersIn: "•·,|"))
            .first?
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? raw
    }

    private func cleanTitle(_ raw: String) -> String {
        var result = raw
        let suffixes = [
            "(Official Music Video)", "(Official Video)", "(Official Audio)",
            "(Lyric Video)", "(Lyrics)", "[Official Video]", "[Official Audio]",
            "(Official HD Video)", "(4K)", "(Visualizer)"
        ]
        for s in suffixes {
            result = result.replacingOccurrences(of: s, with: "", options: .caseInsensitive)
        }
        return result.trimmingCharacters(in: .whitespacesAndNewlines)
    }
}
