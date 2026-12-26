import Foundation
import CryptoKit

/// Privacy-preserving SponsorBlock client mirroring Flow's `SponsorBlockRepository.kt`:
/// sends only the first 4 hex chars of the video ID's SHA-256 hash.
actor SponsorBlockService {
    static let shared = SponsorBlockService()

    private let baseURL = "https://sponsor.ajay.app/api/skipSegments"
    private let session: URLSession = {
        let cfg = URLSessionConfiguration.default
        cfg.timeoutIntervalForRequest = 8
        return URLSession(configuration: cfg)
    }()

    private struct HashedVideoPayload: Decodable {
        let videoID: String
        let segments: [HashedSegment]
    }

    private struct HashedSegment: Decodable {
        let category: String
        let segment: [Double]
        let UUID: String?
        let actionType: String?
    }

    func fetchSegments(videoId: String) async -> [SponsorBlockSegment] {
        let prefix = hashPrefix(for: videoId)
        let categories = SponsorBlockCategory.allCases.map(\.rawValue)
        let actionTypes = ["skip", "mute", "full", "poi"]

        guard let catJSON = jsonArrayString(categories),
              let actionJSON = jsonArrayString(actionTypes),
              var comps = URLComponents(string: "\(baseURL)/\(prefix)") else {
            return []
        }
        comps.queryItems = [
            URLQueryItem(name: "categories", value: catJSON),
            URLQueryItem(name: "actionTypes", value: actionJSON)
        ]
        guard let url = comps.url else { return [] }

        do {
            let (data, response) = try await session.data(from: url)
            guard let http = response as? HTTPURLResponse, http.statusCode == 200 else {
                return []
            }
            let videos = try JSONDecoder().decode([HashedVideoPayload].self, from: data)
            guard let match = videos.first(where: { $0.videoID == videoId }) else { return [] }
            return match.segments.compactMap { seg in
                guard seg.segment.count >= 2 else { return nil }
                return SponsorBlockSegment(
                    category: seg.category,
                    startSeconds: seg.segment[0],
                    endSeconds: seg.segment[1],
                    uuid: seg.UUID ?? "",
                    actionType: seg.actionType ?? "skip"
                )
            }.sorted { $0.startSeconds < $1.startSeconds }
        } catch {
            return []
        }
    }

    private func hashPrefix(for videoId: String) -> String {
        let digest = SHA256.hash(data: Data(videoId.utf8))
        let hex = digest.map { String(format: "%02x", $0) }.joined()
        return String(hex.prefix(4))
    }

    private func jsonArrayString(_ items: [String]) -> String? {
        guard let data = try? JSONSerialization.data(withJSONObject: items) else { return nil }
        return String(data: data, encoding: .utf8)
    }
}
