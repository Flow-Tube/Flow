import Foundation
import Combine

/// On-device recommendation engine ported from Flow Android's `FlowNeuroEngine` (`NeuroScoring.kt`).
/// Credit: Flow Android Client (https://github.com/Flow-Tube/Flow) — GPL-3.0.
@MainActor
final class FlowNeuroEngine: ObservableObject {
    static let shared = FlowNeuroEngine()

    // MARK: - Exact Flow NeuroScoring Constants

    private enum Const {
        static let subscriptionBoost: Double = 0.15
        static let channelEMAAlpha: Double = 0.05
        static let dislikeChannelFactor: Double = 0.5
        static let neutralChannelScore: Double = 0.5
        static let notInterestedChannelFloor: Double = 0.20
        static let coldStartThreshold: Int = 30
        static let engagementRateBaseline: Double = 0.05
        static let engagementMaxBoost: Double = 0.05
        static let serendipityBonus: Double = 0.10
        static let curiosityGapBonus: Double = 0.10
        static let watchedPenaltyFull: Double = 0.02
        static let watchedPenaltyHalf: Double = 0.30
        static let watchedPenaltySampled: Double = 0.70
        static let impressionPenaltyHeavy: Double = 0.05
        static let impressionPenaltyMedium: Double = 0.30
        static let impressionPenaltyLight: Double = 0.85
        static let shortsLearningPenalty: Double = 0.01
        static let notInterestedGlobalRate: Double = -0.35
        static let notInterestedTimeRate: Double = -0.25
        static let rejectionHalfLifeDays: Double = 30.0
        static let maxSuppressedVideos: Int = 5000
        static let maxSuppressedChannels: Int = 100
        static let maxChannelScores: Int = 500
    }

    enum TimeBucket: String, Codable, CaseIterable {
        case weekdayMorning
        case weekdayAfternoon
        case weekdayEvening
        case weekdayNight
        case weekendMorning
        case weekendAfternoon
        case weekendEvening
        case weekendNight

        var displayName: String {
            switch self {
            case .weekdayMorning: return "Weekday Morning"
            case .weekdayAfternoon: return "Weekday Afternoon"
            case .weekdayEvening: return "Weekday Evening"
            case .weekdayNight: return "Weekday Night"
            case .weekendMorning: return "Weekend Morning"
            case .weekendAfternoon: return "Weekend Afternoon"
            case .weekendEvening: return "Weekend Evening"
            case .weekendNight: return "Weekend Night"
            }
        }

        static func current(date: Date = Date()) -> TimeBucket {
            let cal = Calendar.current
            let weekday = cal.component(.weekday, from: date)
            let hour = cal.component(.hour, from: date)
            let isWeekend = (weekday == 1 || weekday == 7)
            switch (isWeekend, hour) {
            case (false, 5..<12): return .weekdayMorning
            case (false, 12..<17): return .weekdayAfternoon
            case (false, 17..<22): return .weekdayEvening
            case (false, _): return .weekdayNight
            case (true, 5..<12): return .weekendMorning
            case (true, 12..<17): return .weekendAfternoon
            case (true, 17..<22): return .weekendEvening
            case (true, _): return .weekendNight
            }
        }
    }

    struct BrainState: Codable {
        var globalTopics: [String: Double] = [:]
        var bucketTopics: [String: [String: Double]] = [:]
        var channelScores: [String: Double] = [:]
        var channelNames: [String: String] = [:]
        var documentFrequency: [String: Int] = [:]
        var totalInteractions: Int = 0
        var totalDocuments: Int = 0
        var suppressedVideoIDs: [String] = []
        var suppressedChannelIDs: [String] = []
        var impressionCounts: [String: Int] = [:]
        var completionByVideo: [String: Double] = [:]
        var rejectionWeights: [String: Double] = [:]
        var lastRejectionDate: Date = Date()
        var sessionTopics: [String] = []
    }

    @Published private(set) var state = BrainState()

