import Foundation
import NaturalLanguage
#if canImport(FoundationModels)
import FoundationModels
#endif

struct HomeFeedResult: Sendable {
    var videos: [VideoItem]
    var shorts: [VideoItem]
    var subscriptionShelf: [VideoItem]
    var topicLabel: String?
    var engineLabel: String
    var continuationToken: String?
    var isFromCache: Bool
}

enum HomeFeedUpdate: Sendable {
    case videosBatch([VideoItem], continuation: String?, source: String)
    case shortsBatch([VideoItem])
    case subscriptionShelfBatch([VideoItem])
    case finished(hadAnySuccess: Bool, errorMessage: String?)
}

/// Phase 2 off-main-actor recommendation pipeline:
/// 1) Filter: watched, blocked, not interested, duplicates, heavily over-shown.
/// 2) Score: named signals (35% topic+semantic, 25% channel+subs, 20% completion, 10% freshness,
///    10% exploration) plus post-sum penalties for repeat impressions & rejections.
/// 3) Diversify: cap repeats of one channel or dominant topic near the top.
/// 4) Persist embeddings keyed by video ID and guard non-English titles with NLLanguageRecognizer.
actor FeedRanker {
    static let shared = FeedRanker()

    private struct EmbeddingDiskEntry: Codable {
        var vectors: [String: [Double]] = [:]
        var updatedAt: [String: Date] = [:]
    }

    private var embeddingStore = EmbeddingDiskEntry()
    private let maxCachedEmbeddings = 800
    private var isDirty = false
    private var loadedFromDisk = false

    private let stopWords: Set<String> = [
        "the", "and", "for", "with", "that", "this", "from", "you", "your", "are", "was", "were",
        "have", "has", "had", "not", "but", "what", "all", "can", "will", "just", "more", "how",
        "why", "who", "when", "where", "new", "official", "video", "audio", "music", "live", "full",
        "hd", "4k", "ft", "feat", "vs", "part", "ep", "episode", "out", "now", "about", "into",
        "over", "after", "only", "very", "best", "top", "most", "make", "made", "one", "two"
    ]

    private var cacheFileURL: URL {
        let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first!
            .appendingPathComponent("FlowData", isDirectory: true)
        if !FileManager.default.fileExists(atPath: dir.path) {
            try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        }
        return dir.appendingPathComponent("embedding_cache.json")
    }

    func rankWithExplanations(
        candidates: [VideoItem],
        sourceLabel: String,
        snapshot: FlowNeuroEngine.RankSnapshot
    ) -> [RankedCandidate] {
        ensureCacheLoaded()
        guard !candidates.isEmpty else { return [] }

        // Stage 1: Filter (duplicates, blocked, not interested, fully watched, over-shown)
        var seenIDs = Set<String>()
        let filtered = candidates.filter { video in
            guard seenIDs.insert(video.id).inserted else { return false }
            guard !snapshot.suppressedVideoIDs.contains(video.id) else { return false }
            if !video.channelId.isEmpty && snapshot.suppressedChannelIDs.contains(video.channelId) {
                return false
            }
            if !video.isMusic, let done = snapshot.completionByVideo[video.id], done >= 0.85 {
                return false
            }
            if let shown = snapshot.impressionCounts[video.id], shown >= 5 {
                return false
            }
            return true
        }
        guard !filtered.isEmpty else { return [] }

        if !snapshot.neuroEnabled {
            return filtered.map {
                RankedCandidate(
                    video: $0,
                    explanation: RecommendationExplanation(
                        videoId: $0.id,
                        totalScore: 0.5,
                        sourceLabel: sourceLabel,
                        signals: [],
                        languageFallback: false
                    )
                )
            }
        }

        // Prepare anchor embeddings (English-only; skip non-English anchors cleanly)
        let nlEmbedding: NLEmbedding? = snapshot.appleAIEnabled ? NLEmbedding.sentenceEmbedding(for: .english) : nil
        var anchorVectors: [[Double]] = []
        if let nlEmbedding {
            for title in snapshot.recentWatchedTitles {
                if isLikelyEnglish(title), let vec = cachedVector(key: "anchor_\(title.lowercased())", text: title, using: nlEmbedding) {
                    anchorVectors.append(vec)
                }
            }
        }

        let docs = Double(max(1, snapshot.totalDocuments))
        let isColdStart = snapshot.totalInteractions < 30

        // Stage 2: Score with explicit named signals (starting mix from Flow iOS guide)
        let scored: [(candidate: RankedCandidate, primaryTopic: String)] = filtered.map { video in
            let tokens = extractTokens(from: video)
            let primaryTopic = tokens.first ?? ""
            let globalSim = cosineLike(tokens: tokens, vector: snapshot.globalTopics, dfMap: snapshot.documentFrequency, docs: docs)
            let timeSim = cosineLike(tokens: tokens, vector: snapshot.bucketTopics, dfMap: snapshot.documentFrequency, docs: docs)

            var semanticSim = 0.0
            var languageFallback = false
            if let nlEmbedding, !anchorVectors.isEmpty {
                if isLikelyEnglish(video.title),
                   let candVec = cachedVector(key: "vid_\(video.id)", text: video.title, using: nlEmbedding) {
                    for anchor in anchorVectors {
                        let s = cosineSimilarity(candVec, anchor)
                        if s > semanticSim { semanticSim = s }
                    }
                } else {
                    languageFallback = true
                }
            }

            // Combined topic + semantic signal (35%)
            let topicBlend = isColdStart ? max(0.35, globalSim) : globalSim
            let topicAndSemanticRaw = languageFallback || anchorVectors.isEmpty
                ? topicBlend
                : (topicBlend * 0.55) + (semanticSim * 0.45)
            let topicContribution = topicAndSemanticRaw * 0.35

            // Channel affinity & subscriptions (25%)
            let isSub = snapshot.subscribedChannelIDs.contains(video.channelId)
            let chAffinity = snapshot.channelScores[video.channelId] ?? 0.5
            let channelRaw = min(1.0, (isSub ? 0.55 : 0.0) + (chAffinity * 0.65))
            let channelContribution = channelRaw * 0.25

            // Watch completion history & popularity signal (20%)
            let completionRatio = snapshot.completionByVideo[video.id]
            let completionRaw: Double
            if let completionRatio {
                completionRaw = completionRatio < 0.15 ? 0.1 : (completionRatio < 0.50 ? 0.45 : 0.85)
            } else if let likes = video.likeCount, video.viewCount >= 1000 {
                let ratio = Double(likes) / Double(video.viewCount)
                completionRaw = min(1.0, ratio / 0.08)
            } else if video.viewCount >= 100_000 {
                completionRaw = 0.58
            } else {
                completionRaw = 0.42
            }
            let completionContribution = completionRaw * 0.20

            // Freshness signal (10%)
            let freshnessRaw = freshnessScore(from: video.publishedText, isLive: video.isLive)
            let freshnessContribution = freshnessRaw * 0.10

            // Exploration signal (10%) — boosts genuinely novel topics / explore source
            let isExplore = (sourceLabel == "New topic exploration") || (globalSim < 0.06 && !isColdStart)
            let explorationRaw = isExplore ? 0.90 : (globalSim < 0.25 ? 0.55 : 0.20)
            let explorationContribution = explorationRaw * 0.10

            // Time-of-day context bonus (small tie-breaker)
            let timeBonus = timeSim * 0.08

            var total = topicContribution + channelContribution + completionContribution + freshnessContribution + explorationContribution + timeBonus

            var signals: [SignalContribution] = [
                SignalContribution(
                    name: "Topic & Match",
                    value: topicContribution,
                    detail: primaryTopic.isEmpty ? "General topic relevance" : "Matched taste around \"\(primaryTopic)\""
                ),
                SignalContribution(
                    name: "Channel & Subs",
                    value: channelContribution,
                    detail: isSub ? "From a channel you subscribe to" : String(format: "Channel affinity %.0f%%", chAffinity * 100)
                ),
                SignalContribution(
                    name: "Completion & Popularity",
                    value: completionContribution,
                    detail: completionRatio != nil
                        ? String(format: "Past watch %.0f%%", (completionRatio ?? 0) * 100)
                        : (video.viewCountText.isEmpty ? "Popularity baseline" : video.viewCountText)
                ),
                SignalContribution(
                    name: "Freshness",
                    value: freshnessContribution,
                    detail: video.isLive ? "Live right now" : (video.publishedText.isEmpty ? "Recent upload" : video.publishedText)
                ),
                SignalContribution(
                    name: "Exploration",
                    value: explorationContribution,
                    detail: isExplore ? "Introduces a fresh topic for variety" : "Balances familiar & new content"
                )
            ]

            if semanticSim > 0.05 && !languageFallback {
                signals.append(
                    SignalContribution(
                        name: "Semantic AI",
                        value: semanticSim * 0.15,
                        detail: "Apple NaturalLanguage similarity to recent watches"
                    )
                )
            }
            if timeBonus > 0.01 {
                signals.append(
                    SignalContribution(
                        name: "Time of Day",
                        value: timeBonus,
                        detail: "Matches your usual viewing pattern right now"
                    )
                )
            }

            // Post-sum penalties (applied after weighted score, per guide)
            var penaltyTotal = 0.0
            if let shown = snapshot.impressionCounts[video.id], shown >= 1 {
                let p = shown >= 3 ? -0.35 : (shown >= 2 ? -0.18 : -0.05)
                penaltyTotal += p
                signals.append(
                    SignalContribution(
                        name: "Repeat Impression",
                        value: p,
                        detail: "Shown \(shown)x before"
                    )
                )
            }

            var rejectHits = 0.0
            for tok in tokens {
                if let rw = snapshot.rejectionWeights[tok], rw >= 1.0 {
                    rejectHits += rw
                }
            }
            if rejectHits > 0 {
                let p = rejectHits >= 2.0 ? -0.40 : -0.20
                penaltyTotal += p
                signals.append(
                    SignalContribution(
                        name: "Skip / Not Interested",
                        value: p,
                        detail: "Similar topics were previously skipped or dismissed"
                    )
                )
            }

            total = max(0.01, total + penaltyTotal)
            signals.sort { abs($0.value) > abs($1.value) }

            let explanation = RecommendationExplanation(
                videoId: video.id,
                totalScore: total,
                sourceLabel: sourceLabel,
                signals: signals,
                languageFallback: languageFallback
            )
            return (RankedCandidate(video: video, explanation: explanation), primaryTopic)
        }

        // Persist newly cached embeddings gently without blocking.
        flushCacheIfDirty()

        // Stage 3: Diversify (max 1 per channel in top 10, avoid topic clumping)
        return diversify(scored)
    }

    private func diversify(_ scored: [(candidate: RankedCandidate, primaryTopic: String)]) -> [RankedCandidate] {
        var pool = scored.sorted { $0.candidate.explanation.totalScore > $1.candidate.explanation.totalScore }
        var result: [RankedCandidate] = []
        var channelCounts: [String: Int] = [:]
        var recentTopics: [String] = []

        while !pool.isEmpty {
            let isTopZone = result.count < 10
            let maxPerChannel = isTopZone ? 1 : 2

            if let pickIdx = pool.firstIndex(where: { item in
                let chID = item.candidate.video.channelId
                let chOK = chID.isEmpty || (channelCounts[chID] ?? 0) < maxPerChannel
                let topic = item.primaryTopic
                let topicClumped = !topic.isEmpty && recentTopics.suffix(2).allSatisfy { $0 == topic } && recentTopics.count >= 2
                return chOK && !topicClumped
            }) {
                let chosen = pool.remove(at: pickIdx)
                result.append(chosen.candidate)
                let chID = chosen.candidate.video.channelId
                if !chID.isEmpty {
                    channelCounts[chID] = (channelCounts[chID] ?? 0) + 1
                }
                if !chosen.primaryTopic.isEmpty {
                    recentTopics.append(chosen.primaryTopic)
                }
            } else {
                let fallback = pool.removeFirst()
                result.append(fallback.candidate)
            }
        }
        return result
    }

    // MARK: - Language Guard & Disk Embedding Cache

    private func isLikelyEnglish(_ text: String) -> Bool {
        guard !text.isEmpty else { return false }
        let recognizer = NLLanguageRecognizer()
        recognizer.processString(text)
        guard let dominant = recognizer.dominantLanguage else { return false }
        if dominant != .english { return false }
        let conf = recognizer.languageHypotheses(withMaximum: 2)[.english] ?? 0
        return conf >= 0.45
    }

    private func cachedVector(key: String, text: String, using embedding: NLEmbedding) -> [Double]? {
        if let existing = embeddingStore.vectors[key] {
            embeddingStore.updatedAt[key] = Date()
            return existing
        }
        guard let vec = embedding.vector(for: text), !vec.isEmpty else {
            return nil
        }
        embeddingStore.vectors[key] = vec
        embeddingStore.updatedAt[key] = Date()
        isDirty = true

        if embeddingStore.vectors.count > maxCachedEmbeddings {
            let sortedKeys = embeddingStore.updatedAt.sorted { $0.value < $1.value }
            let toRemove = sortedKeys.prefix(embeddingStore.vectors.count - (maxCachedEmbeddings * 3 / 4))
            for item in toRemove {
                embeddingStore.vectors.removeValue(forKey: item.key)
                embeddingStore.updatedAt.removeValue(forKey: item.key)
            }
        }
        return vec
    }

    private func ensureCacheLoaded() {
        guard !loadedFromDisk else { return }
        loadedFromDisk = true
        guard let data = try? Data(contentsOf: cacheFileURL),
              let decoded = try? JSONDecoder().decode(EmbeddingDiskEntry.self, from: data) else {
            return
        }
        embeddingStore = decoded
    }

    private func flushCacheIfDirty() {
        guard isDirty else { return }
        isDirty = false
        let snapshotData = try? JSONEncoder().encode(embeddingStore)
        let url = cacheFileURL
        guard let snapshotData else { return }
        Task.detached(priority: .utility) {
            try? snapshotData.write(to: url, options: [.atomic])
        }
    }

    // MARK: - Signal Helpers

    private func freshnessScore(from publishedText: String, isLive: Bool) -> Double {
        if isLive { return 1.0 }
        let lower = publishedText.lowercased()
        if lower.isEmpty { return 0.5 }
        let num = Double(lower.filter { $0.isNumber }) ?? 1.0
        if lower.contains("minute") || lower.contains("second") { return 0.98 }
        if lower.contains("hour") { return max(0.75, 0.95 - (num * 0.008)) }
        if lower.contains("day") { return max(0.50, 0.80 - (num * 0.04)) }
        if lower.contains("week") { return max(0.32, 0.52 - (num * 0.05)) }
        if lower.contains("month") { return max(0.16, 0.34 - (num * 0.02)) }
        if lower.contains("year") { return max(0.05, 0.16 - (num * 0.02)) }
        return 0.45
    }

    private func cosineSimilarity(_ a: [Double], _ b: [Double]) -> Double {
        guard a.count == b.count, !a.isEmpty else { return 0 }
        var dot = 0.0
        var magA = 0.0
        var magB = 0.0
        for i in 0..<a.count {
            dot += a[i] * b[i]
            magA += a[i] * a[i]
            magB += b[i] * b[i]
        }
        let denom = sqrt(magA) * sqrt(magB)
        return denom > 0 ? max(0.0, min(1.0, dot / denom)) : 0
    }

    private func extractTokens(from video: VideoItem) -> [String] {
        var tokens = tokenize(video.title)
        if !video.channelName.isEmpty {
            tokens.append(contentsOf: tokenize(video.channelName).prefix(2))
        }
        return Array(Set(tokens))
    }

    private func tokenize(_ text: String) -> [String] {
        text.lowercased()
            .components(separatedBy: CharacterSet.alphanumerics.inverted)
            .compactMap { raw in
                let w = raw.trimmingCharacters(in: .whitespaces)
                guard w.count >= 3, !stopWords.contains(w), !w.allSatisfy(\.isNumber) else { return nil }
                for suffix in ["tions", "tion", "ings", "ing", "ments", "ment", "ness", "ers", "ies", "ed", "es", "s"] {
                    if w.hasSuffix(suffix), w.count - suffix.count >= 3 {
                        return String(w.dropLast(suffix.count))
                    }
                }
                return w
            }
    }

    private func cosineLike(tokens: [String], vector: [String: Double], dfMap: [String: Int], docs: Double) -> Double {
        guard !tokens.isEmpty, !vector.isEmpty else { return 0 }
        var dot = 0.0
        for tok in tokens {
            guard let weight = vector[tok] else { continue }
            let df = Double(max(1, dfMap[tok] ?? 1))
            dot += weight * log(1.0 + docs / df)
        }
        let norm = sqrt(Double(tokens.count)) * max(1.0, sqrt(vector.values.reduce(0) { $0 + $1 * $1 }))
        return min(1.0, dot / norm)
    }
}

