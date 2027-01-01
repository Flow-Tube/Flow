import Foundation

/// Schema-resilient InnerTube JSON parsers covering both classic renderers and 2025/2026 lockupViewModel nodes.
enum InnerTubeParsers {
    // MARK: - Basic Helpers

    static func text(from node: Any?) -> String {
        guard let node else { return "" }
        if let str = node as? String { return str }
        guard let dict = node as? [String: Any] else { return "" }
        if let simple = dict["simpleText"] as? String { return simple }
        if let content = dict["content"] as? String { return content }
        if let runs = dict["runs"] as? [[String: Any]] {
            return runs.compactMap { $0["text"] as? String }.joined()
        }
        return ""
    }

    static func bestThumbnail(from node: Any?, fallbackVideoId: String = "") -> String {
        if let dict = node as? [String: Any] {
            if let list = dict["thumbnails"] as? [[String: Any]], let best = pickBestThumbnail(list) {
                return normalizeURL(best)
            }
            if let list = dict["sources"] as? [[String: Any]], let best = pickBestThumbnail(list) {
                return normalizeURL(best)
            }
            if let inner = dict["thumbnail"] {
                let nested = bestThumbnail(from: inner)
                if !nested.isEmpty { return nested }
            }
        }
        if let list = node as? [[String: Any]], let best = pickBestThumbnail(list) {
            return normalizeURL(best)
        }
        if !fallbackVideoId.isEmpty {
            return "https://i.ytimg.com/vi/\(fallbackVideoId)/hqdefault.jpg"
        }
        return ""
    }

    private static func pickBestThumbnail(_ list: [[String: Any]]) -> String? {
        guard !list.isEmpty else { return nil }
        let sorted = list.sorted { a, b in
            let wa = (a["width"] as? Int) ?? 0
            let wb = (b["width"] as? Int) ?? 0
            return wa < wb
        }
        return sorted.last?["url"] as? String
    }

    static func normalizeURL(_ url: String) -> String {
        if url.hasPrefix("//") { return "https:\(url)" }
        return url
    }

    static func collectObjects(in root: Any, matching keys: Set<String>, limit: Int = 250) -> [(String, [String: Any])] {
        var results: [(String, [String: Any])] = []
        var stack: [Any] = [root]
        while let current = stack.popLast(), results.count < limit {
            if let dict = current as? [String: Any] {
                for (k, v) in dict {
                    if keys.contains(k), let obj = v as? [String: Any] {
                        results.append((k, obj))
                        if results.count >= limit { return results }
                    } else if v is [String: Any] || v is [Any] {
                        stack.append(v)
                    }
                }
            } else if let arr = current as? [Any] {
                for item in arr.reversed() {
                    if item is [String: Any] || item is [Any] {
                        stack.append(item)
                    }
                }
            }
        }
        return results
    }

    static func firstString(in node: Any?, path: [String]) -> String? {
        var cur: Any? = node
        for key in path {
            if let dict = cur as? [String: Any] {
                cur = dict[key]
            } else {
                return nil
            }
        }
        return cur as? String
    }

    static func firstNode(in node: Any?, path: [String]) -> Any? {
        var cur: Any? = node
        for key in path {
            if let dict = cur as? [String: Any] {
                cur = dict[key]
            } else {
                return nil
            }
        }
        return cur
    }

    // MARK: - Search / Feed Parsing

