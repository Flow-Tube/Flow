import SwiftUI

struct TasteDashboardView: View {
    @EnvironmentObject private var neuro: FlowNeuroEngine
    @State private var showResetConfirm = false

    var body: some View {
        List {
            Section("On-Device Engine Status") {
                LabeledContent("Active Context", value: neuro.currentBucketName)
                LabeledContent("Total Signals", value: "\(neuro.state.totalInteractions)")
                LabeledContent("Documents Indexed", value: "\(neuro.state.totalDocuments)")
                LabeledContent("Suppressed Videos", value: "\(neuro.state.suppressedVideoIDs.count)")
                Text("Everything stays on your iPhone. FlowNeuro learns from your watches, likes, searches, and skips without any server or account.")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }

            Section("Top Learned Topics") {
                if neuro.topTopics.isEmpty {
                    Text("Watch or search a few videos to build your taste profile.")
                        .foregroundStyle(.secondary)
                } else {
                    ForEach(neuro.topTopics, id: \.0) { topic, weight in
                        HStack {
                            Text(topic.capitalized)
                            Spacer()
                            Text(String(format: "%.2f", weight))
                                .font(.caption.monospacedDigit())
                                .foregroundStyle(.secondary)
                        }
                        .swipeActions {
                            Button(role: .destructive) {
                                neuro.removeTopic(topic)
                            } label: {
                                Label("Forget", systemImage: "trash")
                            }
                        }
                    }
                }
            }

            Section("Channel Affinities") {
                if neuro.topChannels.isEmpty {
                    Text("No channel affinities learned yet.")
                        .foregroundStyle(.secondary)
                } else {
                    ForEach(neuro.topChannels, id: \.id) { ch in
                        HStack {
                            Text(ch.name)
                            Spacer()
                            Text(String(format: "%.0f%%", ch.score * 100))
                                .font(.caption.monospacedDigit())
                                .foregroundStyle(.secondary)
                        }
                    }
                }
            }

            Section {
                Button("Reset Taste Profile", role: .destructive) {
                    showResetConfirm = true
                }
            }
        }
        .navigationTitle("Your Taste")
        .confirmationDialog("Reset all FlowNeuro learning data?", isPresented: $showResetConfirm, titleVisibility: .visible) {
            Button("Reset", role: .destructive) {
                neuro.reset()
            }
            Button("Cancel", role: .cancel) {}
        }
    }
}
