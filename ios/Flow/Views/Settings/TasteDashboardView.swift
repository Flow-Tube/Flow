import SwiftUI

struct TasteDashboardView: View {
    @EnvironmentObject private var neuro: FlowNeuroEngine
    @EnvironmentObject private var store: LocalStore

    @State private var showResetConfirm = false
    @State private var newInterestText = ""
    @State private var newBlockedText = ""
    @State private var statusBanner: String?

    private let quickPresets = [
        "Technology", "Gaming", "Music", "Science", "Cooking",
        "Sports", "Movies", "Anime", "Podcasts", "Coding",
        "Fitness", "History", "Travel", "Design"
    ]

    var body: some View {
        List {
            if let statusBanner {
                Section {
                    HStack(spacing: 8) {
                        Image(systemName: "checkmark.circle.fill")
                            .foregroundStyle(.green)
                        Text(statusBanner)
                            .font(.caption)
                        Spacer()
                        Button {
                            self.statusBanner = nil
                        } label: {
                            Image(systemName: "xmark.circle.fill")
                                .foregroundStyle(.secondary)
                        }
                        .buttonStyle(.plain)
                    }
                }
            }

            Section("Add or Boost Interests") {
                HStack(spacing: 8) {
                    TextField("Add topic (e.g. robotics, jazz, F1)…", text: $newInterestText)
                        .textInputAutocapitalization(.never)
                        .submitLabel(.done)
                        .onSubmit { addInterest() }

                    Button("Add") { addInterest() }
                        .font(.subheadline.weight(.bold))
                        .disabled(newInterestText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(quickPresets, id: \.self) { preset in
                            Button {
                                neuro.addOrBoostTopic(preset, weight: 6.0)
                                statusBanner = "Boosted \"\(preset)\" — refresh Home to see changes."
                            } label: {
                                Label(preset, systemImage: "plus")
                                    .font(.caption.weight(.semibold))
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 6)
                                    .background(Color(.secondarySystemBackground), in: Capsule())
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.vertical, 2)
                }
            }

            Section {
                if neuro.topTopics.isEmpty {
                    Text("No topics yet. Add interests above or watch a few videos.")
                        .foregroundStyle(.secondary)
                } else {
                    ForEach(neuro.topTopics, id: \.0) { topic, weight in
                        VStack(alignment: .leading, spacing: 6) {
                            HStack {
                                Text(topic.capitalized)
                                    .font(.subheadline.weight(.semibold))
                                Spacer()
                                Text(String(format: "%.1f", weight))
                                    .font(.caption.monospacedDigit())
                                    .foregroundStyle(.secondary)

                                Button {
                                    neuro.setTopicWeight(topic, weight: max(0.5, weight - 1.5))
                                } label: {
                                    Image(systemName: "minus.circle")
                                        .foregroundStyle(.secondary)
                                }
                                .buttonStyle(.plain)

                                Button {
                                    neuro.setTopicWeight(topic, weight: min(50.0, weight + 2.0))
                                } label: {
                                    Image(systemName: "plus.circle.fill")
                                        .foregroundStyle(.red)
                                }
                                .buttonStyle(.plain)
                            }

                            Slider(
                                value: Binding(
                                    get: { min(25.0, max(0.5, weight)) },
                                    set: { neuro.setTopicWeight(topic, weight: $0) }
                                ),
                                in: 0.5...25.0,
                                step: 0.5
                            )
                            .tint(.red)
                        }
                        .padding(.vertical, 2)
                        .swipeActions(edge: .trailing) {
                            Button(role: .destructive) {
                                neuro.removeTopic(topic)
                            } label: {
                                Label("Remove", systemImage: "trash")
                            }
                            Button {
                                neuro.blockTopic(topic)
                                statusBanner = "Muted \"\(topic.capitalized)\"."
                            } label: {
                                Label("Mute", systemImage: "hand.raised.slash")
                            }
                            .tint(.orange)
                        }
                    }
                }
            } header: {
                Text("Customize Interests")
            } footer: {
                Text("Use the sliders or +/- buttons to tune how strongly each topic shapes your Home feed. Swipe left to mute or remove.")
            }

            Section {
                HStack(spacing: 8) {
                    TextField("Mute topic (show less of)…", text: $newBlockedText)
                        .textInputAutocapitalization(.never)
                        .submitLabel(.done)
                        .onSubmit { muteTopic() }

                    Button("Mute") { muteTopic() }
                        .font(.subheadline.weight(.bold))
                        .foregroundStyle(.orange)
                        .disabled(newBlockedText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }

                ForEach(neuro.blockedTopics, id: \.0) { topic, penalty in
                    HStack {
                        Image(systemName: "hand.raised.slash.fill")
                            .font(.caption)
                            .foregroundStyle(.orange)
                        Text(topic.capitalized)
                        Spacer()
                        Text(String(format: "-%.1f", penalty))
                            .font(.caption2.monospacedDigit())
                            .foregroundStyle(.secondary)
                        Button("Allow") {
                            neuro.unblockTopic(topic)
                        }
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(.blue)
                        .buttonStyle(.plain)
                    }
                }
            } header: {
                Text("Muted Topics")
            }

            Section("Channel Affinities") {
                if neuro.topChannels.isEmpty {
                    Text("No channel affinities learned yet.")
                        .foregroundStyle(.secondary)
                } else {
                    ForEach(neuro.topChannels, id: \.id) { ch in
                        VStack(alignment: .leading, spacing: 4) {
                            HStack {
                                Text(store.resolvedChannelName(channelId: ch.id, current: ch.name))
                                    .font(.subheadline.weight(.medium))
                                Spacer()
                                Text(String(format: "%.0f%%", ch.score * 100))
                                    .font(.caption.monospacedDigit())
                                    .foregroundStyle(.secondary)
                            }
                            Slider(
                                value: Binding(
                                    get: { ch.score },
                                    set: { neuro.setChannelAffinity(id: ch.id, score: $0) }
                                ),
                                in: 0.0...1.0,
                                step: 0.05
                            )
                        }
                        .swipeActions {
                            Button(role: .destructive) {
                                neuro.removeChannelAffinity(id: ch.id)
                            } label: {
                                Label("Reset", systemImage: "trash")
                            }
                        }
                    }
                }
            }

            if !neuro.suppressedChannels.isEmpty || !neuro.state.suppressedVideoIDs.isEmpty {
                Section("Blocked / Hidden Items") {
                    ForEach(neuro.suppressedChannels, id: \.id) { ch in
                        HStack {
                            Text(ch.name)
                            Spacer()
                            Button("Unblock") {
                                neuro.unblockChannel(id: ch.id)
                            }
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(.blue)
                            .buttonStyle(.plain)
                        }
                    }
                    if !neuro.state.suppressedVideoIDs.isEmpty {
                        Button("Clear \(neuro.state.suppressedVideoIDs.count) Hidden Videos") {
                            neuro.clearSuppressedVideos()
                            statusBanner = "Cleared hidden videos."
                        }
                    }
                }
            }

            Section("On-Device Engine Status") {
                LabeledContent("Active Context", value: neuro.currentBucketName)
                LabeledContent("Total Signals", value: "\(neuro.state.totalInteractions)")
                LabeledContent("Documents Indexed", value: "\(neuro.state.totalDocuments)")
                Text("Everything stays on your iPhone. FlowNeuro learns from your watches, likes, searches, skips, and manual adjustments without any account.")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }

            Section {
                Button("Apply & Refresh Home Feed") {
                    store.profileRevision += 1
                    statusBanner = "Home feed will reload with your updated taste."
                }
                .fontWeight(.semibold)

                Button("Reset Taste Profile", role: .destructive) {
                    showResetConfirm = true
                }
            }
        }
        .navigationTitle("Your Taste")
        .confirmationDialog("Reset all FlowNeuro learning data?", isPresented: $showResetConfirm, titleVisibility: .visible) {
            Button("Reset", role: .destructive) {
                neuro.reset()
                statusBanner = "Taste profile reset."
            }
            Button("Cancel", role: .cancel) {}
        }
    }

    private func addInterest() {
        let trimmed = newInterestText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        neuro.addOrBoostTopic(trimmed, weight: 6.0)
        newInterestText = ""
        statusBanner = "Added \"\(trimmed)\" to your interests."
    }

    private func muteTopic() {
        let trimmed = newBlockedText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        neuro.blockTopic(trimmed)
        newBlockedText = ""
        statusBanner = "Muted \"\(trimmed)\" from recommendations."
    }
}