    static func parseSearchBundle(from json: [String: Any], isMusic: Bool = false) -> SearchResultsBundle {
        let keys: Set<String> = [
            "videoRenderer",
            "compactVideoRenderer",
            "lockupViewModel",
            "channelRenderer",
            "playlistRenderer",
            "musicResponsiveListItemRenderer",
            "musicTwoRowItemRenderer"
        ]
        var seenVideoIds = Set<String>()
        var seenChannelIds = Set<String>()
        var seenPlaylistIds = Set<String>()
        var videos: [VideoItem] = []
        var channels: [ChannelInfo] = []
        var playlists: [PlaylistSummary] = []

        for (key, obj) in collectObjects(in: json, matching: keys, limit: 220) {
            switch key {
            case "videoRenderer", "compactVideoRenderer":
                if let item = parseVideoRenderer(obj), seenVideoIds.insert(item.id).inserted {
                    videos.append(item)
                }
            case "lockupViewModel":
                if let item = parseLockupViewModel(obj), seenVideoIds.insert(item.id).inserted {
                    videos.append(item)
                }
            case "channelRenderer":
                if let ch = parseChannelRenderer(obj), seenChannelIds.insert(ch.id).inserted {
                    channels.append(ch)
                }
            case "playlistRenderer":
                if let pl = parsePlaylistRenderer(obj), seenPlaylistIds.insert(pl.id).inserted {
                    playlists.append(pl)
                }
            case "musicResponsiveListItemRenderer":
                if let song = parseMusicListItem(obj), seenVideoIds.insert(song.id).inserted {
                    videos.append(song)
                }
            case "musicTwoRowItemRenderer":
                if let song = parseMusicTwoRowItem(obj), seenVideoIds.insert(song.id).inserted {
                    videos.append(song)
                }
            default:
                break
            }
        }

        if isMusic {
            videos = videos.map {
                var copy = $0
                copy.isMusic = true
                return copy
            }
        }

        return SearchResultsBundle(videos: videos, channels: channels, playlists: playlists)
    }

    static func parseVideos(from json: [String: Any], isMusic: Bool = false) -> [VideoItem] {
        parseSearchBundle(from: json, isMusic: isMusic).videos
    }

    static func parseVideoRenderer(_ obj: [String: Any]) -> VideoItem? {
        guard let videoId = obj["videoId"] as? String, !videoId.isEmpty else { return nil }
        let title = text(from: obj["title"])
        guard !title.isEmpty else { return nil }

        let ownerNode = obj["ownerText"] ?? obj["longBylineText"] ?? obj["shortBylineText"]
        let channelName = text(from: ownerNode)
        let channelId = extractBrowseId(from: ownerNode) ?? ""
        let lengthText = text(from: obj["lengthText"])
        let viewText = text(from: obj["viewCountText"])
        let shortViewText = text(from: obj["shortViewCountText"])
        let effectiveViews = viewText.isEmpty ? shortViewText : viewText
        let published = text(from: obj["publishedTimeText"])
        let isLive = effectiveViews.lowercased().contains("watching") || hasLiveBadge(obj)
        let thumb = bestThumbnail(from: obj["thumbnail"], fallbackVideoId: videoId)
        let durationSeconds = FlowFormat.parseDuration(lengthText)
        let isShort = checkIsShort(obj: obj, durationSeconds: durationSeconds)

        var snippet = text(from: obj["descriptionSnippet"])
        if snippet.isEmpty, let snippets = obj["detailedMetadataSnippets"] as? [[String: Any]], let first = snippets.first {
            snippet = text(from: first["snippetText"])
        }

        let channelAvatar = bestThumbnail(
            from: firstNode(in: obj, path: ["channelThumbnailSupportedRenderers", "channelThumbnailWithLinkRenderer", "thumbnail"])
                ?? obj["avatar"]
        )

        return VideoItem(
            id: videoId,
            title: title,
            channelName: channelName,
            channelId: channelId,
            channelAvatarURL: channelAvatar,
            thumbnailURL: thumb,
            durationSeconds: durationSeconds,
            durationText: isLive ? "LIVE" : lengthText,
            viewCountText: effectiveViews,
            viewCount: FlowFormat.parseViewCount(effectiveViews),
            publishedText: published,
            isShort: isShort,
            isLive: isLive,
            isMusic: false,
            descriptionSnippet: snippet
        )
    }

