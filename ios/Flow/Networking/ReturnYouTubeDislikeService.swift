import Foundation

/// Return YouTube Dislike lookup mirrored from Flow's `InnerTube.returnYouTubeDislike`.
actor ReturnYouTubeDislikeService {
    static let shared = ReturnYouTubeDislikeService()

    private let session: URLSession = {
        let cfg = URLSessionConfiguration.default
        cfg.timeoutIntervalForRequest = 6
        return URLSession(configuration: cfg)
    }()

    private struct ResponsePayload: Decodable {
        let id: String?
        let likes: Int64?
        let dislikes: Int64?
        let viewCount: Int64?
        let rating: Double?
    }

    func fetchVotes(videoId: String) async -> VoteCounts? {
        guard let url = URL(string: "https://returnyoutubedislikeapi.com/Votes?videoId=\(videoId)") else {
            return nil
        }
        do {
            let (data, response) = try await session.data(from: url)
            guard let http = response as? HTTPURLResponse, http.statusCode == 200 else {
                return nil
            }
            let payload = try JSONDecoder().decode(ResponsePayload.self, from: data)
            return VoteCounts(
                videoId: videoId,
                likes: payload.likes ?? 0,
                dislikes: payload.dislikes ?? 0,
                viewCount: payload.viewCount ?? 0,
                rating: payload.rating ?? 0
            )
        } catch {
            return nil
        }
    }
}
