import SwiftUI

struct SignalContribution: Identifiable, Hashable, Codable, Sendable {
    var id: String { name }
    let name: String
    let value: Double // -1.0 ... 1.0 normalized contribution
    let detail: String
}

struct RecommendationExplanation: Hashable, Codable, Sendable {
    let videoId: String
    let totalScore: Double
    let sourceLabel: String
    let signals: [SignalContribution]
    let languageFallback: Bool

    var topSummary: String {
        let positives = signals.filter { $0.value > 0.02 }.sorted { $0.value > $1.value }
        if positives.isEmpty {
            return sourceLabel
        }
        return positives.prefix(2).map(\.name).joined(separator: " + ")
    }
}

struct RankedCandidate: Sendable {
    let video: VideoItem
    let explanation: RecommendationExplanation
}

struct WhyThisVideoSheet: View {
    let video: VideoItem
    let explanation: RecommendationExplanation?
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                Section {
                    HStack(spacing: 12) {
                        AsyncThumbView(url: video.highResThumbnailURL, cornerRadius: 8, maxPixelSize: 240)
                            .frame(width: 96, height: 54)
                            .clipped()
                        VStack(alignment: .leading, spacing: 3) {
                            Text(video.title)
                                .font(.subheadline.weight(.semibold))
                                .lineLimit(2)
                            if !video.channelName.isEmpty {
                                Text(video.channelName)
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                        }
                    }
                    if let explanation {
                        LabeledContent("Source", value: explanation.sourceLabel)
                        LabeledContent("Final Score", value: String(format: "%.2f", explanation.totalScore))
                        if explanation.languageFallback {
                            Text("Non-English title detected — ranked with FlowNeuro topic, channel & freshness signals.")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    }
                }

                if let explanation, !explanation.signals.isEmpty {
                    Section("Signal Breakdown") {
                        ForEach(explanation.signals) { signal in
                            VStack(alignment: .leading, spacing: 5) {
                                HStack {
                                    Text(signal.name)
                                        .font(.subheadline.weight(.medium))
                                    Spacer()
                                    Text(signal.value >= 0
                                         ? String(format: "+%.0f%%", signal.value * 100)
                                         : String(format: "%.0f%%", signal.value * 100))
                                        .font(.caption.weight(.bold).monospacedDigit())
                                        .foregroundStyle(signal.value >= 0 ? Color.green : Color.orange)
                                }
                                Text(signal.detail)
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                                GeometryReader { geo in
                                    ZStack(alignment: .leading) {
                                        Capsule()
                                            .fill(Color.secondary.opacity(0.16))
                                        Capsule()
                                            .fill(signal.value >= 0 ? Color.green : Color.orange)
                                            .frame(width: max(4, geo.size.width * min(1.0, abs(signal.value))))
                                    }
                                }
                                .frame(height: 5)
                            }
                            .padding(.vertical, 2)
                        }
                    }
                } else {
                    Section {
                        Text("This item came directly from YouTube or your local feed without extra ranking signals.")
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                    }
                }
            }
            .navigationTitle("Why this video?")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { dismiss() }
                }
            }
        }
    }
}