    private let stopWords: Set<String> = [
        "the", "and", "for", "with", "that", "this", "from", "you", "your", "are", "was", "were",
        "have", "has", "had", "not", "but", "what", "all", "can", "will", "just", "more", "how",
        "why", "who", "when", "where", "new", "official", "video", "audio", "music", "live", "full",
        "hd", "4k", "ft", "feat", "vs", "part", "ep", "episode", "out", "now", "about", "into",
        "over", "after", "only", "very", "best", "top", "most", "make", "made", "one", "two"
    ]

    private var activeProfileId: String = FlowProfile.defaultID

    private var fileURL: URL {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first!
            .appendingPathComponent("FlowData", isDirectory: true)
        let dir = activeProfileId == FlowProfile.defaultID
            ? base
            : base.appendingPathComponent("profiles", isDirectory: true)
                .appendingPathComponent(activeProfileId, isDirectory: true)
        if !FileManager.default.fileExists(atPath: dir.path) {
            try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        }
        return dir.appendingPathComponent("neuro_brain.json")
    }

    private init() {
        load()
    }

    func switchToProfile(id: String, saveCurrent: Bool = true) {
        guard id != activeProfileId else { return }
        if saveCurrent {
            save()
        }
        activeProfileId = id
        state = BrainState()
        load()
    }

    // MARK: - Learning Signals

    func recordWatch(video: VideoItem, completionRatio: Double) {
        guard LocalStore.shared.settings.neuroEnabled, !LocalStore.shared.isIncognito else { return }
        let weightScale = video.isShort ? Const.shortsLearningPenalty * 15.0 : 1.0
        let reward = max(0.05, min(1.0, completionRatio)) * weightScale
        let tokens = extractTokens(from: video)
        updateVectors(tokens: tokens, delta: reward)
        updateChannel(id: video.channelId, name: video.channelName, target: 0.65 + (0.35 * completionRatio))
        state.completionByVideo[video.id] = max(state.completionByVideo[video.id] ?? 0, completionRatio)
        state.totalInteractions += 1
        state.sessionTopics.append(contentsOf: tokens.prefix(4))
        if state.sessionTopics.count > 50 {
            state.sessionTopics = Array(state.sessionTopics.suffix(50))
        }
        save()
    }

    func recordLike(video: VideoItem) {
        guard LocalStore.shared.settings.neuroEnabled, !LocalStore.shared.isIncognito else { return }
        updateVectors(tokens: extractTokens(from: video), delta: 0.55)
        updateChannel(id: video.channelId, name: video.channelName, target: 0.95)
        state.totalInteractions += 1
        save()
    }

    /// Soft negative signal when a viewer skips out of a video within the first seconds.
    func recordEarlySkip(video: VideoItem, watchedSeconds: Double) {
        guard LocalStore.shared.settings.neuroEnabled, !LocalStore.shared.isIncognito, !video.isMusic, !video.isShort else { return }
        guard watchedSeconds >= 2 && watchedSeconds < 20 else { return }
        let tokens = extractTokens(from: video)
        updateVectors(tokens: tokens, delta: -0.08, bucketDelta: -0.06)
        if !video.channelId.isEmpty {
            let current = state.channelScores[video.channelId] ?? Const.neutralChannelScore
            state.channelScores[video.channelId] = max(Const.notInterestedChannelFloor, current * 0.94)
            state.channelNames[video.channelId] = video.channelName
        }
        state.totalInteractions += 1
        save()
    }

    func recordSearch(query: String) {
        guard LocalStore.shared.settings.neuroEnabled, !LocalStore.shared.isIncognito else { return }
        let tokens = tokenize(query)
        updateVectors(tokens: tokens, delta: 0.25)
        save()
    }

