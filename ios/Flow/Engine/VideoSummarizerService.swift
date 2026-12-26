import Foundation
import NaturalLanguage
#if canImport(FoundationModels)
import FoundationModels
#endif

struct TranscriptSegment: Sendable {
    let startSeconds: Double
    let text: String

    var formattedLine: String {
        "[\(FlowFormat.duration(startSeconds))] \(text)"
    }
}

struct SummaryChatMessage: Identifiable, Hashable {
    let id = UUID()
    let isUser: Bool
    let text: String
    let timestamps: [TimestampChip]
}

struct TimestampChip: Identifiable, Hashable {
    var id: String { "\(Int(seconds.rounded()))-\(label)" }
    let label: String
    let seconds: Double
}

struct VideoSummaryResult: Sendable {
    let summaryText: String
    let bulletPoints: [String]
    let sourceNote: String
    let engineName: String
    let contextText: String
    let hasTranscript: Bool
    let promptSuggestions: [String]
}

/// Full-context on-device video summarizer & multi-turn Q&A assistant
/// powered by Apple `FoundationModels` (iOS 26+/27) with a timestamp-aware
/// `NaturalLanguage` extractive fallback.
actor VideoSummarizerService {
    static let shared = VideoSummarizerService()

    private let session: URLSession = {
        let cfg = URLSessionConfiguration.default
        cfg.timeoutIntervalForRequest = 14
        return URLSession(configuration: cfg)
    }()

    func summarize(
        video: VideoItem,
        description: String,
        chapters: [ChapterItem],
        topComments: [CommentItem] = [],
        appleAIEnabled: Bool = true
    ) async -> VideoSummaryResult {
        let segments = await fetchTranscriptSegments(videoId: video.id)
        let hasTranscript = !segments.isEmpty

        let contextText = buildFullContext(
            video: video,
            description: description,
            chapters: chapters,
            segments: segments,
            topComments: topComments,
            budget: 14_000
        )

        let sourceNote: String
        if hasTranscript {
            var extras: [String] = []
            if !chapters.isEmpty { extras.append("\(chapters.count) chapters") }
            if !description.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { extras.append("description") }
            if !topComments.isEmpty { extras.append("comments") }
            let extraSuffix = extras.isEmpty ? "" : " + " + extras.joined(separator: " + ")
            sourceNote = "Full transcript (\(segments.count) segments)\(extraSuffix)"
        } else {
            var parts: [String] = ["title"]
            if !chapters.isEmpty { parts.append("chapters") }
            if !description.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { parts.append("description") }
            if !topComments.isEmpty { parts.append("comments") }
            sourceNote = "Based on " + parts.joined(separator: ", ") + " (no captions available)"
        }

        let suggestions = buildPromptSuggestions(video: video, chapters: chapters, hasTranscript: hasTranscript)

        // 1) Try Apple Intelligence on-device LLM (FoundationModels)
        if appleAIEnabled,
           let ai = await summarizeWithFoundationModels(title: video.title, context: contextText) {
            return VideoSummaryResult(
                summaryText: ai.tldr,
                bulletPoints: ai.bullets,
                sourceNote: sourceNote,
                engineName: "Apple Intelligence",
                contextText: contextText,
                hasTranscript: hasTranscript,
                promptSuggestions: suggestions
            )
        }

        // 2) Timestamp-aware extractive fallback using NaturalLanguage on all devices
        let extractive = extractiveSummary(
            segments: segments,
            description: description,
            chapters: chapters
        )
        return VideoSummaryResult(
            summaryText: extractive.tldr,
            bulletPoints: extractive.bullets,
            sourceNote: sourceNote,
            engineName: "On-Device NLP",
            contextText: contextText,
            hasTranscript: hasTranscript,
            promptSuggestions: suggestions
        )
    }

    func ask(
        question: String,
        videoTitle: String,
        context: String,
        history: [(isUser: Bool, text: String)] = [],
        appleAIEnabled: Bool = true
    ) async -> String {
        let trimmed = question.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return "Ask anything about this video." }

        #if canImport(FoundationModels)
        if #available(iOS 26.0, *), appleAIEnabled {
            let model = SystemLanguageModel.default
            if model.isAvailable {
                let recentHistory = history.suffix(6).map { turn in
                    "\(turn.isUser ? "User" : "Assistant"): \(String(turn.text.prefix(500)))"
                }.joined(separator: "\n")

                let prompt = """
                You are a concise, helpful video assistant like YouTube's Ask panel.
                Answer ONLY using the video context below.
                Whenever you reference a specific moment, section, step, or quote, include its exact timestamp in brackets like [1:42] or [12:05] so the viewer can tap to jump directly to it. Do not invent timestamps that do not appear in the context.

                Video: \(videoTitle)
                Full Video Context:
                \(String(context.prefix(11_000)))

                \(recentHistory.isEmpty ? "" : "Recent Conversation:\n\(recentHistory)\n")
                User Question: \(trimmed)
                """
                do {
                    let fmSession = LanguageModelSession()
                    let response = try await fmSession.respond(to: prompt)
                    let text = response.content.trimmingCharacters(in: .whitespacesAndNewlines)
                    if !text.isEmpty { return text }
                } catch {
                    // Fall through to timestamp-aware keyword matching below.
                }
            }
        }
        #endif

        return keywordAnswer(question: trimmed, context: context)
    }

    // MARK: - Context Builder (Full-Video Coverage)

    private func buildFullContext(
        video: VideoItem,
        description: String,
        chapters: [ChapterItem],
        segments: [TranscriptSegment],
        topComments: [CommentItem],
        budget: Int
    ) -> String {
        var sections: [String] = []

        var meta = "Title: \(video.title)"
        if !video.channelName.isEmpty { meta += "\nChannel: \(video.channelName)" }
        if video.durationSeconds > 0 { meta += "\nDuration: \(FlowFormat.duration(video.durationSeconds))" }
        if !video.viewCountText.isEmpty { meta += "\nViews: \(video.viewCountText)" }
        sections.append(meta)

        if !chapters.isEmpty {
            let chLines = chapters.prefix(30).map { "[\(FlowFormat.duration($0.startSeconds))] \($0.title)" }
            sections.append("Chapters:\n" + chLines.joined(separator: "\n"))
        }

        let cleanDesc = description.trimmingCharacters(in: .whitespacesAndNewlines)
        if !cleanDesc.isEmpty {
            let descLimit = segments.isEmpty ? 4_000 : 1_800
            sections.append("Description:\n" + String(cleanDesc.prefix(descLimit)))
        }

        if !segments.isEmpty {
            let header = sections.joined(separator: "\n\n")
            let commentsReserve = topComments.isEmpty ? 0 : 700
            let transcriptBudget = max(2_500, budget - header.count - commentsReserve)
            let transcriptBlock = formatTranscriptWithinBudget(segments: segments, maxChars: transcriptBudget)
            sections.append("Timestamped Transcript:\n" + transcriptBlock)
        }

        if !topComments.isEmpty {
            let commentLines = topComments.prefix(6).map { "\($0.author): \(String($0.text.prefix(180)))" }
            sections.append("Top Viewer Comments:\n" + commentLines.joined(separator: "\n"))
        }

        return sections.joined(separator: "\n\n")
    }

    /// Ensures long videos cover beginning, middle, and ending rather than truncating after minute 5.
    private func formatTranscriptWithinBudget(segments: [TranscriptSegment], maxChars: Int) -> String {
        let allLines = segments.map(\.formattedLine)
        let joined = allLines.joined(separator: "\n")
        if joined.count <= maxChars {
            return joined
        }

        // Sample evenly across the entire video timeline so the ending is never cut off.
        let avgLineLen = max(24, joined.count / max(1, allLines.count))
        let targetCount = max(20, maxChars / avgLineLen)
        guard targetCount < allLines.count else { return String(joined.prefix(maxChars)) }

        var sampled: [String] = []
        sampled.reserveCapacity(targetCount)
        let step = Double(allLines.count - 1) / Double(max(1, targetCount - 1))
        var lastIdx = -1
        for i in 0..<targetCount {
            let idx = min(allLines.count - 1, Int((Double(i) * step).rounded()))
            if idx != lastIdx {
                sampled.append(allLines[idx])
                lastIdx = idx
            }
        }
        return String(sampled.joined(separator: "\n").prefix(maxChars))
    }

    private func buildPromptSuggestions(video: VideoItem, chapters: [ChapterItem], hasTranscript: Bool) -> [String] {
        var prompts = [
            "Summarize key moments with timestamps",
            "What is the main conclusion?"
        ]
        if let midChapter = chapters.dropFirst().first {
            prompts.append("What happens at \(FlowFormat.duration(midChapter.startSeconds))?")
        } else if hasTranscript {
            prompts.append("Explain this step by step")
        }
        prompts.append("Is this worth watching? Give a quick verdict")
        return prompts
    }

    // MARK: - FoundationModels Summarization

    private func summarizeWithFoundationModels(title: String, context: String) async -> (tldr: String, bullets: [String])? {
        #if canImport(FoundationModels)
        if #available(iOS 26.0, *) {
            let model = SystemLanguageModel.default
            guard model.isAvailable else { return nil }
            let prompt = """
            Summarize this entire YouTube video clearly and accurately from start to finish using the full context below.
            Include exact inline timestamps in brackets like [0:45] or [4:18] for each key takeaway so the viewer can tap to jump straight to that moment. Only use timestamps that appear in the context.

            Video title: \(title)
            Full Context:
            \(String(context.prefix(11_000)))

            Format your response strictly as:
            SUMMARY: <2-3 clear sentences covering the whole video>
            - [M:SS] <key moment 1>
            - [M:SS] <key moment 2>
            - [M:SS] <key moment 3>
            - [M:SS] <key moment 4>
            - [M:SS] <key moment 5>
            """
            do {
                let fmSession = LanguageModelSession()
                let response = try await fmSession.respond(to: prompt)
                return parseStructuredSummary(response.content)
            } catch {
                return nil
            }
        }
        #endif
        return nil
    }

    private func parseStructuredSummary(_ raw: String) -> (tldr: String, bullets: [String]) {
        var summaryLines: [String] = []
        var bullets: [String] = []
        for line in raw.components(separatedBy: .newlines) {
            let trimmed = line.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !trimmed.isEmpty else { continue }
            if trimmed.uppercased().hasPrefix("SUMMARY:") {
                let rest = String(trimmed.dropFirst("SUMMARY:".count)).trimmingCharacters(in: .whitespaces)
                if !rest.isEmpty { summaryLines.append(rest) }
            } else if trimmed.hasPrefix("- ") || trimmed.hasPrefix("• ") || trimmed.hasPrefix("* ") {
                bullets.append(String(trimmed.dropFirst(2)).trimmingCharacters(in: .whitespaces))
            } else {
                summaryLines.append(trimmed)
            }
        }
        let tldr = summaryLines.isEmpty ? raw.trimmingCharacters(in: .whitespacesAndNewlines) : summaryLines.joined(separator: " ")
        return (tldr, bullets)
    }

    // MARK: - Timestamp-Aware Extractive Fallback

    private func extractiveSummary(
        segments: [TranscriptSegment],
        description: String,
        chapters: [ChapterItem]
    ) -> (tldr: String, bullets: [String]) {
        var tldr = ""
        var bullets: [String] = []

        if !segments.isEmpty {
            let firstChunk = segments.prefix(2).map(\.text).joined(separator: " ")
            let midIdx = segments.count / 2
            let midChunk = segments.count > 4 ? segments[midIdx].text : ""
            tldr = [firstChunk, midChunk].filter { !$0.isEmpty }.joined(separator: " ")
            if tldr.count > 340 {
                tldr = String(tldr.prefix(340)) + "…"
            }
        } else {
            let tokenizer = NLTokenizer(unit: .sentence)
            tokenizer.string = description
            var sentences: [String] = []
            tokenizer.enumerateTokens(in: description.startIndex..<description.endIndex) { range, _ in
                let s = String(description[range]).trimmingCharacters(in: .whitespacesAndNewlines)
                if s.count >= 35 && s.count <= 260 {
                    sentences.append(s)
                }
                return sentences.count < 40
            }
            tldr = sentences.prefix(2).joined(separator: " ")
        }

        if !chapters.isEmpty {
            bullets = chapters.prefix(7).map { "[\(FlowFormat.duration($0.startSeconds))] \($0.title)" }
        } else if !segments.isEmpty {
            let pickCount = min(5, segments.count)
            let step = max(1, segments.count / pickCount)
            var idx = 0
            while idx < segments.count && bullets.count < pickCount {
                bullets.append(segments[idx].formattedLine)
                idx += step
            }
        }

        return (
            tldr.isEmpty ? "No transcript or detailed description available for this video yet." : tldr,
            bullets
        )
    }

    private func keywordAnswer(question: String, context: String) -> String {
        let qWords = Set(
            question.lowercased()
                .components(separatedBy: CharacterSet.alphanumerics.inverted)
                .filter { $0.count >= 3 }
        )
        let lines = context.components(separatedBy: .newlines)
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { $0.count >= 12 }

        var scored: [(score: Int, line: String)] = []
        for line in lines {
            let lower = line.lowercased()
            let hits = qWords.filter { lower.contains($0) }.count
            if hits > 0 {
                // Slightly prefer timestamped transcript/chapter lines.
                let tsBonus = line.hasPrefix("[") ? 1 : 0
                scored.append((hits + tsBonus, line))
            }
        }

        let top = scored.sorted { $0.score > $1.score }.prefix(3).map(\.line)
        if !top.isEmpty {
            return top.joined(separator: "\n\n")
        }
        return "I couldn't find an exact match for that in the video's transcript or description. Try asking about a specific topic or chapter."
    }

    // MARK: - Timestamp Extraction Helper (for clickable UI links)

    nonisolated static func extractTimestamps(from text: String) -> [TimestampChip] {
        let pattern = #"\[?(\d{1,2}:\d{2}(?::\d{2})?)\]?"#
        guard let regex = try? NSRegularExpression(pattern: pattern) else { return [] }
        let nsText = text as NSString
        let matches = regex.matches(in: text, range: NSRange(location: 0, length: nsText.length))
        var seen = Set<Int>()
        var chips: [TimestampChip] = []
        for match in matches {
            let label = nsText.substring(with: match.range(at: 1))
            let seconds = Double(FlowFormat.parseDuration(label))
            guard seconds >= 0, seen.insert(Int(seconds)).inserted else { continue }
            chips.append(TimestampChip(label: label, seconds: seconds))
        }
        return chips
    }

    // MARK: - Multi-Client Timestamped Transcript Fetch

    private func fetchTranscriptSegments(videoId: String) async -> [TranscriptSegment] {
        let clients: [YouTubeClientConfig] = [.web, .androidMobile, .iPadOS]
        for client in clients {
            if let segs = await fetchCaptions(videoId: videoId, client: client), !segs.isEmpty {
                return mergeIntoReadableChunks(segs)
            }
        }
        return []
    }

    private func fetchCaptions(videoId: String, client: YouTubeClientConfig) async -> [TranscriptSegment]? {
        guard let url = URL(string: "\(YouTubeClientConfig.apiYouTube)player?prettyPrint=false") else {
            return nil
        }
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.setValue(client.userAgent, forHTTPHeaderField: "User-Agent")
        request.setValue(client.clientId, forHTTPHeaderField: "X-YouTube-Client-Name")
        request.setValue(client.clientVersion, forHTTPHeaderField: "X-YouTube-Client-Version")
        let body: [String: Any] = [
            "context": client.contextDictionary(gl: "US", hl: "en", visitorData: nil),
            "videoId": videoId
        ]
        request.httpBody = try? JSONSerialization.data(withJSONObject: body)

        guard let (data, resp) = try? await session.data(for: request),
              let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode),
              let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let tracks = InnerTubeParsers.firstNode(
                in: json,
                path: ["captions", "playerCaptionsTracklistRenderer", "captionTracks"]
              ) as? [[String: Any]],
              !tracks.isEmpty else {
            return nil
        }

        // Prefer manual English -> auto English -> any manual -> first track
        let preferred = tracks.first(where: {
            (($0["languageCode"] as? String) ?? "").hasPrefix("en") && (($0["kind"] as? String) != "asr")
        })
            ?? tracks.first(where: { (($0["languageCode"] as? String) ?? "").hasPrefix("en") })
            ?? tracks.first(where: { ($0["kind"] as? String) != "asr" })
            ?? tracks[0]

        guard let baseURLString = preferred["baseUrl"] as? String else { return nil }

        // 1) Try JSON3 format (exact millisecond timestamps, cleanest text)
        let json3String = baseURLString.contains("fmt=")
            ? baseURLString
            : (baseURLString + (baseURLString.contains("?") ? "&" : "?") + "fmt=json3")
        if let json3URL = URL(string: json3String),
           let (capData, _) = try? await session.data(from: json3URL),
           let capJSON = try? JSONSerialization.jsonObject(with: capData) as? [String: Any] {
            let parsed = parseJSON3Captions(capJSON)
            if !parsed.isEmpty { return parsed }
        }

        // 2) Fall back to timed XML format preserving `start` / `t` attributes
        guard let xmlURL = URL(string: baseURLString),
              let (xmlData, _) = try? await session.data(from: xmlURL),
              let xml = String(data: xmlData, encoding: .utf8) else {
            return nil
        }
        return parseXMLCaptionsWithTimestamps(xml)
    }

    private func parseJSON3Captions(_ json: [String: Any]) -> [TranscriptSegment] {
        guard let events = json["events"] as? [[String: Any]] else { return [] }
        var segments: [TranscriptSegment] = []
        for event in events {
            guard let segs = event["segs"] as? [[String: Any]] else { continue }
            let rawText = segs.compactMap { $0["utf8"] as? String }.joined()
            let clean = decodeEntities(rawText)
                .replacingOccurrences(of: "\n", with: " ")
                .replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression)
                .trimmingCharacters(in: .whitespacesAndNewlines)
            guard !clean.isEmpty, clean != "[Music]" else { continue }
            let startMs = (event["tStartMs"] as? Double) ?? Double((event["tStartMs"] as? Int) ?? 0)
            segments.append(TranscriptSegment(startSeconds: startMs / 1000.0, text: clean))
        }
        return segments
    }

    private func parseXMLCaptionsWithTimestamps(_ xml: String) -> [TranscriptSegment] {
        var segments: [TranscriptSegment] = []
        let patterns = [
            #"<text[^>]*start="([0-9.]+)"[^>]*>([\s\S]*?)</text>"#,
            #"<p[^>]*t="([0-9]+)"[^>]*>([\s\S]*?)</p>"#
        ]
        for (idx, pattern) in patterns.enumerated() {
            guard let regex = try? NSRegularExpression(pattern: pattern) else { continue }
            let nsXML = xml as NSString
            let matches = regex.matches(in: xml, range: NSRange(location: 0, length: nsXML.length))
            for match in matches where match.numberOfRanges >= 3 {
                let rawStart = nsXML.substring(with: match.range(at: 1))
                let rawBody = nsXML.substring(with: match.range(at: 2))
                let startSec = (Double(rawStart) ?? 0) / (idx == 1 ? 1000.0 : 1.0)
                let text = decodeEntities(rawBody.replacingOccurrences(of: "<[^>]+>", with: " ", options: .regularExpression))
                    .replacingOccurrences(of: "\n", with: " ")
                    .replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression)
                    .trimmingCharacters(in: .whitespacesAndNewlines)
                if !text.isEmpty && text != "[Music]" {
                    segments.append(TranscriptSegment(startSeconds: startSec, text: text))
                }
            }
            if !segments.isEmpty { break }
        }
        return segments
    }

    /// Groups rapid 2-second caption snippets into ~15s readable timestamped lines.
    private func mergeIntoReadableChunks(_ raw: [TranscriptSegment]) -> [TranscriptSegment] {
        guard !raw.isEmpty else { return [] }
        var merged: [TranscriptSegment] = []
        var chunkStart = raw[0].startSeconds
        var buffer: [String] = []
        var charCount = 0

        for seg in raw {
            let elapsed = seg.startSeconds - chunkStart
            if !buffer.isEmpty && (elapsed >= 15.0 || charCount >= 180) {
                merged.append(TranscriptSegment(startSeconds: chunkStart, text: buffer.joined(separator: " ")))
                chunkStart = seg.startSeconds
                buffer = []
                charCount = 0
            }
            buffer.append(seg.text)
            charCount += seg.text.count + 1
        }
        if !buffer.isEmpty {
            merged.append(TranscriptSegment(startSeconds: chunkStart, text: buffer.joined(separator: " ")))
        }
        return merged
    }

    private func decodeEntities(_ input: String) -> String {
        input
            .replacingOccurrences(of: "&amp;", with: "&")
            .replacingOccurrences(of: "&quot;", with: "\"")
            .replacingOccurrences(of: "&#39;", with: "'")
            .replacingOccurrences(of: "&apos;", with: "'")
            .replacingOccurrences(of: "&lt;", with: "<")
            .replacingOccurrences(of: "&gt;", with: ">")
    }
}