    static func parseLockupViewModel(_ obj: [String: Any]) -> VideoItem? {
        guard let contentId = obj["contentId"] as? String, !contentId.isEmpty else { return nil }
        let contentType = (obj["contentType"] as? String) ?? ""
        if contentType.contains("PLAYLIST") || contentType.contains("CHANNEL") {
            return nil
        }
        guard contentId.count == 11 else { return nil }

        let metadataVM = firstNode(in: obj, path: ["metadata", "lockupMetadataViewModel"]) as? [String: Any]
        let title = firstString(in: metadataVM, path: ["title", "content"]) ?? ""
        guard !title.isEmpty else { return nil }

        var channelName = ""
        var viewText = ""
        var published = ""
        if let rows = firstNode(in: metadataVM, path: ["metadata", "contentMetadataViewModel", "metadataRows"]) as? [[String: Any]] {
            if let firstParts = rows.first?["metadataParts"] as? [[String: Any]] {
                channelName = firstString(in: firstParts.first, path: ["text", "content"]) ?? ""
            }
            if rows.count > 1, let parts = rows[1]["metadataParts"] as? [[String: Any]] {
                if let p0 = firstString(in: parts.first, path: ["text", "content"]) {
                    viewText = p0
                }
                if parts.count > 1, let p1 = firstString(in: parts[1], path: ["text", "content"]) {
                    published = p1
                }
            }
        }

        let thumb = bestThumbnail(
            from: firstNode(in: obj, path: ["contentImage", "thumbnailViewModel", "image"]),
            fallbackVideoId: contentId
        )

        var durationText = ""
        var isLive = false
        if let overlays = firstNode(in: obj, path: ["contentImage", "thumbnailViewModel", "overlays"]) as? [[String: Any]] {
            for overlay in overlays {
                if let badges = firstNode(in: overlay, path: ["thumbnailBottomOverlayViewModel", "badges"]) as? [[String: Any]] {
                    for badge in badges {
                        if let t = firstString(in: badge, path: ["thumbnailBadgeViewModel", "text"]) {
                            if t.uppercased().contains("LIVE") {
                                isLive = true
                            } else {
                                durationText = t
                            }
                        }
                    }
                }
            }
        }

        var channelId = ""
        if let nav = firstNode(in: metadataVM, path: ["image", "decoratedAvatarViewModel", "rendererContext", "commandContext", "onTap", "innertubeCommand", "browseEndpoint", "browseId"]) as? String {
            channelId = nav
        }
        let channelAvatar = bestThumbnail(
            from: firstNode(in: metadataVM, path: ["image", "decoratedAvatarViewModel", "avatar", "avatarViewModel", "image"])
        )

        let durationSeconds = FlowFormat.parseDuration(durationText)
        let isShort = contentType.contains("SHORT")

        return VideoItem(
            id: contentId,
            title: title,
            channelName: channelName,
            channelId: channelId,
            channelAvatarURL: channelAvatar,
            thumbnailURL: thumb,
            durationSeconds: durationSeconds,
            durationText: isLive ? "LIVE" : durationText,
            viewCountText: viewText,
            viewCount: FlowFormat.parseViewCount(viewText),
            publishedText: published,
            isShort: isShort,
            isLive: isLive,
            isMusic: false
        )
    }

    static func parseShorts(from json: [String: Any]) -> [VideoItem] {
        var seen = Set<String>()
        var shorts: [VideoItem] = []
        let keys: Set<String> = ["shortsLockupViewModel", "reelItemRenderer"]
        for (key, obj) in collectObjects(in: json, matching: keys, limit: 80) {
            if key == "reelItemRenderer" {
                guard let id = obj["videoId"] as? String, !id.isEmpty, seen.insert(id).inserted else { continue }
                let title = text(from: obj["headline"])
                let views = text(from: obj["viewCountText"])
                let thumb = bestThumbnail(from: obj["thumbnail"], fallbackVideoId: id)
                shorts.append(
                    VideoItem(
                        id: id,
                        title: title.isEmpty ? "Short" : title,
                        channelName: "",
                        channelId: "",
                        thumbnailURL: thumb,
                        durationSeconds: 0,
                        durationText: "SHORT",
                        viewCountText: views,
                        viewCount: FlowFormat.parseViewCount(views),
                        isShort: true
                    )
                )
            } else {
                let videoId = firstString(in: obj, path: ["onTap", "innertubeCommand", "reelWatchEndpoint", "videoId"]) ?? ""
                guard !videoId.isEmpty, seen.insert(videoId).inserted else { continue }
                let title = firstString(in: obj, path: ["overlayMetadata", "primaryText", "content"]) ?? "Short"
                let views = firstString(in: obj, path: ["overlayMetadata", "secondaryText", "content"]) ?? ""
                let thumb = bestThumbnail(from: obj["thumbnail"], fallbackVideoId: videoId)
                shorts.append(
                    VideoItem(
                        id: videoId,
                        title: title,
                        thumbnailURL: thumb,
                        durationText: "SHORT",
                        viewCountText: views,
                        viewCount: FlowFormat.parseViewCount(views),
                        isShort: true
                    )
                )
            }
        }
        return shorts
    }