    /// Batch-learns from an entire imported YouTube watch history in one disk write.
    /// Applies recency decay so older watches still shape taste without drowning recent interests.
    func recordBatchWatches(_ entries: [(video: VideoItem, date: Date)]) {
        guard !entries.isEmpty, !LocalStore.shared.isIncognito else { return }
        let now = Date()
        for (idx, item) in entries.enumerated() {
            let ageDays = max(0, now.timeIntervalSince(item.date) / 86400.0)
            let recencyWeight = max(0.18, exp(-ageDays / 180.0))
            let weightScale = item.video.isShort ? 0.25 : 1.0
            let delta = 0.65 * recencyWeight * weightScale
            let tokens = extractTokens(from: item.video)
            updateVectors(tokens: tokens, delta: delta, bucketDate: item.date)
            if !item.video.channelId.isEmpty {
                updateChannel(id: item.video.channelId, name: item.video.channelName, target: 0.65 + (0.25 * recencyWeight))
            }
            if idx < 1500 {
                state.completionByVideo[item.video.id] = max(state.completionByVideo[item.video.id] ?? 0, 0.75)
            }
            state.totalInteractions += 1
        }
        state.sessionTopics = entries.prefix(15).flatMap { extractTokens(from: $0.video).prefix(3) }
        save()
    }

    /// Batch-learns from an entire imported YouTube search history in one disk write.
    func recordBatchSearches(_ queries: [String]) {
        guard !queries.isEmpty, !LocalStore.shared.isIncognito else { return }
        for query in queries {
            let tokens = tokenize(query)
            updateVectors(tokens: tokens, delta: 0.22)
        }
        save()
    }

    var recentWatchedTitles: [String] {
        LocalStore.shared.history.prefix(25).map(\.video.title)
    }

    /// Pure Sendable snapshot so ranking & embeddings run completely off the main actor.
    struct RankSnapshot: Sendable {
        let globalTopics: [String: Double]
        let bucketTopics: [String: Double]
        let channelScores: [String: Double]
        let documentFrequency: [String: Int]
        let totalInteractions: Int
        let totalDocuments: Int
        let suppressedVideoIDs: Set<String>
        let suppressedChannelIDs: Set<String>
        let impressionCounts: [String: Int]
        let completionByVideo: [String: Double]
        let rejectionWeights: [String: Double]
        let recentSessionTopics: Set<String>
        let subscribedChannelIDs: Set<String>
        let recentWatchedTitles: [String]
        let neuroEnabled: Bool
        let appleAIEnabled: Bool
    }

    func rankSnapshot(subscribedChannelIDs: Set<String>) -> RankSnapshot {
        decayRejectionsIfNeeded()
        let bucketKey = TimeBucket.current().rawValue
        let settings = LocalStore.shared.settings
        return RankSnapshot(
            globalTopics: state.globalTopics,
            bucketTopics: state.bucketTopics[bucketKey] ?? [:],
            channelScores: state.channelScores,
            documentFrequency: state.documentFrequency,
            totalInteractions: state.totalInteractions,
            totalDocuments: state.totalDocuments,
            suppressedVideoIDs: Set(state.suppressedVideoIDs),
            suppressedChannelIDs: Set(state.suppressedChannelIDs),
            impressionCounts: state.impressionCounts,
            completionByVideo: state.completionByVideo,
            rejectionWeights: state.rejectionWeights,
            recentSessionTopics: Set(state.sessionTopics.suffix(12)),
            subscribedChannelIDs: subscribedChannelIDs,
            recentWatchedTitles: Array(recentWatchedTitles.prefix(6)),
            neuroEnabled: settings.neuroEnabled,
            appleAIEnabled: settings.appleAIEnabled
        )
    }

    func isSuppressed(videoId: String, channelId: String) -> Bool {
        state.suppressedVideoIDs.contains(videoId) || (!channelId.isEmpty && state.suppressedChannelIDs.contains(channelId))
    }

