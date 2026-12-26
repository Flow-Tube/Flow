import Foundation

enum FlowFormat {
    static func duration(_ totalSeconds: Int) -> String {
        guard totalSeconds > 0 else { return "0:00" }
        let hours = totalSeconds / 3600
        let minutes = (totalSeconds % 3600) / 60
        let seconds = totalSeconds % 60
        if hours > 0 {
            return String(format: "%d:%02d:%02d", hours, minutes, seconds)
        }
        return String(format: "%d:%02d", minutes, seconds)
    }

    static func duration(_ seconds: Double) -> String {
        guard seconds.isFinite, seconds > 0 else { return "0:00" }
        return duration(Int(seconds.rounded(.down)))
    }

    static func parseDuration(_ text: String) -> Int {
        let cleaned = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleaned.isEmpty else { return 0 }
        let parts = cleaned.split(separator: ":").compactMap { Int($0) }
        switch parts.count {
        case 3: return parts[0] * 3600 + parts[1] * 60 + parts[2]
        case 2: return parts[0] * 60 + parts[1]
        case 1: return parts[0]
        default: return 0
        }
    }

    static func compactCount(_ count: Int64) -> String {
        guard count > 0 else { return "0" }
        let value = Double(count)
        switch value {
        case 1_000_000_000...:
            return String(format: "%.1fB", value / 1_000_000_000).replacingOccurrences(of: ".0B", with: "B")
        case 1_000_000...:
            return String(format: "%.1fM", value / 1_000_000).replacingOccurrences(of: ".0M", with: "M")
        case 1_000...:
            return String(format: "%.1fK", value / 1_000).replacingOccurrences(of: ".0K", with: "K")
        default:
            return "\(count)"
        }
    }

    static func parseViewCount(_ text: String) -> Int64 {
        let upper = text.uppercased()
            .replacingOccurrences(of: "VIEWS", with: "")
            .replacingOccurrences(of: "VIEW", with: "")
            .replacingOccurrences(of: "WATCHING", with: "")
            .replacingOccurrences(of: ",", with: "")
            .trimmingCharacters(in: .whitespacesAndNewlines)

        let numberChars = upper.prefix { $0.isNumber || $0 == "." }
        guard let base = Double(numberChars) else { return 0 }
        let suffix = upper.dropFirst(numberChars.count).trimmingCharacters(in: .whitespaces)
        let multiplier: Double
        if suffix.hasPrefix("B") {
            multiplier = 1_000_000_000
        } else if suffix.hasPrefix("M") {
            multiplier = 1_000_000
        } else if suffix.hasPrefix("K") {
            multiplier = 1_000
        } else {
            multiplier = 1
        }
        return Int64(base * multiplier)
    }

    static func byteSize(_ bytes: Int64) -> String {
        let formatter = ByteCountFormatter()
        formatter.allowedUnits = [.useMB, .useGB, .useKB]
        formatter.countStyle = .file
        return formatter.string(fromByteCount: bytes)
    }

    /// Parses standard LRC timestamps `[mm:ss.xx]lyric line`.
    static func parseLRC(_ raw: String) -> [LyricLine] {
        var result: [LyricLine] = []
        let pattern = #"\[(\d{1,2}):(\d{2})(?:[\.:](\d{1,3}))?\]"#
        guard let regex = try? NSRegularExpression(pattern: pattern) else { return [] }

        for line in raw.components(separatedBy: .newlines) {
            let nsLine = line as NSString
            let matches = regex.matches(in: line, range: NSRange(location: 0, length: nsLine.length))
            guard !matches.isEmpty else { continue }
            let lastMatch = matches[matches.count - 1]
            let textStart = lastMatch.range.location + lastMatch.range.length
            let text = nsLine.substring(from: textStart).trimmingCharacters(in: .whitespaces)

            for match in matches {
                guard match.numberOfRanges >= 3 else { continue }
                let minStr = nsLine.substring(with: match.range(at: 1))
                let secStr = nsLine.substring(with: match.range(at: 2))
                let minutes = Double(minStr) ?? 0
                let seconds = Double(secStr) ?? 0
                var fraction: Double = 0
                if match.numberOfRanges >= 4, match.range(at: 3).location != NSNotFound {
                    let fracStr = nsLine.substring(with: match.range(at: 3))
                    if fracStr.count == 3 {
                        fraction = (Double(fracStr) ?? 0) / 1000.0
                    } else if fracStr.count == 2 {
                        fraction = (Double(fracStr) ?? 0) / 100.0
                    } else {
                        fraction = (Double(fracStr) ?? 0) / 10.0
                    }
                }
                let time = minutes * 60.0 + seconds + fraction
                result.append(LyricLine(timeSeconds: time, text: text.isEmpty ? "♪" : text))
            }
        }
        return result.sorted { $0.timeSeconds < $1.timeSeconds }
    }
}
