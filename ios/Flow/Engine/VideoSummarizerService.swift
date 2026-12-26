import Foundation
import NaturalLanguage
#if canImport(FoundationModels)
import FoundationModels
#endif

struct VideoSummaryResult {
    let summaryText: String
    let bulletPoints: [String]
    let sourceNote: String
    let engineName: String
    let contextText: String
}

/// On-device video summarizer & Q&A assistant (Gemini-style experience on YouTube)
/// powered by Apple `FoundationModels` (iOS 26+/27) with a `NaturalLanguage` extractive fallback.
actor VideoSummarizerService {
    static let shared = VideoSummarizerService()

    private let session: URLSession = {
        let cfg = URLSessionConfiguration.default
        cfg.timeoutIntervalForRequest = 12
        return URLSession(configuration: cfg)
    }()

    func summarize(video: VideoItem, description: String, chapters: [ChapterItem]) async -> VideoSummaryResult {
        let transcript = await fetchTranscriptText(videoId: video.id)
        let usedTranscript = transcript != nil && !(transcript?.isEmpty ?? true)
        let rawContext: String
        let sourceNote: String

        if let transcript, !transcript.isEmpty {
            rawContext = String(transcript.prefix(12_000))
            sourceNote = "Based on video captions"
        } else {
            var fallbackParts: [String] = ["Title: \(video.title)"]
            if !video.channelName.isEmpty {
                fallbackParts.append("Channel: \(video.channelName)")
            }
            if !chapters.isEmpty {
                let chText = chapters.map { "\(FlowFormat.duration($0.startSeconds)) \($0.title)" }.joined(separator: "\n")
                fallbackParts.append("Chapters:\n\(chText)")
            }
            if !description.isEmpty {
                fallbackParts.append("Description:\n\(description)")
            }
            rawContext = String(fallbackParts.joined(separator: "\n\n").prefix(8_000))
            sourceNote = "Based on title, chapters & description (no captions available)"
        }

        // 1) Try Apple Intelligence on-device LLM (FoundationModels)
        if let ai = await summarizeWithFoundationModels(title: video.title, context: rawContext) {
            return VideoSummaryResult(
                summaryText: ai.tldr,
                bulletPoints: ai.bullets,
                sourceNote: sourceNote,
                engineName: "Apple Intelligence",
                contextText: rawContext
            )
        }

        // 2) Graceful extractive fallback using NaturalLanguage on all iPhones
        let extractive = extractiveSummary(from: usedTranscript ? (transcript ?? "") : description, chapters: chapters)
        return VideoSummaryResult(
            summaryText: extractive.tldr,
            bulletPoints: extractive.bullets,
            sourceNote: sourceNote,
            engineName: "On-Device NLP",
            contextText: rawContext
        )
    }

    func ask(question: String, videoTitle: String, context: String) async -> String {
        let trimmed = question.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return "Ask a question about this video." }

        #if canImport(FoundationModels)
        if #available(iOS 26.0, *) {
            let model = SystemLanguageModel.default
            if model.isAvailable {
                let prompt = """
                You are a concise, helpful video assistant. Answer the user's question using ONLY the video content below.
                Video: \(videoTitle)
                Content:
                \(String(context.prefix(8_000)))

                Question: \(trimmed)
                """
                do {
                    let fmSession = LanguageModelSession()
                    let response = try await fmSession.respond(to: prompt)
                    let text = response.content.trimmingCharacters(in: .whitespacesAndNewlines)
                    if !text.isEmpty { return text }
                } catch {
                    // Fall through to keyword sentence match below.
                }
            }
        }
        #endif

        return keywordAnswer(question: trimmed, context: context)
    }

    // MARK: - FoundationModels Summarization

    private func summarizeWithFoundationModels(title: String, context: String) async -> (tldr: String, bullets: [String])? {
        #if canImport(FoundationModels)
        if #available(iOS 26.0, *) {
            let model = SystemLanguageModel.default
            guard model.isAvailable else { return nil }
            let prompt = """
            Summarize this YouTube video clearly and concisely.
            Video title: \(title)
            Content:
            \(String(context.prefix(9_000)))

            Format your response strictly as:
            SUMMARY: <2-3 short sentences>
            - <key takeaway 1>
            - <key takeaway 2>
            - <key takeaway 3>
            - <key takeaway 4>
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

    // MARK: - Extractive Fallback (NaturalLanguage)

    private func extractiveSummary(from text: String, chapters: [ChapterItem]) -> (tldr: String, bullets: [String]) {
        let tokenizer = NLTokenizer(unit: .sentence)
        tokenizer.string = text
        var sentences: [String] = []
        tokenizer.enumerateTokens(in: text.startIndex..<text.endIndex) { range, _ in
            let s = String(text[range]).trimmingCharacters(in: .whitespacesAndNewlines)
            if s.count >= 35 && s.count <= 260 {
                sentences.append(s)
            }
            return sentences.count < 80
        }

        let tldr = sentences.prefix(2).joined(separator: " ")
        var bullets: [String] = []
        if !chapters.isEmpty {
            bullets = chapters.prefix(6).map { "\(FlowFormat.duration($0.startSeconds)) — \($0.title)" }
        } else {
            bullets = Array(sentences.dropFirst(2).prefix(4))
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
        let tokenizer = NLTokenizer(unit: .sentence)
        tokenizer.string = context
        var best = ""
        var bestHits = 0
        tokenizer.enumerateTokens(in: context.startIndex..<context.endIndex) { range, _ in
            let sentence = String(context[range]).trimmingCharacters(in: .whitespacesAndNewlines)
            let lower = sentence.lowercased()
            let hits = qWords.filter { lower.contains($0) }.count
            if hits > bestHits {
                bestHits = hits
                best = sentence
            }
            return true
        }
        return best.isEmpty
            ? "Apple Intelligence isn't available on this device, and no matching caption line was found for that question."
            : best
    }

    // MARK: - InnerTube Transcript Fetch

    private func fetchTranscriptText(videoId: String) async -> String? {
        guard let url = URL(string: "\(YouTubeClientConfig.apiYouTube)player?prettyPrint=false") else {
            return nil
        }
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.setValue(YouTubeClientConfig.web.userAgent, forHTTPHeaderField: "User-Agent")
        request.setValue(YouTubeClientConfig.web.clientId, forHTTPHeaderField: "X-YouTube-Client-Name")
        request.setValue(YouTubeClientConfig.web.clientVersion, forHTTPHeaderField: "X-YouTube-Client-Version")
        let body: [String: Any] = [
            "context": YouTubeClientConfig.web.contextDictionary(gl: "US", hl: "en", visitorData: nil),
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

        let preferred = tracks.first(where: { (($0["languageCode"] as? String) ?? "").hasPrefix("en") }) ?? tracks[0]
        guard let baseURLString = preferred["baseUrl"] as? String,
              let captionURL = URL(string: baseURLString),
              let (xmlData, _) = try? await session.data(from: captionURL),
              let xml = String(data: xmlData, encoding: .utf8) else {
            return nil
        }

        return stripXMLCaptions(xml)
    }

    private func stripXMLCaptions(_ raw: String) -> String {
        var text = raw.replacingOccurrences(of: "<[^>]+>", with: " ", options: .regularExpression)
        text = text.replacingOccurrences(of: "&amp;", with: "&")
            .replacingOccurrences(of: "&quot;", with: "\"")
            .replacingOccurrences(of: "&#39;", with: "'")
            .replacingOccurrences(of: "&lt;", with: "<")
            .replacingOccurrences(of: "&gt;", with: ">")
            .replacingOccurrences(of: "\n", with: " ")
            .replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression)
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return text
    }
}