    func recordNotInterested(video: VideoItem) {
        guard !LocalStore.shared.isIncognito else { return }
        let tokens = extractTokens(from: video)
        updateVectors(tokens: tokens, delta: Const.notInterestedGlobalRate, bucketDelta: Const.notInterestedTimeRate)
        if !video.channelId.isEmpty {
            let current = state.channelScores[video.channelId] ?? Const.neutralChannelScore
            state.channelScores[video.channelId] = max(Const.notInterestedChannelFloor, current * Const.dislikeChannelFactor)
            state.channelNames[video.channelId] = video.channelName
        }
        for tok in tokens.prefix(2) {
            state.rejectionWeights[tok] = (state.rejectionWeights[tok] ?? 0) + 1.0
        }
        state.lastRejectionDate = Date()
        if !state.suppressedVideoIDs.contains(video.id) {
            state.suppressedVideoIDs.append(video.id)
            if state.suppressedVideoIDs.count > Const.maxSuppressedVideos {
                state.suppressedVideoIDs.removeFirst(state.suppressedVideoIDs.count - Const.maxSuppressedVideos)
            }
        }
        save()
    }

    func blockChannel(channelId: String, name: String) {
        guard !channelId.isEmpty, !LocalStore.shared.isIncognito else { return }
        if !state.suppressedChannelIDs.contains(channelId) {
            state.suppressedChannelIDs.append(channelId)
            if state.suppressedChannelIDs.count > Const.maxSuppressedChannels {
                state.suppressedChannelIDs.removeFirst(state.suppressedChannelIDs.count - Const.maxSuppressedChannels)
            }
        }
        state.channelScores[channelId] = 0.0
        state.channelNames[channelId] = name
        save()
    }

    func recordImpressions(_ videoIDs: [String]) {
        guard !LocalStore.shared.isIncognito else { return }
        for id in videoIDs {
            state.impressionCounts[id] = (state.impressionCounts[id] ?? 0) + 1
        }
        if state.impressionCounts.count > 1000 {
            let sorted = state.impressionCounts.sorted { $0.value > $1.value }.prefix(500)
            state.impressionCounts = Dictionary(uniqueKeysWithValues: sorted.map { ($0.key, $0.value) })
        }
    }

    // MARK: - Ranking