    // MARK: - Music Parsers

    static func parseMusicListItem(_ obj: [String: Any]) -> VideoItem? {
        let videoId = firstString(in: obj, path: ["playlistItemData", "videoId"])
            ?? firstString(in: obj, path: ["overlay", "musicItemThumbnailOverlayRenderer", "content", "musicPlayButtonRenderer", "playNavigationEndpoint", "watchEndpoint", "videoId"])
        guard let videoId, !videoId.isEmpty else { return nil }

        guard let flexCols = obj["flexColumns"] as? [[String: Any]], !flexCols.isEmpty else { return nil }
        let title = text(from: firstNode(in: flexCols[0], path: ["musicResponsiveListItemFlexColumnRenderer", "text"]))
        guard !title.isEmpty else { return nil }

        var artist = ""
        var channelId = ""
        var durationSeconds = 0
        var durationText = ""

        if flexCols.count > 1 {
            let subNode = firstNode(in: flexCols[1], path: ["musicResponsiveListItemFlexColumnRenderer", "text"])
            if let runs = (subNode as? [String: Any])?["runs"] as? [[String: Any]] {
                for run in runs {
                    let t = (run["text"] as? String ?? "").trimmingCharacters(in: .whitespaces)
                    if t.isEmpty || t == "•" || t == "·" || t == "&" { continue }
                    if artist.isEmpty && !t.lowercased().contains("plays") && !t.lowercased().contains("views") && FlowFormat.parseDuration(t) == 0 {
                        artist = t
                        channelId = firstString(in: run, path: ["navigationEndpoint", "browseEndpoint", "browseId"]) ?? ""
                    } else if t.contains(":") && FlowFormat.parseDuration(t) > 0 {
                        durationText = t
                        durationSeconds = FlowFormat.parseDuration(t)
                    }
                }
            } else {
                artist = text(from: subNode)
            }
        }

        if durationSeconds == 0, let fixedCols = obj["fixedColumns"] as? [[String: Any]], let first = fixedCols.first {
            let dText = text(from: firstNode(in: first, path: ["musicResponsiveListItemFixedColumnRenderer", "text"]))
            durationText = dText
            durationSeconds = FlowFormat.parseDuration(dText)
        }

        let thumb = bestThumbnail(from: firstNode(in: obj, path: ["thumbnail", "musicThumbnailRenderer", "thumbnail"]), fallbackVideoId: videoId)

        return VideoItem(
            id: videoId,
            title: title,
            channelName: artist,
            channelId: channelId,
            thumbnailURL: thumb,
            durationSeconds: durationSeconds,
            durationText: durationText,
            isMusic: true
        )
    }

    static func parseMusicTwoRowItem(_ obj: [String: Any]) -> VideoItem? {
        guard let videoId = firstString(in: obj, path: ["navigationEndpoint", "watchEndpoint", "videoId"]),
              !videoId.isEmpty else { return nil }
        let title = text(from: obj["title"])
        guard !title.isEmpty else { return nil }
        let subtitle = text(from: obj["subtitle"])
        let thumb = bestThumbnail(from: firstNode(in: obj, path: ["thumbnailRenderer", "musicThumbnailRenderer", "thumbnail"]), fallbackVideoId: videoId)
        return VideoItem(
            id: videoId,
            title: title,
            channelName: subtitle,
            thumbnailURL: thumb,
            isMusic: true
        )
    }

    // MARK: - Channel & Playlist Parsers