/// Progressive multi-source feed engine with explainable "Why this video?" breakdowns.
@MainActor
final class FlowFeedEngine {
    static let shared = FlowFeedEngine()

    private var explanations: [String: RecommendationExplanation] = [:]

    private let explorationTopics: [String] = [
        "science documentary",
        "engineering explained",
        "space astronomy",
        "world history essay",
        "design architecture",
        "nature wildlife 4k",
        "economics explained",
        "cinema video essay"
    ]

    private init() {}

    func explanation(for videoID: String) -> RecommendationExplanation? {
        explanations[videoID]
    }

    func immediateQueries(for category: HomeCategoryTab, store: LocalStore, neuro: FlowNeuroEngine) -> (queries: [String], label: String) {
        switch category {
        case .subs: return ([], "Subscriptions")
        case .music: return (["new music official audio 2026"], "Music")
        case .live: return (["live stream now"], "Live")
        case .podcasts: return (["full podcast interview episode"], "Podcasts")
        case .gaming: return (["gaming gameplay review 2026"], "Gaming")
        case .tech: return (["tech review iphone ai software"], "Tech")
        case .sports: return (["sports highlights match"], "Sports")
        case .home:
            if store.isIncognito {
                return (["trending videos", "popular science technology", "new music 2026"], "Incognito")
            }
            let cachedPlanned = HomeFeedCache.shared.plannedQueries()
            if store.settings.appleAIEnabled && !cachedPlanned.isEmpty {
                return (Array(cachedPlanned.prefix(4)), "Apple AI + Neuro")
            }
            let topTopics = neuro.topTopics.prefix(6).map(\.0)
            var queries: [String] = []
            if let firstSearch = store.recentSearches.first, !firstSearch.isEmpty {
                queries.append(firstSearch)
            }
            if topTopics.count >= 2 {
                queries.append("\(topTopics[0]) \(topTopics[1])")
                queries.append(contentsOf: topTopics.prefix(2))
            } else if let first = topTopics.first {
                queries.append(first)
                queries.append("\(first) new")
            } else {
                queries = ["trending videos", "popular technology science", "new music 2026"]
            }
            return (Array(queries.prefix(4)), "FlowNeuro")
        }
    }