    func rank(candidates: [VideoItem], subscribedChannelIDs: Set<String>) -> [VideoItem] {
        guard LocalStore.shared.settings.neuroEnabled else { return candidates }
        decayRejectionsIfNeeded()

        let suppressedVideos = Set(state.suppressedVideoIDs)
        let suppressedChannels = Set(state.suppressedChannelIDs)
        let bucketKey = TimeBucket.current().rawValue
        let bucketVector = state.bucketTopics[bucketKey] ?? [:]
        let isColdStart = state.totalInteractions < Const.coldStartThreshold

        let filtered = candidates.filter {
            !suppressedVideos.contains($0.id) && !suppressedChannels.contains($0.channelId)
        }

        let scored: [(VideoItem, Double)] = filtered.map { video in
            let tokens = extractTokens(from: video)
            let globalSim = cosineLikeScore(tokens: tokens, vector: state.globalTopics)
            let timeSim = cosineLikeScore(tokens: tokens, vector: bucketVector)
            var score = isColdStart ? 0.5 + (0.3 * globalSim) : (0.65 * globalSim) + (0.35 * timeSim)

            // Subscription boost
            if subscribedChannelIDs.contains(video.channelId) {
                score += Const.subscriptionBoost
            }

            // Channel EMA affinity
            let chScore = state.channelScores[video.channelId] ?? Const.neutralChannelScore
            score *= (0.6 + 0.8 * chScore)

            // Engagement boost when available
            if let likes = video.likeCount, video.viewCount >= 1000 {
                let ratio = Double(likes) / Double(video.viewCount)
                if ratio > Const.engagementRateBaseline {
                    score += min(Const.engagementMaxBoost, (ratio - Const.engagementRateBaseline) * 0.5)
                }
            }

            // Topic boredom penalty (avoid collapsing into 1-2 topics in a session)
            let recentSet = Set(state.sessionTopics.suffix(12))
            let overlap = tokens.filter { recentSet.contains($0) }.count
            if overlap >= 3 {
                score *= 0.82
            } else if globalSim > 0.05 && globalSim < 0.28 {
                // Curiosity gap bonus
                score += Const.curiosityGapBonus * 0.5
            } else if globalSim < 0.02 && !isColdStart {
                // Small serendipity slot bonus
                score += Const.serendipityBonus * 0.25
            }

            // Rejection pattern memory
            for tok in tokens {
                if let rw = state.rejectionWeights[tok], rw >= 1.0 {
                    score *= (rw >= 2.0 ? 0.20 : 0.50)
                }
            }

            // Watched penalty
            if let ratio = state.completionByVideo[video.id] {
                if ratio >= 0.85 {
                    score *= video.isMusic ? 0.85 : Const.watchedPenaltyFull
                } else if ratio >= 0.50 {
                    score *= Const.watchedPenaltyHalf
                } else if ratio >= 0.15 {
                    score *= Const.watchedPenaltySampled
                }
            }

            // Impression fatigue
            if let shown = state.impressionCounts[video.id] {
                if shown >= 3 {
                    score *= Const.impressionPenaltyHeavy
                } else if shown >= 2 {
                    score *= Const.impressionPenaltyMedium
                } else if shown >= 1 {
                    score *= Const.impressionPenaltyLight
                }
            }

            return (video, score)
        }

        // Enforce soft diversity: don't cluster >2 videos from same channel back-to-back.
        var pool = scored.sorted { $0.1 > $1.1 }.map(\.0)
        var result: [VideoItem] = []
        while !pool.isEmpty {
            let lastTwo = result.suffix(2).map(\.channelId)
            if lastTwo.count == 2 && !lastTwo[0].isEmpty && lastTwo[0] == lastTwo[1],
               let altIndex = pool.firstIndex(where: { $0.channelId != lastTwo[0] }) {
                result.append(pool.remove(at: altIndex))
            } else {
                result.append(pool.removeFirst())
            }
        }
        return result
    }

    // MARK: - Discovery & Transparency Dashboard

    func discoveryChips(limit: Int = 8) -> [String] {
        let top = state.globalTopics
            .filter { $0.value > 0.1 }
            .sorted { $0.value > $1.value }
            .prefix(limit)
            .map { $0.key.capitalized }
        if !top.isEmpty { return top }
        return ["Tech", "Music", "Science", "Gaming", "Design", "Podcasts", "Documentaries"]
    }

    var topTopics: [(String, Double)] {
        state.globalTopics
            .filter { $0.value > 0.01 }
            .sorted { $0.value > $1.value }
            .prefix(25)
            .map { ($0.key, $0.value) }
    }

    var topChannels: [(id: String, name: String, score: Double)] {
        state.channelScores
            .sorted { $0.value > $1.value }
            .prefix(20)
            .map { (id: $0.key, name: state.channelNames[$0.key] ?? $0.key, score: $0.value) }
    }

    var currentBucketName: String {
        TimeBucket.current().displayName
    }

    var blockedTopics: [(String, Double)] {
        state.rejectionWeights
            .filter { $0.value > 0.05 }
            .sorted { $0.value > $1.value }
            .map { ($0.key, $0.value) }
    }

    var suppressedChannels: [(id: String, name: String)] {
        state.suppressedChannelIDs.map { (id: $0, name: state.channelNames[$0] ?? $0) }
    }