    static func parseChannelRenderer(_ obj: [String: Any]) -> ChannelInfo? {
        guard let id = obj["channelId"] as? String, !id.isEmpty else { return nil }
        let name = text(from: obj["title"])
        guard !name.isEmpty else { return nil }
        let subs = text(from: obj["subscriberCountText"])
        let desc = text(from: obj["descriptionSnippet"])
        let avatar = bestThumbnail(from: obj["thumbnail"])
        return ChannelInfo(
            id: id,
            name: name,
            handle: text(from: obj["videoCountText"]),
            avatarURL: avatar,
            bannerURL: "",
            subscriberCountText: subs,
            descriptionText: desc
        )
    }

    static func parsePlaylistRenderer(_ obj: [String: Any]) -> PlaylistSummary? {
        guard let id = obj["playlistId"] as? String, !id.isEmpty else { return nil }
        let title = text(from: obj["title"])
        guard !title.isEmpty else { return nil }
        let author = text(from: obj["shortBylineText"] ?? obj["longBylineText"])
        let countText = text(from: obj["videoCountText"])
        let thumbs = obj["thumbnails"] as? [[String: Any]]
        let thumb = bestThumbnail(from: thumbs?.first)
        return PlaylistSummary(
            id: id,
            title: title,
            author: author,
            thumbnailURL: thumb,
            videoCountText: countText
        )
    }

    static func parseChannelPage(from json: [String: Any], fallbackId: String, fallbackName: String) -> ChannelPageData {
        let meta = firstNode(in: json, path: ["metadata", "channelMetadataRenderer"]) as? [String: Any]
        let name = (meta?["title"] as? String) ?? fallbackName
        let desc = (meta?["description"] as? String) ?? ""
        var avatar = bestThumbnail(from: meta?["avatar"])
        let vanity = (meta?["vanityChannelUrl"] as? String)?.components(separatedBy: "/").last ?? ""

        var banner = ""
        var subText = ""
        if let header = firstNode(in: json, path: ["header", "pageHeaderRenderer", "content", "pageHeaderViewModel"]) as? [String: Any] {
            banner = bestThumbnail(from: firstNode(in: header, path: ["banner", "imageBannerViewModel", "image"]))
            if avatar.isEmpty {
                avatar = bestThumbnail(from: firstNode(in: header, path: ["image", "decoratedAvatarViewModel", "avatar", "avatarViewModel", "image"]))
            }
            if let rows = firstNode(in: header, path: ["metadata", "contentMetadataViewModel", "metadataRows"]) as? [[String: Any]] {
                for row in rows {
                    if let parts = row["metadataParts"] as? [[String: Any]] {
                        for part in parts {
                            if let content = firstString(in: part, path: ["text", "content"]),
                               content.lowercased().contains("subscriber") {
                                subText = content
                            }
                        }
                    }
                }
            }
        } else if let c4 = firstNode(in: json, path: ["header", "c4TabbedHeaderRenderer"]) as? [String: Any] {
            banner = bestThumbnail(from: c4["banner"])
            if avatar.isEmpty {
                avatar = bestThumbnail(from: c4["avatar"])
            }
            subText = text(from: c4["subscriberCountText"])
        }

        let resolvedId = (meta?["externalId"] as? String) ?? fallbackId
        let info = ChannelInfo(
            id: resolvedId,
            name: name,
            handle: vanity,
            avatarURL: avatar,
            bannerURL: banner,
            subscriberCountText: subText,
            descriptionText: desc
        )

        let bundle = parseSearchBundle(from: json)
        let shorts = parseShorts(from: json).map { item -> VideoItem in
            var copy = item
            if copy.channelId.isEmpty { copy.channelId = resolvedId }
            if copy.channelName.isEmpty { copy.channelName = name }
            if copy.channelAvatarURL.isEmpty { copy.channelAvatarURL = avatar }
            return copy
        }
        let videos = bundle.videos.filter { !$0.isShort }.map { item -> VideoItem in
            var copy = item
            if copy.channelId.isEmpty { copy.channelId = resolvedId }
            if copy.channelName.isEmpty { copy.channelName = name }
            if copy.channelAvatarURL.isEmpty { copy.channelAvatarURL = avatar }
            return copy
        }
        return ChannelPageData(
            info: info,
            videos: videos,
            shorts: shorts,
            playlists: bundle.playlists
        )
    }

