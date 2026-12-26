import Foundation
import NaturalLanguage
#if canImport(FoundationModels)
import FoundationModels
#endif

struct HomeFeedResult {
    var videos: [VideoItem]
    var shorts: [VideoItem]
    var subscriptionShelf: [VideoItem]
    var topicLabel: String?
    var engineLabel: String
}

/// YouTube-inspired multi-source feed engine combining:
/// 1) FlowNeuroEngine (vector weights, EMA channel affinity, time buckets, diversity)
/// 2) Apple `NaturalLanguage` sentence embeddings (semantic similarity on all iPhones)
/// 3) Apple `FoundationModels` on-device LLM query planner (iOS 26+/27 when available)
@MainActor
final class FlowFeedEngine {
    static let shared = FlowFeedEngine()

    private init() {}

    func buildFeed(for category: HomeCategoryTab, store: LocalStore, neuro: FlowNeuroEngine) async throws -> HomeFeedResult {
        switch category {
        case .subs:
            let videos = await fetchSubscriptionsFeed(store: store)
            return HomeFeedResult(videos: videos, shorts: [], subscriptionShelf: [], topicLabel: nil, engineLabel: "Subscriptions")

        case .music:
            let bundle = try await InnerTubeService.shared.search(query: "new music official audio 2026", filter: .music)
            let ranked = rankWithSemanticAI(candidates: bundle.videos, store: store, neuro: neuro)
            return HomeFeedResult(videos: ranked, shorts: [], subscriptionShelf: [], topicLabel: nil, engineLabel: "Music")

        case .live:
            let bundle = try await InnerTubeService.shared.search(query: "live stream now", filter: .videos)
            let liveFirst = bundle.videos.sorted { ($0.isLive ? 1 : 0) > ($1.isLive ? 1 : 0) }
            return HomeFeedResult(videos: liveFirst, shorts: [], subscriptionShelf: [], topicLabel: nil, engineLabel: "Live")

        case .podcasts:
            let bundle = try await InnerTubeService.shared.search(query: "full podcast interview episode", filter: .videos)
            let ranked = rankWithSemanticAI(candidates: bundle.videos, store: store, neuro: neuro)
            return HomeFeedResult(videos: ranked, shorts: [], subscriptionShelf: [], topicLabel: nil, engineLabel: "Podcasts")

        case .gaming:
            let bundle = try await InnerTubeService.shared.search(query: "gaming gameplay review 2026", filter: .videos)
            let ranked = rankWithSemanticAI(candidates: bundle.videos, store: store, neuro: neuro)
            return HomeFeedResult(videos: ranked, shorts: [], subscriptionShelf: [], topicLabel: nil, engineLabel: "Gaming")

        case .tech:
            let bundle = try await InnerTubeService.shared.search(query: "tech review iphone ai software", filter: .videos)
            let ranked = rankWithSemanticAI(candidates: bundle.videos, store: store, neuro: neuro)
            return HomeFeedResult(videos: ranked, shorts: [], subscriptionShelf: [], topicLabel: nil, engineLabel: "Tech")

        case .sports:
            let bundle = try await InnerTubeService.shared.search(query: "sports highlights match", filter: .videos)
            let ranked = rankWithSemanticAI(candidates: bundle.videos, store: store, neuro: neuro)
            return HomeFeedResult(videos: ranked, shorts: [], subscriptionShelf: [], topicLabel: nil, engineLabel: "Sports")

        case .home:
            return try await buildPersonalizedHome(store: store, neuro: neuro)
        }
    }

    private func buildPersonalizedHome(store: LocalStore, neuro: FlowNeuroEngine) async throws -> HomeFeedResult {
        let aiResult = await generateDiscoveryQueries(store: store, neuro: neuro, useAppleAI: store.settings.appleAIEnabled)
        var collected: [VideoItem] = []
        var subShelf: [VideoItem] = []
        var seen = Set<String>()

        async let shortsTask = try? InnerTubeService.shared.fetchShortsFeed()
        async let homeBrowseTask = try? InnerTubeService.shared.fetchHomeFeed(topicQuery: nil)

        // 1) Personalized queries built from imported watch history, search history & learned topics
        await withTaskGroup(of: [VideoItem].self) { group in
            for query in aiResult.queries.prefix(5) {
                group.addTask {
                    let res = try? await InnerTubeService.shared.search(query: query, filter: .videos)
                    return Array((res?.videos ?? []).prefix(10))
                }
            }
            for await batch in group {
                for v in batch where seen.insert(v.id).inserted {
                    collected.append(v)
                }
            }
        }

        // 2) Pull latest uploads directly from imported/local subscriptions
        if !store.subscriptions.isEmpty {
            let sampleSubs = Array(store.subscriptions.shuffled().prefix(6))
            await withTaskGroup(of: [VideoItem].self) { group in
                for ch in sampleSubs {
                    group.addTask {
                        let page = try? await InnerTubeService.shared.fetchChannel(channelId: ch.id, fallbackName: ch.name)
                        return Array((page?.videos ?? []).prefix(3))
                    }
                }
                for await batch in group {
                    for v in batch where seen.insert(v.id).inserted {
                        subShelf.append(v)
                        collected.append(v)
                    }
                }
            }
        }

        if let browse = await homeBrowseTask {
            for v in browse where seen.insert(v.id).inserted {
                collected.append(v)
            }
        }

        let ranked = rankWithSemanticAI(
            candidates: collected.filter { !$0.isShort },
            store: store,
            neuro: neuro
        )
        let shorts = (await shortsTask) ?? []
        neuro.recordImpressions(ranked.prefix(15).map(\.id))

        let topTopic = neuro.topTopics.first?.0.capitalized
        return HomeFeedResult(
            videos: ranked,
            shorts: Array(shorts.prefix(10)),
            subscriptionShelf: Array(subShelf.prefix(10)),
            topicLabel: topTopic,
            engineLabel: aiResult.label
        )
    }

