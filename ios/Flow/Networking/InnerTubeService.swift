import Foundation

/// Native Swift InnerTube client ported from Flow's `InnerTube.kt` & `InnerTubeVideoStreamExtractor.kt`.
actor InnerTubeService {
    static let shared = InnerTubeService()

    private let session: URLSession
    private let streamSession: URLSession
    private var visitorData: String?
    private var localeGL: String = Locale.current.region?.identifier ?? "US"
    private var localeHL: String = Locale.current.language.languageCode?.identifier ?? "en"

    private init() {
        let fastConfig = URLSessionConfiguration.default
        fastConfig.timeoutIntervalForRequest = 8
        fastConfig.timeoutIntervalForResource = 16
        fastConfig.httpMaximumConnectionsPerHost = 10
        self.session = URLSession(configuration: fastConfig)

        let streamConfig = URLSessionConfiguration.default
        streamConfig.timeoutIntervalForRequest = 18
        streamConfig.timeoutIntervalForResource = 35
        streamConfig.httpMaximumConnectionsPerHost = 6
        self.streamSession = URLSession(configuration: streamConfig)
    }

    func updateLocale(gl: String, hl: String) {
        let cleanGL = gl.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        if cleanGL.count == 2 {
            self.localeGL = cleanGL
        }
        let cleanHL = hl.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if !cleanHL.isEmpty {
            self.localeHL = cleanHL
        }
    }

    // MARK: - Visitor Data Minting (mirrors VisitorDataMint.kt)

    func ensureVisitorData() async -> String? {
        if let existing = visitorData, existing.hasPrefix("Cg") {
            return existing
        }
        if let minted = await mintFromVisitorIdEndpoint() {
            visitorData = minted
            return minted
        }
        if let sw = await mintFromSwJsData() {
            visitorData = sw
            return sw
        }
        return nil
    }

    private func mintFromVisitorIdEndpoint() async -> String? {
        guard let url = URL(string: "\(YouTubeClientConfig.apiYouTube)visitor_id?prettyPrint=false") else {
            return nil
        }
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.setValue(YouTubeClientConfig.web.userAgent, forHTTPHeaderField: "User-Agent")
        request.setValue(YouTubeClientConfig.web.clientId, forHTTPHeaderField: "X-YouTube-Client-Name")
        request.setValue(YouTubeClientConfig.web.clientVersion, forHTTPHeaderField: "X-YouTube-Client-Version")
        let body: [String: Any] = ["context": YouTubeClientConfig.web.contextDictionary(gl: localeGL, hl: localeHL, visitorData: nil)]
        request.httpBody = try? JSONSerialization.data(withJSONObject: body)
        guard let (data, resp) = try? await session.data(for: request),
              let http = resp as? HTTPURLResponse,
              (200...299).contains(http.statusCode),
              let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let vd = InnerTubeParsers.firstString(in: json, path: ["responseContext", "visitorData"]),
              vd.hasPrefix("Cg") else {
            return nil
        }
        return vd
    }

    private func mintFromSwJsData() async -> String? {
        guard let url = URL(string: "https://music.youtube.com/sw.js_data") else { return nil }
        var request = URLRequest(url: url)
        request.setValue(YouTubeClientConfig.web.userAgent, forHTTPHeaderField: "User-Agent")
        guard let (data, _) = try? await session.data(for: request),
              let text = String(data: data, encoding: .utf8) else { return nil }
        let pattern = #"(Cg[ts][A-Za-z0-9%_\-]+)"#
        guard let regex = try? NSRegularExpression(pattern: pattern),
              let match = regex.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)),
              let range = Range(match.range(at: 1), in: text) else {
            return nil
        }
        return String(text[range])
    }

    // MARK: - Core POST

    private func postJSON(
        urlString: String,
        client: YouTubeClientConfig,
        origin: String,
        body: [String: Any],
        useStreamSession: Bool = false
    ) async throws -> [String: Any] {
        guard let url = URL(string: "\(urlString)?prettyPrint=false") else {
            throw URLError(.badURL)
        }
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        request.setValue("1", forHTTPHeaderField: "X-Goog-Api-Format-Version")
        request.setValue(client.clientId, forHTTPHeaderField: "X-YouTube-Client-Name")
        request.setValue(client.clientVersion, forHTTPHeaderField: "X-YouTube-Client-Version")
        request.setValue(origin, forHTTPHeaderField: "X-Origin")
        request.setValue("\(origin)/", forHTTPHeaderField: "Referer")
        request.setValue(client.userAgent, forHTTPHeaderField: "User-Agent")
        request.setValue("\(localeHL),\(localeHL)-\(localeGL);q=0.9,en;q=0.8", forHTTPHeaderField: "Accept-Language")
        if let vd = visitorData, !vd.isEmpty {
            request.setValue(vd, forHTTPHeaderField: "X-Goog-Visitor-Id")
        }
        request.httpBody = try JSONSerialization.data(withJSONObject: body)

        let activeSession = useStreamSession ? streamSession : session
        let (data, response) = try await activeSession.data(for: request)
        guard let http = response as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
            let code = (response as? HTTPURLResponse)?.statusCode ?? -1
            throw NSError(domain: "InnerTube", code: code, userInfo: [NSLocalizedDescriptionKey: "HTTP \(code)"])
        }
        guard let json = try JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            throw NSError(domain: "InnerTube", code: -2, userInfo: [NSLocalizedDescriptionKey: "Invalid JSON response"])
        }
        if let newVD = InnerTubeParsers.firstString(in: json, path: ["responseContext", "visitorData"]),
           newVD.hasPrefix("Cg") {
            visitorData = newVD
        }
        return json
    }

    // MARK: - Home / Discovery / Music

    func fetchHomeFeed(topicQuery: String? = nil) async throws -> [VideoItem] {
        let page = try await fetchHomeFeedPage(topicQuery: topicQuery, continuation: nil)
        return page.videos
    }

    func fetchHomeFeedPage(topicQuery: String? = nil, continuation: String? = nil) async throws -> (videos: [VideoItem], continuation: String?) {
        let _ = await ensureVisitorData()
        if let continuation, !continuation.isEmpty {
            let body: [String: Any] = [
                "context": YouTubeClientConfig.web.contextDictionary(gl: localeGL, hl: localeHL, visitorData: visitorData),
                "continuation": continuation
            ]
            let json = try await postJSON(
                urlString: "\(YouTubeClientConfig.apiYouTube)browse",
                client: .web,
                origin: YouTubeClientConfig.originYouTube,
                body: body
            )
            return (
                InnerTubeParsers.parseVideos(from: json),
                InnerTubeParsers.parseFeedContinuationToken(from: json)
            )
        }

        if let topicQuery, !topicQuery.trimmingCharacters(in: .whitespaces).isEmpty {
            let page = try await fetchSearchPage(query: topicQuery, filter: .videos, continuation: nil)
            return (page.bundle.videos, page.continuation)
        }

        // Try FEwhat_to_watch browse first; run fallback searches concurrently if empty.
        let body: [String: Any] = [
            "context": YouTubeClientConfig.web.contextDictionary(gl: localeGL, hl: localeHL, visitorData: visitorData),
            "browseId": "FEwhat_to_watch"
        ]
        if let json = try? await postJSON(
            urlString: "\(YouTubeClientConfig.apiYouTube)browse",
            client: .web,
            origin: YouTubeClientConfig.originYouTube,
            body: body
        ) {
            let videos = InnerTubeParsers.parseVideos(from: json)
            if videos.count >= 6 {
                return (videos, InnerTubeParsers.parseFeedContinuationToken(from: json))
            }
        }

        let queries = ["trending", "popular tech science", "new music official"]
        var merged: [VideoItem] = []
        var seen = Set<String>()
        var firstToken: String?

        await withTaskGroup(of: (Int, [VideoItem], String?).self) { group in
            for (idx, q) in queries.enumerated() {
                group.addTask {
                    guard let res = try? await self.fetchSearchPage(query: q, filter: .videos, continuation: nil) else {
                        return (idx, [], nil)
                    }
                    return (idx, res.bundle.videos, res.continuation)
                }
            }
            var batches: [(Int, [VideoItem], String?)] = []
            for await item in group {
                batches.append(item)
            }
            for item in batches.sorted(by: { $0.0 < $1.0 }) {
                if firstToken == nil { firstToken = item.2 }
                for v in item.1 where seen.insert(v.id).inserted {
                    merged.append(v)
                }
            }
        }
        return (merged, firstToken)
    }

    func fetchMusicHome() async throws -> [(title: String, items: [VideoItem])] {
        let _ = await ensureVisitorData()
        let queries: [(String, String)] = [
            ("Quick Picks", "top hits music 2026"),
            ("Trending Songs", "trending songs official audio"),
            ("Chill & Focus", "lofi chill beats study music"),
            ("New Releases", "new album release 2026 music")
        ]
        var shelves: [(String, [VideoItem])] = []
        await withTaskGroup(of: (Int, String, [VideoItem]).self) { group in
            for (idx, pair) in queries.enumerated() {
                group.addTask {
                    let bundle = try? await self.search(query: pair.1, filter: .music)
                    let items = bundle?.videos.prefix(15).map { $0 } ?? []
                    return (idx, pair.0, items)
                }
            }
            var raw: [(Int, String, [VideoItem])] = []
            for await item in group where !item.2.isEmpty {
                raw.append(item)
            }
            shelves = raw.sorted { $0.0 < $1.0 }.map { ($0.1, $0.2) }
        }
        return shelves
    }

    private static let shortsQueryPool: [String] = [
        "trending shorts",
        "#shorts viral",
        "#shorts comedy",
        "#shorts technology",
        "#shorts science",
        "#shorts gaming",
        "#shorts music",
        "#shorts cooking",
        "#shorts sports",
        "#shorts travel",
        "#shorts movies",
        "#shorts facts",
        "#shorts diy",
        "#shorts design",
        "#shorts history"
    ]

    func fetchShortsFeed(query: String = "trending shorts", rotatePool: Bool = false) async throws -> [VideoItem] {
        let _ = await ensureVisitorData()
        let gl = localeGL
        let hl = localeHL
        let vd = visitorData

        var queries: [String] = [query]
        let others = Self.shortsQueryPool.filter { $0.caseInsensitiveCompare(query) != .orderedSame }
        if rotatePool {
            queries.append(contentsOf: others.shuffled().prefix(2))
        } else {
            queries.append(contentsOf: others.shuffled().prefix(2))
        }

        var collected: [VideoItem] = []
        var seen = Set<String>()

        await withTaskGroup(of: [VideoItem].self) { group in
            for q in queries {
                group.addTask {
                    let body: [String: Any] = [
                        "context": YouTubeClientConfig.web.contextDictionary(gl: gl, hl: hl, visitorData: vd),
                        "query": q,
                        "params": "EgIYAQ=="
                    ]
                    guard let json = try? await self.postJSON(
                        urlString: "\(YouTubeClientConfig.apiYouTube)search",
                        client: .web,
                        origin: YouTubeClientConfig.originYouTube,
                        body: body
                    ) else { return [] }

                    var batch = InnerTubeParsers.parseShorts(from: json)
                    if batch.isEmpty {
                        batch = InnerTubeParsers.parseVideos(from: json)
                            .filter { $0.durationSeconds == 0 || $0.durationSeconds <= 90 }
                            .map {
                                var v = $0
                                v.isShort = true
                                return v
                            }
                    }
                    return batch
                }
            }
            for await batch in group {
                for item in batch where item.id.count == 11 && seen.insert(item.id).inserted {
                    collected.append(item)
                }
            }
        }

        // Fallback without params if YouTube returns an empty Shorts shelf for the filtered query.
        if collected.isEmpty {
            let fallbackQueries = ["\(query) shorts", others.randomElement() ?? "#shorts"]
            await withTaskGroup(of: [VideoItem].self) { group in
                for q in fallbackQueries {
                    group.addTask {
                        guard let res = try? await self.fetchSearchPage(query: q, filter: .videos, continuation: nil) else {
                            return []
                        }
                        return res.bundle.videos.filter { $0.isShort || $0.durationSeconds == 0 || $0.durationSeconds <= 75 }
                            .map {
                                var v = $0
                                v.isShort = true
                                return v
                            }
                    }
                }
                for await batch in group {
                    for item in batch where item.id.count == 11 && seen.insert(item.id).inserted {
                        collected.append(item)
                    }
                }
            }
        }

        return Array((rotatePool ? collected.shuffled() : collected).prefix(24))
    }

    // MARK: - Search & Suggestions

    func searchSuggestions(query: String) async -> [String] {
        let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty,
              var comps = URLComponents(string: "https://suggestqueries-clients6.youtube.com/complete/search") else {
            return []
        }
        comps.queryItems = [
            URLQueryItem(name: "client", value: "youtube"),
            URLQueryItem(name: "ds", value: "yt"),
            URLQueryItem(name: "hl", value: localeHL),
            URLQueryItem(name: "gl", value: localeGL),
            URLQueryItem(name: "q", value: trimmed)
        ]
        guard let url = comps.url else { return [] }
        var request = URLRequest(url: url)
        request.setValue(YouTubeClientConfig.webUserAgent, forHTTPHeaderField: "User-Agent")
        guard let (data, _) = try? await session.data(for: request),
              let raw = String(data: data, encoding: .utf8) else {
            return []
        }
        return InnerTubeParsers.parseSuggestions(from: raw)
    }

    func search(query: String, filter: SearchFilter = .all) async throws -> SearchResultsBundle {
        let page = try await fetchSearchPage(query: query, filter: filter, continuation: nil)
        return page.bundle
    }

    func fetchSearchPage(query: String, filter: SearchFilter = .all, continuation: String? = nil) async throws -> (bundle: SearchResultsBundle, continuation: String?) {
        let _ = await ensureVisitorData()
        if let continuation, !continuation.isEmpty {
            let body: [String: Any] = [
                "context": YouTubeClientConfig.web.contextDictionary(gl: localeGL, hl: localeHL, visitorData: visitorData),
                "continuation": continuation
            ]
            let json = try await postJSON(
                urlString: "\(YouTubeClientConfig.apiYouTube)search",
                client: .web,
                origin: YouTubeClientConfig.originYouTube,
                body: body
            )
            return (
                InnerTubeParsers.parseSearchBundle(from: json, isMusic: filter == .music),
                InnerTubeParsers.parseFeedContinuationToken(from: json)
            )
        }

        if filter == .music {
            let body: [String: Any] = [
                "context": YouTubeClientConfig.webRemix.contextDictionary(gl: localeGL, hl: localeHL, visitorData: visitorData),
                "query": query,
                "params": "EgWKAQIIAWoMEA4QChADEAQQCRAF"
            ]
            if let json = try? await postJSON(
                urlString: "\(YouTubeClientConfig.apiYouTubeMusic)search",
                client: .webRemix,
                origin: YouTubeClientConfig.originYouTubeMusic,
                body: body
            ) {
                let parsed = InnerTubeParsers.parseSearchBundle(from: json, isMusic: true)
                if !parsed.videos.isEmpty {
                    return (parsed, InnerTubeParsers.parseFeedContinuationToken(from: json))
                }
            }
        }

        var body: [String: Any] = [
            "context": YouTubeClientConfig.web.contextDictionary(gl: localeGL, hl: localeHL, visitorData: visitorData),
            "query": query
        ]
        switch filter {
        case .videos:
            body["params"] = "EgIQAQ=="
        case .channels:
            body["params"] = "EgIQAg=="
        case .playlists:
            body["params"] = "EgIQAw=="
        case .all, .music:
            break
        }

        let json = try await postJSON(
            urlString: "\(YouTubeClientConfig.apiYouTube)search",
            client: .web,
            origin: YouTubeClientConfig.originYouTube,
            body: body
        )
        return (
            InnerTubeParsers.parseSearchBundle(from: json, isMusic: filter == .music),
            InnerTubeParsers.parseFeedContinuationToken(from: json)
        )
    }

    // MARK: - Channel & Playlist

    func fetchChannel(channelId: String, fallbackName: String = "") async throws -> ChannelPageData {
        let _ = await ensureVisitorData()
        let body: [String: Any] = [
            "context": YouTubeClientConfig.web.contextDictionary(gl: localeGL, hl: localeHL, visitorData: visitorData),
            "browseId": channelId,
            "params": "EgZ2aWRlb3PyBgQKAjoA" // Videos tab
        ]
        let json = try await postJSON(
            urlString: "\(YouTubeClientConfig.apiYouTube)browse",
            client: .web,
            origin: YouTubeClientConfig.originYouTube,
            body: body
        )
        return InnerTubeParsers.parseChannelPage(from: json, fallbackId: channelId, fallbackName: fallbackName)
    }

    func fetchPlaylist(playlistId: String, fallbackTitle: String = "Playlist") async throws -> PlaylistDetail {
        let _ = await ensureVisitorData()
        let browseId = playlistId.hasPrefix("VL") ? playlistId : "VL\(playlistId)"
        let body: [String: Any] = [
            "context": YouTubeClientConfig.web.contextDictionary(gl: localeGL, hl: localeHL, visitorData: visitorData),
            "browseId": browseId
        ]
        let json = try await postJSON(
            urlString: "\(YouTubeClientConfig.apiYouTube)browse",
            client: .web,
            origin: YouTubeClientConfig.originYouTube,
            body: body
        )
        return InnerTubeParsers.parsePlaylistDetail(from: json, id: playlistId, fallbackTitle: fallbackTitle)
    }

    // MARK: - Watch Next (Related, Chapters, Comments)

    func fetchWatchNext(videoId: String) async throws -> (related: [VideoItem], chapters: [ChapterItem], commentsToken: String?) {
        let _ = await ensureVisitorData()
        let body: [String: Any] = [
            "context": YouTubeClientConfig.web.contextDictionary(gl: localeGL, hl: localeHL, visitorData: visitorData),
            "videoId": videoId
        ]
        let json = try await postJSON(
            urlString: "\(YouTubeClientConfig.apiYouTube)next",
            client: .web,
            origin: YouTubeClientConfig.originYouTube,
            body: body
        )
        let related = InnerTubeParsers.parseVideos(from: json).filter { $0.id != videoId }
        let chapters = InnerTubeParsers.parseChapters(from: json)
        let commentsToken = InnerTubeParsers.parseCommentsContinuationToken(from: json)
        return (related, chapters, commentsToken)
    }

    func fetchComments(token: String) async throws -> [CommentItem] {
        let _ = await ensureVisitorData()
        let body: [String: Any] = [
            "context": YouTubeClientConfig.web.contextDictionary(gl: localeGL, hl: localeHL, visitorData: visitorData),
            "continuation": token
        ]
        let json = try await postJSON(
            urlString: "\(YouTubeClientConfig.apiYouTube)next",
            client: .web,
            origin: YouTubeClientConfig.originYouTube,
            body: body
        )
        return InnerTubeParsers.parseComments(from: json)
    }

    // MARK: - Stream Resolution (AVPlayer-friendly client ladder)

    func resolveStreams(videoId: String, preferHLS: Bool = true) async throws -> StreamResolution {
        let _ = await ensureVisitorData()
        var lastError: Error?

        for client in YouTubeClientConfig.streamLadder {
            do {
                let body: [String: Any] = [
                    "context": client.contextDictionary(gl: localeGL, hl: localeHL, visitorData: visitorData),
                    "videoId": videoId,
                    "contentCheckOk": true,
                    "racyCheckOk": true
                ]
                let json = try await postJSON(
                    urlString: "\(YouTubeClientConfig.apiYouTube)player",
                    client: client,
                    origin: YouTubeClientConfig.originYouTube,
                    body: body,
                    useStreamSession: true
                )

                guard let streamingData = json["streamingData"] as? [String: Any] else {
                    if let status = InnerTubeParsers.firstString(in: json, path: ["playabilityStatus", "status"]),
                       status != "OK" {
                        let reason = InnerTubeParsers.firstString(in: json, path: ["playabilityStatus", "reason"]) ?? status
                        lastError = NSError(domain: "InnerTube", code: 403, userInfo: [NSLocalizedDescriptionKey: "\(client.clientName): \(reason)"])
                    }
                    continue
                }

                let details = json["videoDetails"] as? [String: Any]
                let title = (details?["title"] as? String) ?? "Video"
                let author = (details?["author"] as? String) ?? ""
                let channelId = (details?["channelId"] as? String) ?? ""
                let lengthSec = Int((details?["lengthSeconds"] as? String) ?? "0") ?? 0
                let viewCount = Int64((details?["viewCount"] as? String) ?? "0") ?? 0
                let isLive = (details?["isLiveContent"] as? Bool) ?? false
                let desc = (details?["shortDescription"] as? String) ?? ""
                let thumb = InnerTubeParsers.bestThumbnail(from: details?["thumbnail"], fallbackVideoId: videoId)

                let hlsURL = streamingData["hlsManifestUrl"] as? String
                let muxedFormats = (streamingData["formats"] as? [[String: Any]]) ?? []
                let adaptiveFormats = (streamingData["adaptiveFormats"] as? [[String: Any]]) ?? []

                var videoOptions: [StreamOption] = []
                var audioOptions: [StreamOption] = []

                // 1) HLS adaptive (native AVPlayer gold standard — up to 1080p+, subtitles, seamless switching)
                if let hlsURL, !hlsURL.isEmpty {
                    videoOptions.append(
                        StreamOption(
                            id: "hls_auto_\(client.clientName)",
                            url: hlsURL,
                            label: "Auto (HLS Adaptive)",
                            height: 1080,
                            bitrate: 0,
                            mimeType: "application/vnd.apple.mpegurl",
                            isAudioOnly: false,
                            isHLS: true,
                            userAgent: client.userAgent,
                            clientName: client.clientName
                        )
                    )
                }

                // 2) Progressive muxed MP4 formats (play & download cleanly on AVPlayer without remuxing)
                for f in muxedFormats {
                    guard let url = f["url"] as? String, !url.isEmpty else { continue }
                    let mime = (f["mimeType"] as? String) ?? ""
                    guard mime.contains("mp4") else { continue }
                    let height = (f["height"] as? Int) ?? 0
                    let bitrate = (f["bitrate"] as? Int) ?? 0
                    let qLabel = (f["qualityLabel"] as? String) ?? "\(height)p"
                    videoOptions.append(
                        StreamOption(
                            id: "mp4_\(f["itag"] ?? height)_\(client.clientName)",
                            url: url,
                            label: "\(qLabel) (MP4)",
                            height: height,
                            bitrate: bitrate,
                            mimeType: mime,
                            isAudioOnly: false,
                            isHLS: false,
                            userAgent: client.userAgent,
                            clientName: client.clientName
                        )
                    )
                }

                // 3) Audio-only M4A/AAC adaptive formats (native AVPlayer music, multi-language tracks & offline audio)
                for f in adaptiveFormats {
                    guard let url = f["url"] as? String, !url.isEmpty else { continue }
                    let mime = (f["mimeType"] as? String) ?? ""
                    if mime.contains("audio/mp4") || mime.contains("audio/m4a") {
                        let bitrate = (f["bitrate"] as? Int) ?? 0
                        let kbps = max(32, bitrate / 1000)
                        let trackObj = f["audioTrack"] as? [String: Any]
                        let trackId = trackObj?["id"] as? String
                        let trackName = trackObj?["displayName"] as? String
                        let isDefaultTrack = (trackObj?["audioIsDefault"] as? Bool) ?? false
                        let labelSuffix = trackName.map { " • \($0)" } ?? ""
                        audioOptions.append(
                            StreamOption(
                                id: "m4a_\(f["itag"] ?? kbps)_\(trackId ?? "default")_\(client.clientName)",
                                url: url,
                                label: "\(kbps) kbps (M4A)\(labelSuffix)",
                                height: 0,
                                bitrate: bitrate,
                                mimeType: mime,
                                isAudioOnly: true,
                                isHLS: false,
                                userAgent: client.userAgent,
                                clientName: client.clientName,
                                audioTrackId: trackId,
                                audioTrackName: trackName,
                                isDefaultAudioTrack: isDefaultTrack
                            )
                        )
                    }
                }

                // Sort: highest bitrate audio first; HLS first if preferred, then highest height MP4.
                audioOptions.sort { $0.bitrate > $1.bitrate }
                videoOptions.sort { a, b in
                    if preferHLS && a.isHLS != b.isHLS { return a.isHLS }
                    if a.height != b.height { return a.height > b.height }
                    return a.bitrate > b.bitrate
                }

                if !videoOptions.isEmpty || !audioOptions.isEmpty {
                    return StreamResolution(
                        videoId: videoId,
                        title: title,
                        channelName: author,
                        channelId: channelId,
                        durationSeconds: lengthSec,
                        viewCount: viewCount,
                        isLive: isLive,
                        descriptionText: desc,
                        thumbnailURL: thumb,
                        hlsURL: hlsURL,
                        videoOptions: videoOptions,
                        audioOptions: audioOptions,
                        chapters: [],
                        usedClient: client.clientName,
                        clientUserAgent: client.userAgent
                    )
                }
            } catch {
                lastError = error
            }
        }

        throw lastError ?? NSError(
            domain: "InnerTube",
            code: -3,
            userInfo: [NSLocalizedDescriptionKey: "No playable AVPlayer stream returned by YouTube clients."]
        )
    }
}