    func addOrBoostTopic(_ raw: String, weight: Double = 4.0) {
        let cleaned = raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !cleaned.isEmpty else { return }
        let tokens = tokenize(cleaned)
        let targets = tokens.isEmpty ? [cleaned] : tokens
        let bucket = TimeBucket.current().rawValue
        var bucketMap = state.bucketTopics[bucket] ?? [:]

        for tok in targets {
            let clamped = max(0.2, min(25.0, weight))
            state.globalTopics[tok] = min(50.0, max(state.globalTopics[tok] ?? 0, clamped))
            bucketMap[tok] = min(25.0, max(bucketMap[tok] ?? 0, clamped * 0.6))
            state.rejectionWeights.removeValue(forKey: tok)
            state.documentFrequency[tok] = max(1, state.documentFrequency[tok] ?? 1)
        }
        state.bucketTopics[bucket] = bucketMap
        state.totalDocuments = max(state.totalDocuments, 1)
        state.totalInteractions += 1
        save()
    }

    func setTopicWeight(_ topic: String, weight: Double) {
        let key = topic.lowercased()
        if weight <= 0.05 {
            removeTopic(key)
            return
        }
        state.globalTopics[key] = max(0.1, min(50.0, weight))
        let bucket = TimeBucket.current().rawValue
        var bucketMap = state.bucketTopics[bucket] ?? [:]
        bucketMap[key] = max(0.1, min(25.0, weight * 0.6))
        state.bucketTopics[bucket] = bucketMap
        save()
    }

    func blockTopic(_ raw: String) {
        let cleaned = raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !cleaned.isEmpty else { return }
        let tokens = tokenize(cleaned)
        let targets = tokens.isEmpty ? [cleaned] : tokens
        for tok in targets {
            removeTopic(tok)
            state.rejectionWeights[tok] = max(state.rejectionWeights[tok] ?? 0, 5.0)
        }
        state.lastRejectionDate = Date()
        save()
    }

    func unblockTopic(_ topic: String) {
        state.rejectionWeights.removeValue(forKey: topic.lowercased())
        save()
    }

    func setChannelAffinity(id: String, score: Double) {
        guard !id.isEmpty else { return }
        state.channelScores[id] = max(0.0, min(1.0, score))
        save()
    }

    func removeChannelAffinity(id: String) {
        state.channelScores.removeValue(forKey: id)
        save()
    }

    func unblockChannel(id: String) {
        state.suppressedChannelIDs.removeAll(where: { $0 == id })
        state.channelScores[id] = Const.neutralChannelScore
        save()
    }

    func clearSuppressedVideos() {
        state.suppressedVideoIDs.removeAll()
        save()
    }

    func removeTopic(_ topic: String) {
        state.globalTopics.removeValue(forKey: topic.lowercased())
        for key in state.bucketTopics.keys {
            state.bucketTopics[key]?.removeValue(forKey: topic.lowercased())
        }
        save()
    }

    func reset() {
        state = BrainState()
        save()
    }

    func exportJSONString() -> String? {
        let enc = JSONEncoder()
        enc.outputFormatting = [.prettyPrinted, .sortedKeys]
        enc.dateEncodingStrategy = .iso8601
        guard let data = try? enc.encode(state) else { return nil }
        return String(data: data, encoding: .utf8)
    }

    func importJSONString(_ json: String) -> Bool {
        guard let data = json.data(using: .utf8) else { return false }
        let dec = JSONDecoder()
        dec.dateDecodingStrategy = .iso8601
        guard let decoded = try? dec.decode(BrainState.self, from: data) else { return false }
        state = decoded
        save()
        return true
    }

    // MARK: - Internal Math

    private func extractTokens(from video: VideoItem) -> [String] {
        var tokens = tokenize(video.title)
        if !video.channelName.isEmpty {
            tokens.append(contentsOf: tokenize(video.channelName).prefix(2))
        }
        return Array(Set(tokens))
    }

    private func tokenize(_ text: String) -> [String] {
        let lowered = text.lowercased()
        let parts = lowered.components(separatedBy: CharacterSet.alphanumerics.inverted)
        return parts.compactMap { raw in
            let w = raw.trimmingCharacters(in: .whitespaces)
            guard w.count >= 3, !stopWords.contains(w), !w.allSatisfy(\.isNumber) else { return nil }
            return lightStem(w)
        }
    }