    private func fetchSubscriptionsFeed(store: LocalStore) async -> [VideoItem] {
        guard !store.subscriptions.isEmpty else { return [] }
        var collected: [VideoItem] = []
        let targets = Array(store.subscriptions.prefix(15))
        await withTaskGroup(of: [VideoItem].self) { group in
            for ch in targets {
                group.addTask {
                    let page = try? await InnerTubeService.shared.fetchChannel(channelId: ch.id, fallbackName: ch.name)
                    return Array((page?.videos ?? []).prefix(4))
                }
            }
            for await batch in group {
                collected.append(contentsOf: batch)
            }
        }
        var seen = Set<String>()
        return collected.filter { seen.insert($0.id).inserted }
    }

    // MARK: - Apple On-Device AI Query Planning (FoundationModels -> Neuro fallback)

    private func generateDiscoveryQueries(store: LocalStore, neuro: FlowNeuroEngine, useAppleAI: Bool) async -> (queries: [String], label: String) {
        let topTopics = neuro.topTopics.prefix(8).map(\.0)
        let recentTitles = neuro.recentWatchedTitles.prefix(10)
        let recentSearches = Array(store.recentSearches.prefix(4))

        if useAppleAI, let aiQueries = await generateWithFoundationModels(topics: topTopics, titles: Array(recentTitles)), !aiQueries.isEmpty {
            return (aiQueries + recentSearches.prefix(1), "Apple AI + Neuro")
        }

        var fallback: [String] = []
        if let firstSearch = recentSearches.first {
            fallback.append(firstSearch)
        }
        if topTopics.count >= 2 {
            fallback.append("\(topTopics[0]) \(topTopics[1])")
            for t in topTopics.prefix(3) {
                fallback.append(t)
            }
        } else if let first = topTopics.first {
            fallback.append(first)
            fallback.append("\(first) new")
        } else {
            fallback = ["trending videos", "popular technology science", "best music 2026"]
        }
        return (Array(fallback.prefix(5)), "FlowNeuro")
    }

    private func generateWithFoundationModels(topics: [String], titles: [String]) async -> [String]? {
        guard !topics.isEmpty || !titles.isEmpty else { return nil }
        #if canImport(FoundationModels)
        if #available(iOS 26.0, *) {
            let model = SystemLanguageModel.default
            guard model.isAvailable else { return nil }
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
                return lines.isEmpty ? nil : Array(lines.prefix(4))
            } catch {
                return nil
            }
        }
        #endif
        return nil
    }

    // MARK: - Semantic Similarity Ranking (Apple NaturalLanguage + FlowNeuroEngine)

    private func rankWithSemanticAI(candidates: [VideoItem], store: LocalStore, neuro: FlowNeuroEngine) -> [VideoItem] {
        let neuroRanked = neuro.rank(candidates: candidates, subscribedChannelIDs: store.subscribedChannelIDs)
        guard store.settings.appleAIEnabled else { return neuroRanked }

        let anchorTitles = Array(neuro.recentWatchedTitles.prefix(6))
        guard !anchorTitles.isEmpty,
              let embedding = NLEmbedding.sentenceEmbedding(for: .english) else {
            return neuroRanked
        }

        // Blend FlowNeuro rank with Apple on-device semantic similarity boost.
        let scored = neuroRanked.enumerated().map { idx, video -> (VideoItem, Double) in
            let neuroScore = max(0.0, 1.0 - (Double(idx) / Double(max(1, neuroRanked.count))))
            var bestSim: Double = 0
            for anchor in anchorTitles {
                let dist = embedding.distance(between: video.title, and: anchor, distanceType: .cosine)
                if dist.isFinite {
                    let sim = max(0.0, 1.0 - dist)
                    if sim > bestSim { bestSim = sim }
                }
            }
            let combined = (neuroScore * 0.72) + (bestSim * 0.28)
            return (video, combined)
        }
        return scored.sorted { $0.1 > $1.1 }.map(\.0)
    }
}