    static func parsePlaylistDetail(from json: [String: Any], id: String, fallbackTitle: String) -> PlaylistDetail {
        let meta = firstNode(in: json, path: ["metadata", "playlistMetadataRenderer"]) as? [String: Any]
        let title = (meta?["title"] as? String) ?? fallbackTitle
        let desc = (meta?["description"] as? String) ?? ""

        var author = ""
        var items: [VideoItem] = []
        var seen = Set<String>()

        for (_, obj) in collectObjects(in: json, matching: ["playlistVideoRenderer"], limit: 200) {
            guard let vid = obj["videoId"] as? String, !vid.isEmpty, seen.insert(vid).inserted else { continue }
            let vTitle = text(from: obj["title"])
            let ch = text(from: obj["shortBylineText"])
            if author.isEmpty { author = ch }
            let chId = extractBrowseId(from: obj["shortBylineText"]) ?? ""
            let len = text(from: obj["lengthText"])
            let thumb = bestThumbnail(from: obj["thumbnail"], fallbackVideoId: vid)
            items.append(
                VideoItem(
                    id: vid,
                    title: vTitle,
                    channelName: ch,
                    channelId: chId,
                    thumbnailURL: thumb,
                    durationSeconds: FlowFormat.parseDuration(len),
                    durationText: len
                )
            )
        }

        if items.isEmpty {
            items = parseVideos(from: json)
        }

        return PlaylistDetail(
            id: id,
            title: title,
            author: author,
            descriptionText: desc,
            thumbnailURL: items.first?.thumbnailURL ?? "",
            items: items
        )
    }

    // MARK: - Next / Related / Chapters / Comments

    static func parseChapters(from json: [String: Any]) -> [ChapterItem] {
        var chapters: [ChapterItem] = []
        for (_, obj) in collectObjects(in: json, matching: ["chapterRenderer"], limit: 120) {
            let title = text(from: obj["title"])
            let startMs = (obj["timeRangeStartMillis"] as? Double)
                ?? Double((obj["timeRangeStartMillis"] as? Int) ?? 0)
            guard !title.isEmpty else { continue }
            let thumb = bestThumbnail(from: obj["thumbnail"])
            chapters.append(ChapterItem(title: title, startSeconds: startMs / 1000.0, thumbnailURL: thumb))
        }
        return chapters.sorted { $0.startSeconds < $1.startSeconds }
    }

    static func parseComments(from json: [String: Any]) -> [CommentItem] {
        var comments: [CommentItem] = []
        var seen = Set<String>()
        for (_, obj) in collectObjects(in: json, matching: ["commentEntityPayload"], limit: 80) {
            guard let props = obj["properties"] as? [String: Any],
                  let id = props["commentId"] as? String,
                  seen.insert(id).inserted else { continue }
            let text = firstString(in: props, path: ["content", "content"]) ?? ""
            guard !text.isEmpty else { continue }
            let published = (props["publishedTime"] as? String) ?? ""
            let authorObj = obj["author"] as? [String: Any]
            let authorName = (authorObj?["displayName"] as? String) ?? "Viewer"
            let avatar = normalizeURL((authorObj?["avatarThumbnailUrl"] as? String) ?? "")
            let toolbar = obj["toolbar"] as? [String: Any]
            let likes = (toolbar?["likeCountNotliked"] as? String) ?? ""
            let replyStr = (toolbar?["replyCount"] as? String) ?? "0"
            let replyCount = Int(replyStr.filter { $0.isNumber }) ?? 0
            let isHearted = (toolbar?["heartActiveTooltip"] as? String) != nil
            comments.append(
                CommentItem(
                    id: id,
                    author: authorName,
                    authorAvatarURL: avatar,
                    text: text,
                    publishedText: published,
                    likeCountText: likes,
                    isPinned: false,
                    isCreatorHearted: isHearted,
                    replyCount: replyCount
                )
            )
        }

        if comments.isEmpty {
            for (_, obj) in collectObjects(in: json, matching: ["commentRenderer"], limit: 80) {
                guard let id = obj["commentId"] as? String, seen.insert(id).inserted else { continue }
                let body = text(from: obj["contentText"])
                guard !body.isEmpty else { continue }
                let author = text(from: obj["authorText"])
                let avatar = bestThumbnail(from: obj["authorThumbnail"])
                let likes = text(from: obj["voteCount"])
                let published = text(from: obj["publishedTimeText"])
                let replyCount = (obj["replyCount"] as? Int) ?? 0
                let pinned = obj["pinnedCommentBadge"] != nil
                comments.append(
                    CommentItem(
                        id: id,
                        author: author,
                        authorAvatarURL: avatar,
                        text: body,
                        publishedText: published,
                        likeCountText: likes,
                        isPinned: pinned,
                        isCreatorHearted: false,
                        replyCount: replyCount
                    )
                )
            }
        }

        return comments
    }