    /// Lightweight suffix stemmer matching Snowball basics without JVM Java files.
    private func lightStem(_ word: String) -> String {
        guard word.count > 4 else { return word }
        for suffix in ["tions", "tion", "ings", "ing", "ments", "ment", "ness", "ers", "ies", "ed", "es", "s"] {
            if word.hasSuffix(suffix), word.count - suffix.count >= 3 {
                return String(word.dropLast(suffix.count))
            }
        }
        return word
    }

    private func updateVectors(tokens: [String], delta: Double, bucketDelta: Double? = nil, bucketDate: Date = Date()) {
        let bucket = TimeBucket.current(date: bucketDate).rawValue
        var bucketMap = state.bucketTopics[bucket] ?? [:]
        state.totalDocuments += 1

        for tok in tokens {
            let newGlobal = max(0, (state.globalTopics[tok] ?? 0) + delta)
            if newGlobal < 0.001 {
                state.globalTopics.removeValue(forKey: tok)
            } else {
                state.globalTopics[tok] = min(50.0, newGlobal)
            }

            let bDelta = bucketDelta ?? delta
            let newBucket = max(0, (bucketMap[tok] ?? 0) + bDelta)
            if newBucket < 0.001 {
                bucketMap.removeValue(forKey: tok)
            } else {
                bucketMap[tok] = min(25.0, newBucket)
            }
            state.documentFrequency[tok] = (state.documentFrequency[tok] ?? 0) + 1
        }
        state.bucketTopics[bucket] = bucketMap
    }

    private func updateChannel(id: String, name: String, target: Double) {
        guard !id.isEmpty else { return }
        let old = state.channelScores[id] ?? Const.neutralChannelScore
        state.channelScores[id] = old * (1.0 - Const.channelEMAAlpha) + target * Const.channelEMAAlpha
        if !name.isEmpty {
            state.channelNames[id] = name
        }
        if state.channelScores.count > Const.maxChannelScores,
           let lowest = state.channelScores.min(by: { $0.value < $1.value })?.key {
            state.channelScores.removeValue(forKey: lowest)
        }
    }

    private func cosineLikeScore(tokens: [String], vector: [String: Double]) -> Double {
        guard !tokens.isEmpty, !vector.isEmpty else { return 0 }
        let docs = Double(max(1, state.totalDocuments))
        var dot: Double = 0
        for tok in tokens {
            guard let weight = vector[tok] else { continue }
            let df = Double(max(1, state.documentFrequency[tok] ?? 1))
            let idf = log(1.0 + docs / df)
            dot += weight * idf
        }
        let norm = sqrt(Double(tokens.count)) * max(1.0, sqrt(vector.values.reduce(0) { $0 + $1 * $1 }))
        return min(1.0, dot / norm)
    }

    private func decayRejectionsIfNeeded() {
        let elapsedDays = Date().timeIntervalSince(state.lastRejectionDate) / 86400.0
        guard elapsedDays >= 1.0 else { return }
        let factor = pow(0.5, elapsedDays / Const.rejectionHalfLifeDays)
        for (k, v) in state.rejectionWeights {
            let decayed = v * factor
            if decayed < 0.5 {
                state.rejectionWeights.removeValue(forKey: k)
            } else {
                state.rejectionWeights[k] = decayed
            }
        }
        state.lastRejectionDate = Date()
    }

    private func load() {
        guard let data = try? Data(contentsOf: fileURL) else { return }
        let dec = JSONDecoder()
        dec.dateDecodingStrategy = .iso8601
        if let loaded = try? dec.decode(BrainState.self, from: data) {
            state = loaded
        }
    }

    private func save() {
        let enc = JSONEncoder()
        enc.dateEncodingStrategy = .iso8601
        guard let data = try? enc.encode(state) else { return }
        try? data.write(to: fileURL, options: [.atomic])
    }
}
