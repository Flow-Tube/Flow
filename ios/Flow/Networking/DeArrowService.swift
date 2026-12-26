import Foundation

/// DeArrow community titles & anti-clickbait thumbnails (mirrors Flow's `DeArrowRepository.kt`).
actor DeArrowService {
    static let shared = DeArrowService()

    private let brandingBase = "https://sponsor.ajay.app/api/branding"
    private let thumbBase = "https://dearrow-thumb.ajay.app/api/v1/getThumbnail"
    private let ttl: TimeInterval = 3600
    private let maxEntries = 1000

    private struct CacheEntry {
        let branding: DeArrowBranding?
        let storedAt: Date
    }

    private struct ResponsePayload: Decodable {
        struct TitleEntry: Decodable {
            let title: String?
            let original: Bool?
            let votes: Int?
            let locked: Bool?
        }
        struct ThumbEntry: Decodable {
            let timestamp: Double?
            let original: Bool?
            let votes: Int?
            let locked: Bool?
        }
        let titles: [TitleEntry]?
        let thumbnails: [ThumbEntry]?
    }

    private var cache: [String: CacheEntry] = [:]
    private let session: URLSession = {
        let cfg = URLSessionConfiguration.default
        cfg.timeoutIntervalForRequest = 6
        return URLSession(configuration: cfg)
    }()

    func cachedBranding(for videoId: String) -> DeArrowBranding? {
        guard let entry = cache[videoId], Date().timeIntervalSince(entry.storedAt) < ttl else {
            return nil
        }
        return entry.branding
    }

    func fetchBranding(for videoId: String) async -> DeArrowBranding? {
        if let entry = cache[videoId], Date().timeIntervalSince(entry.storedAt) < ttl {
            return entry.branding
        }
        guard var comps = URLComponents(string: brandingBase) else { return nil }
        comps.queryItems = [URLQueryItem(name: "videoID", value: videoId)]
        guard let url = comps.url else { return nil }

        do {
            let (data, response) = try await session.data(from: url)
            guard let http = response as? HTTPURLResponse,
                  http.statusCode == 200 || http.statusCode == 404 else {
                return nil
            }
            if http.statusCode == 404 {
                store(videoId: videoId, branding: nil)
                return nil
            }
            let payload = try JSONDecoder().decode(ResponsePayload.self, from: data)
            let bestTitle = payload.titles?
                .filter { ($0.original ?? false) == false && !($0.title ?? "").isEmpty && (($0.votes ?? 0) >= 0 || ($0.locked ?? false)) }
                .sorted { ($0.locked ?? false ? 10000 : $0.votes ?? 0) > ($1.locked ?? false ? 10000 : $1.votes ?? 0) }
                .first?.title?
                .replacingOccurrences(of: ">", with: "")

            let bestThumb = payload.thumbnails?
                .filter { ($0.original ?? false) == false && $0.timestamp != nil && (($0.votes ?? 0) >= 0 || ($0.locked ?? false)) }
                .sorted { ($0.locked ?? false ? 10000 : $0.votes ?? 0) > ($1.locked ?? false ? 10000 : $1.votes ?? 0) }
                .first?.timestamp

            let thumbURL = bestThumb.map { "\(thumbBase)?videoID=\(videoId)&time=\($0)" }
            let branding = (bestTitle != nil || thumbURL != nil)
                ? DeArrowBranding(title: bestTitle, thumbnailTimestamp: bestThumb, thumbnailURL: thumbURL)
                : nil
            store(videoId: videoId, branding: branding)
            return branding
        } catch {
            return nil
        }
    }

    private func store(videoId: String, branding: DeArrowBranding?) {
        if cache.count >= maxEntries, let oldest = cache.min(by: { $0.value.storedAt < $1.value.storedAt })?.key {
            cache.removeValue(forKey: oldest)
        }
        cache[videoId] = CacheEntry(branding: branding, storedAt: Date())
    }
}