    func streamFeed(
        for category: HomeCategoryTab,
        store: LocalStore,
        neuro: FlowNeuroEngine,
        isManualRefresh: Bool = false
    ) -> AsyncStream<HomeFeedUpdate> {
        let isIncognito = store.isIncognito
        let snapshot = neuro.rankSnapshot(subscribedChannelIDs: isIncognito ? [] : store.subscribedChannelIDs)
        let subscriptions = isIncognito ? [] : Array(store.subscriptions.shuffled().prefix(category == .subs ? 15 : 6))
        var planned = immediateQueries(for: category, store: store, neuro: neuro)
        if isManualRefresh && category == .home && !isIncognito {
            var rotated = Array(neuro.topTopics.shuffled().prefix(4).map(\.0))
            if rotated.count < 3 {
                rotated.append(contentsOf: explorationTopics.shuffled().prefix(2))
            }
            if !rotated.isEmpty {
                planned = (Array(rotated.prefix(4)), planned.label)
            }
        }
        let topTopics = isIncognito ? [] : neuro.topTopics.prefix(8).map(\.0)
        let recentTitles = isIncognito ? [] : Array(neuro.recentWatchedTitles.prefix(10))
        let shouldPlanNextRefresh = (!isIncognito && category == .home && store.settings.appleAIEnabled)

        // Pick 2 recent good watches (>= 50% completion) to pull related videos from
        let goodWatchIDs = isIncognito ? [] : store.history
            .filter { !$0.video.isShort && $0.completionRatio >= 0.50 }
            .prefix(isManualRefresh ? 8 : 2)
            .shuffled()
            .prefix(2)
            .map(\.video.id)

        // Pick 1 exploration topic not already dominating topTopics
        let explorePool = explorationTopics.filter { topic in
            !topTopics.contains(where: { topic.lowercased().contains($0.lowercased()) })
        }
        let exploreQuery = (isManualRefresh ? explorePool.randomElement() : explorePool.first)
            ?? explorationTopics.randomElement() ?? "science documentary"

        return AsyncStream { continuation in
            let work = Task {
                var gotSuccess = false
                var firstError: String?

                if category == .subs {
                    if !subscriptions.isEmpty {
                        var hydratedInfos: [ChannelInfo] = []
                        await withTaskGroup(of: (ChannelInfo?, [VideoItem]).self) { group in
                            for ch in subscriptions {
                                group.addTask {
                                    guard !Task.isCancelled else { return (nil, []) }
                                    let page = try? await InnerTubeService.shared.fetchChannel(channelId: ch.id, fallbackName: ch.name)
                                    return (page?.info, Array((page?.videos ?? []).prefix(4)))
                                }
                            }
                            for await (info, batch) in group {
                                guard !Task.isCancelled else { break }
                                if let info { hydratedInfos.append(info) }
                                if !batch.isEmpty {
                                    gotSuccess = true
                                    let ranked = await FeedRanker.shared.rankWithExplanations(
                                        candidates: batch,
                                        sourceLabel: "Subscriptions",
                                        snapshot: snapshot
                                    )
                                    self.storeExplanations(ranked)
                                    continuation.yield(.videosBatch(ranked.map(\.video), continuation: nil, source: "subs"))
                                }
                            }
                        }
                        if !hydratedInfos.isEmpty {
                            LocalStore.shared.updateChannelInfoBatch(hydratedInfos)
                        }
                    }
                    continuation.yield(.finished(hadAnySuccess: gotSuccess || subscriptions.isEmpty, errorMessage: gotSuccess ? nil : "Could not load subscriptions."))
                    continuation.finish()
                    return
                }

                if category == .home {
                    enum TaskOutcome: Sendable {
                        case ok
                        case failed(String)
                        case none
                    }

                    await withTaskGroup(of: TaskOutcome.self) { group in
                        // A) Browse / trending Home feed
                        group.addTask {
                            do {
                                let page = try await InnerTubeService.shared.fetchHomeFeedPage(topicQuery: nil, continuation: nil)
                                guard !Task.isCancelled else { return .none }
                                let ranked = await FeedRanker.shared.rankWithExplanations(
                                    candidates: page.videos.filter { !$0.isShort },
                                    sourceLabel: "Trending / Home",
                                    snapshot: snapshot
                                )
                                if !ranked.isEmpty {
                                    await self.storeExplanations(ranked)
                                    continuation.yield(.videosBatch(ranked.map(\.video), continuation: page.continuation, source: "browse"))
                                    return .ok
                                }
                                return .none
                            } catch {
                                return .failed(error.localizedDescription)
                            }
                        }

                        // B) Topic searches (from cached AI plan or FlowNeuro)
                        for q in planned.queries {
                            group.addTask {
                                guard !Task.isCancelled else { return .none }
                                do {
                                    let page = try await InnerTubeService.shared.fetchSearchPage(query: q, filter: .videos, continuation: nil)
                                    guard !Task.isCancelled else { return .none }
                                    let ranked = await FeedRanker.shared.rankWithExplanations(
                                        candidates: page.bundle.videos.filter { !$0.isShort },
                                        sourceLabel: "Topic: \(q)",
                                        snapshot: snapshot
                                    )
                                    if !ranked.isEmpty {
                                        await self.storeExplanations(ranked)
                                        continuation.yield(.videosBatch(ranked.map(\.video), continuation: page.continuation, source: "search"))
                                        return .ok
                                    }
                                    return .none
                                } catch {
                                    return .failed(error.localizedDescription)
                                }
                            }
                        }

                        // C) Related videos of recent good watches
                        for seedID in goodWatchIDs {
                            group.addTask {
                                guard !Task.isCancelled else { return .none }
                                guard let next = try? await InnerTubeService.shared.fetchWatchNext(videoId: seedID),
                                      !next.related.isEmpty else { return .none }
                                guard !Task.isCancelled else { return .none }
                                let ranked = await FeedRanker.shared.rankWithExplanations(
                                    candidates: next.related.filter { !$0.isShort }.prefix(10).map { $0 },
                                    sourceLabel: "Related to recent watch",
                                    snapshot: snapshot
                                )
                                if !ranked.isEmpty {
                                    await self.storeExplanations(ranked)
                                    continuation.yield(.videosBatch(ranked.map(\.video), continuation: nil, source: "related"))
                                    return .ok
                                }
                                return .none
                            }
                        }

                        // D) Small share of new/exploration topics
                        group.addTask {
                            guard !Task.isCancelled else { return .none }
                            guard let page = try? await InnerTubeService.shared.fetchSearchPage(query: exploreQuery, filter: .videos, continuation: nil),
                                  !page.bundle.videos.isEmpty else { return .none }
                            guard !Task.isCancelled else { return .none }
                            let ranked = await FeedRanker.shared.rankWithExplanations(
                                candidates: Array(page.bundle.videos.filter { !$0.isShort }.prefix(4)),
                                sourceLabel: "New topic exploration",
                                snapshot: snapshot
                            )
                            if !ranked.isEmpty {
                                await self.storeExplanations(ranked)
                                continuation.yield(.videosBatch(ranked.map(\.video), continuation: nil, source: "explore"))
                                return .ok
                            }
                            return .none
                        }

                        // E) Subscribed channels shelf
                        if !subscriptions.isEmpty {
                            group.addTask {
                                var subOk = false
                                var hydratedInfos: [ChannelInfo] = []
                                await withTaskGroup(of: (ChannelInfo?, [VideoItem]).self) { subGroup in
                                    for ch in subscriptions {
                                        subGroup.addTask {
                                            guard !Task.isCancelled else { return (nil, []) }
                                            let page = try? await InnerTubeService.shared.fetchChannel(channelId: ch.id, fallbackName: ch.name)
                                            return (page?.info, Array((page?.videos ?? []).prefix(3)))
                                        }
                                    }
                                    for await (info, batch) in subGroup {
                                        guard !Task.isCancelled else { break }
                                        if let info { hydratedInfos.append(info) }
                                        if !batch.isEmpty {
                                            subOk = true
                                            let ranked = await FeedRanker.shared.rankWithExplanations(
                                                candidates: batch,
                                                sourceLabel: "Subscriptions",
                                                snapshot: snapshot
                                            )
                                            await self.storeExplanations(ranked)
                                            let vids = ranked.map(\.video)
                                            continuation.yield(.subscriptionShelfBatch(vids))
                                            continuation.yield(.videosBatch(vids, continuation: nil, source: "subs"))
                                        }
                                    }
                                }
                                if !hydratedInfos.isEmpty {
                                    await LocalStore.shared.updateChannelInfoBatch(hydratedInfos)
                                }
                                return subOk ? .ok : .none
                            }
                        }

                        // F) Shorts shelf
                        group.addTask {
                            guard !Task.isCancelled else { return .none }
                            var shortPool = [
                                "trending shorts", "#shorts viral", "#shorts comedy",
                                "#shorts tech", "#shorts music", "#shorts science",
                                "#shorts gaming", "#shorts facts", "#shorts food"
                            ]
                            if !isIncognito, let topTopic = topTopics.randomElement() {
                                shortPool.append("\(topTopic) #shorts")
                            }
                            let shortsQuery = isManualRefresh
                                ? (shortPool.randomElement() ?? "trending shorts")
                                : (shortPool.randomElement() ?? "trending shorts")
                            if let shorts = try? await InnerTubeService.shared.fetchShortsFeed(query: shortsQuery, rotatePool: true), !shorts.isEmpty {
                                guard !Task.isCancelled else { return .none }
                                let items = Array(shorts.shuffled().prefix(10))
                                continuation.yield(.shortsBatch(items))
                            }
                            return .none
                        }

                        for await outcome in group {
                            switch outcome {
                            case .ok:
                                gotSuccess = true
                            case .failed(let message):
                                if firstError == nil { firstError = message }
                            case .none:
                                break
                            }
                        }
                    }

                    if shouldPlanNextRefresh && !Task.isCancelled {
                        Task.detached(priority: .utility) {
                            await FlowFeedEngine.planQueriesForNextRefresh(topics: topTopics, titles: recentTitles)
                        }
                    }
                } else {
                    let filter: SearchFilter = (category == .music) ? .music : .videos
                    let query = planned.queries.first ?? category.rawValue
                    do {
                        let page = try await InnerTubeService.shared.fetchSearchPage(query: query, filter: filter, continuation: nil)
                        guard !Task.isCancelled else {
                            continuation.finish()
                            return
                        }
                        var items = page.bundle.videos
                        if category == .live {
                            items.sort { ($0.isLive ? 1 : 0) > ($1.isLive ? 1 : 0) }
                        } else {
                            let ranked = await FeedRanker.shared.rankWithExplanations(
                                candidates: items,
                                sourceLabel: category.rawValue,
                                snapshot: snapshot
                            )
                            self.storeExplanations(ranked)
                            items = ranked.map(\.video)
                        }
                        if !items.isEmpty {
                            gotSuccess = true
                            continuation.yield(.videosBatch(items, continuation: page.continuation, source: category.rawValue))
                        }
                    } catch {
                        firstError = error.localizedDescription
                    }
                }

                continuation.yield(.finished(hadAnySuccess: gotSuccess, errorMessage: gotSuccess ? nil : (firstError ?? "No videos returned.")))
                continuation.finish()
            }

            continuation.onTermination = { _ in
                work.cancel()
            }
        }
    }