    static func parseCommentsContinuationToken(from json: [String: Any]) -> String? {
        for (_, obj) in collectObjects(in: json, matching: ["itemSectionRenderer"], limit: 40) {
            if (obj["sectionIdentifier"] as? String) == "comment-item-section" {
                for (_, tokenObj) in collectObjects(in: obj, matching: ["continuationCommand"], limit: 5) {
                    if let token = tokenObj["token"] as? String, !token.isEmpty {
                        return token
                    }
                }
            }
        }
        return nil
    }

    static func parseFeedContinuationToken(from json: [String: Any]) -> String? {
        for (_, obj) in collectObjects(in: json, matching: ["continuationItemRenderer"], limit: 20) {
            if let token = firstString(in: obj, path: ["continuationEndpoint", "continuationCommand", "token"]),
               !token.isEmpty {
                return token
            }
        }
        for (_, obj) in collectObjects(in: json, matching: ["nextContinuationData"], limit: 10) {
            if let token = obj["continuation"] as? String, !token.isEmpty {
                return token
            }
        }
        return nil
    }

    static func parseSuggestions(from rawJSON: String) -> [String] {
        // Response is JSONP: window.google.ac.h(["query",[["suggestion 1",0,...],...],...])
        guard let start = rawJSON.firstIndex(of: "["),
              let end = rawJSON.lastIndex(of: "]") else { return [] }
        let jsonSlice = String(rawJSON[start...end])
        guard let data = jsonSlice.data(using: .utf8),
              let arr = try? JSONSerialization.jsonObject(with: data) as? [Any],
              arr.count >= 2,
              let entries = arr[1] as? [[Any]] else {
            return []
        }
        return entries.compactMap { $0.first as? String }.prefix(10).map { $0 }
    }

    // MARK: - Private Helpers

    private static func extractBrowseId(from node: Any?) -> String? {
        guard let dict = node as? [String: Any],
              let runs = dict["runs"] as? [[String: Any]] else { return nil }
        for run in runs {
            if let bid = firstString(in: run, path: ["navigationEndpoint", "browseEndpoint", "browseId"]) {
                return bid
            }
        }
        return nil
    }

    private static func hasLiveBadge(_ obj: [String: Any]) -> Bool {
        guard let badges = obj["badges"] as? [[String: Any]] else { return false }
        for badge in badges {
            let label = firstString(in: badge, path: ["metadataBadgeRenderer", "label"]) ?? ""
            let style = firstString(in: badge, path: ["metadataBadgeRenderer", "style"]) ?? ""
            if label.uppercased().contains("LIVE") || style.contains("LIVE") {
                return true
            }
        }
        return false
    }

    private static func checkIsShort(obj: [String: Any], durationSeconds: Int) -> Bool {
        if firstString(in: obj, path: ["navigationEndpoint", "reelWatchEndpoint", "videoId"]) != nil {
            return true
        }
        if let overlays = obj["thumbnailOverlays"] as? [[String: Any]] {
            for o in overlays {
                if firstString(in: o, path: ["thumbnailOverlayTimeStatusRenderer", "style"]) == "SHORTS" {
                    return true
                }
            }
        }
        return durationSeconds > 0 && durationSeconds <= 60 && (text(from: obj["title"]).lowercased().contains("#shorts"))
    }
}