    func loadMore(
        category: HomeCategoryTab,
        token: String?,
        pageNumber: Int,
        store: LocalStore,
        neuro: FlowNeuroEngine
    ) async -> (videos: [VideoItem], nextToken: String?) {
        let snapshot = neuro.rankSnapshot(subscribedChannelIDs: store.subscribedChannelIDs)

        // 1) Try native InnerTube continuation token first.
        if let token, !token.isEmpty {
            do {
                if category == .home {
                    let page = try await InnerTubeService.shared.fetchHomeFeedPage(topicQuery: nil, continuation: token)
                    let ranked = await FeedRanker.shared.rankWithExplanations(
                        candidates: page.videos.filter { !$0.isShort },
                        sourceLabel: "More videos",
                        snapshot: snapshot
                    )
                    if !ranked.isEmpty {
                        storeExplanations(ranked)
                        return (ranked.map(\.video), page.continuation)
                    }
                } else if category != .subs {
                    let filter: SearchFilter = (category == .music) ? .music : .videos
                    let page = try await InnerTubeService.shared.fetchSearchPage(query: "", filter: filter, continuation: token)
                    let ranked = await FeedRanker.shared.rankWithExplanations(
                        candidates: page.bundle.videos,
                        sourceLabel: category.rawValue,
                        snapshot: snapshot
                    )
                    if !ranked.isEmpty {
                        storeExplanations(ranked)
                        return (ranked.map(\.video), page.continuation)
                    }
                }
            } catch {
                // Fall through cleanly to query-rotation infinite paging below.
            }
        }

        // 2) Infinite fallback: rotate through personalized topics, recent searches, subs & exploration.
        let fallbackQueries = buildInfiniteFallbackQueries(for: category, store: store, neuro: neuro)
        guard !fallbackQueries.isEmpty else { return ([], nil) }
        let query = fallbackQueries[pageNumber % fallbackQueries.count]
        let filter: SearchFilter = (category == .music) ? .music : .videos

        do {
            let page = try await InnerTubeService.shared.fetchSearchPage(query: query, filter: filter, continuation: nil)
            let raw = (category == .home) ? page.bundle.videos.filter { !$0.isShort } : page.bundle.videos
            let ranked = await FeedRanker.shared.rankWithExplanations(
                candidates: raw,
                sourceLabel: category == .home ? "Topic: \(query)" : category.rawValue,
                snapshot: snapshot
            )
            storeExplanations(ranked)
            return (ranked.map(\.video), page.continuation)
        } catch {
            return ([], nil)
        }
    }

    private func buildInfiniteFallbackQueries(for category: HomeCategoryTab, store: LocalStore, neuro: FlowNeuroEngine) -> [String] {
        switch category {
        case .subs:
            return store.subscriptions.map { $0.name }.filter { !$0.isEmpty }
        case .music:
            return ["top music hits 2026", "indie pop official audio", "hip hop new releases", "electronic chill music", "rock classics official", "acoustic live sessions"]
        case .live:
            return ["live stream now", "live news 24/7", "lofi live radio", "gaming live stream", "music live stream"]
        case .podcasts:
            return ["full podcast episode", "interview podcast 2026", "tech podcast", "science podcast", "history podcast"]
        case .gaming:
            return ["gaming gameplay 2026", "video game review", "esports highlights", "indie game showcase", "speedrun world record"]
        case .tech:
            return ["tech review 2026", "iphone ios tips", "ai news explained", "software engineering", "hardware teardown"]
        case .sports:
            return ["sports highlights", "football highlights", "basketball highlights", "formula 1 highlights", "tennis highlights"]
        case .home:
            var pool: [String] = []
            pool.append(contentsOf: HomeFeedCache.shared.plannedQueries())
            pool.append(contentsOf: neuro.topTopics.prefix(12).map { "\($0.0) new" })
            pool.append(contentsOf: store.recentSearches.prefix(8))
            pool.append(contentsOf: explorationTopics)
            pool.append(contentsOf: ["documentary full", "popular videos today", "how it works explained", "deep dive video essay", "behind the scenes"])
            var seen = Set<String>()
            return pool.filter { !$0.trimmingCharacters(in: .whitespaces).isEmpty && seen.insert($0.lowercased()).inserted }
        }
    }

    private func storeExplanations(_ ranked: [RankedCandidate]) {
        for item in ranked {
            explanations[item.video.id] = item.explanation
        }
        if explanations.count > 500 {
            explanations.removeAll(keepingCapacity: true)
            for item in ranked {
                explanations[item.video.id] = item.explanation
            }
        }
    }

    nonisolated private static func planQueriesForNextRefresh(topics: [String], titles: [String]) async {
        guard !topics.isEmpty || !titles.isEmpty else { return }
        #if canImport(FoundationModels)
        if #available(iOS 26.0, *) {
            let model = SystemLanguageModel.default
            guard model.isAvailable else { return }
            let prompt = """
            Based on these YouTube watch topics: \(topics.joined(separator: ", "))
            And recent watched titles: \(titles.joined(separator: " | "))
            Output exactly 4 short YouTube search queries (one per line, no numbering, no quotes) that discover fresh related videos matching the viewer's taste while adding variety.
            """
            do {
                let session = LanguageModelSession()
                let response = try await session.respond(to: prompt)
                let lines = response.content
                    .components(separatedBy: .newlines)
                    .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
                    .filter { !$0.isEmpty && $0.count <= 60 }
                if !lines.isEmpty {
                    HomeFeedCache.shared.savePlannedQueries(Array(lines.prefix(4)))
                }
            } catch {
                // Keep previous cached queries silently.
            }
        }
        #endif
    }
}
