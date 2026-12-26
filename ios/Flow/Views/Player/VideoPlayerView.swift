import SwiftUI
import AVKit

struct VideoPlayerView: View {
    @EnvironmentObject private var store: LocalStore
    @EnvironmentObject private var player: FlowPlayerManager
    @EnvironmentObject private var neuro: FlowNeuroEngine
    @EnvironmentObject private var downloads: DownloadManager
    @Environment(\.dismiss) private var dismiss

    @State private var togglePiP: Bool = false
    @State private var showComments: Bool = false
    @State private var showQualityPicker: Bool = false
    @State private var showDescription: Bool = false
    @State private var showSummary: Bool = false
    @State private var isScrubbing: Bool = false
    @State private var scrubValue: Double = 0
    @State private var fillMode: Bool = false

    private var video: VideoItem? { player.currentVideo }

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                videoViewport
                scrubBar

                ScrollView {
                    VStack(alignment: .leading, spacing: 16) {
                        if let video {
                            titleAndMeta(video)
                            actionBar(video)
                            if let toast = player.activeSponsorToast {
                                Text(toast)
                                    .font(.caption.weight(.semibold))
                                    .padding(.horizontal, 12)
                                    .padding(.vertical, 6)
                                    .flowGlassCapsule()
                            }
                            if !player.chapters.isEmpty {
                                chaptersStrip
                            }
                            if !player.relatedVideos.isEmpty {
                                relatedSection
                            }
                        }
                    }
                    .padding()
                }
            }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button {
                        dismiss()
                    } label: {
                        Image(systemName: "chevron.down")
                            .font(.body.weight(.semibold))
                    }
                }
                ToolbarItem(placement: .topBarTrailing) {
                    HStack(spacing: 12) {
                        AirPlayButton(tintColor: .label)
                            .frame(width: 28, height: 28)
                        Button {
                            togglePiP = true
                        } label: {
                            Image(systemName: "pip.enter")
                        }
                        Button {
                            showQualityPicker = true
                        } label: {
                            Image(systemName: "slider.horizontal.3")
                        }
                    }
                }
            }
            .sheet(isPresented: $showComments) {
                commentsSheet
                    .presentationDetents([.medium, .large])
            }
            .sheet(isPresented: $showDescription) {
                descriptionSheet
                    .presentationDetents([.medium, .large])
            }
            .sheet(isPresented: $showQualityPicker) {
                qualityAndSpeedSheet
                    .presentationDetents([.medium, .large])
            }
            .sheet(isPresented: $showSummary) {
                if let video {
                    VideoSummarySheet(
                        video: video,
                        descriptionText: player.currentResolution?.descriptionText ?? video.descriptionSnippet,
                        chapters: player.chapters
                    )
                    .presentationDetents([.medium, .large])
                }
            }
        }
    }

    private var qualityAndSpeedSheet: some View {
        NavigationStack {
            List {
                Section("Video Quality (HLS / Default)") {
                    ForEach(VideoQualityCap.allCases) { cap in
                        Button {
                            player.setQualityCap(cap)
                        } label: {
                            HStack {
                                Text(cap.displayName)
                                    .foregroundStyle(.primary)
                                Spacer()
                                if player.activeQualityCap == cap {
                                    Image(systemName: "checkmark")
                                        .foregroundStyle(.tint)
                                        .fontWeight(.semibold)
                                }
                            }
                        }
                    }
                }

                if let options = player.currentResolution?.videoOptions, !options.isEmpty {
                    Section("Direct Stream Sources") {
                        ForEach(options) { opt in
                            Button {
                                player.switchQuality(opt, cap: .auto)
                            } label: {
                                HStack {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(opt.label)
                                            .foregroundStyle(.primary)
                                        Text(opt.clientName)
                                            .font(.caption2)
                                            .foregroundStyle(.secondary)
                                    }
                                    Spacer()
                                    if player.selectedQuality?.id == opt.id {
                                        Image(systemName: "checkmark")
                                            .foregroundStyle(.tint)
                                            .fontWeight(.semibold)
                                    }
                                }
                            }
                        }
                    }
                }

                if let audioOpts = player.currentResolution?.audioOptions, !audioOpts.isEmpty {
                    Section("Audio Only (M4A)") {
                        ForEach(audioOpts) { opt in
                            Button {
                                player.switchQuality(opt, cap: .audioOnly)
                            } label: {
                                HStack {
                                    Text(opt.label)
                                        .foregroundStyle(.primary)
                                    Spacer()
                                    if player.selectedQuality?.id == opt.id {
                                        Image(systemName: "checkmark")
                                            .foregroundStyle(.tint)
                                            .fontWeight(.semibold)
                                    }
                                }
                            }
                        }
                    }
                }

                Section("Playback Speed & Fit") {
                    Picker("Speed", selection: Binding(
                        get: { player.playbackSpeed },
                        set: { player.setSpeed($0) }
                    )) {
                        ForEach([0.5, 0.75, 1.0, 1.25, 1.5, 1.75, 2.0], id: \.self) { speed in
                            Text(String(format: "%.2gx", speed)).tag(speed)
                        }
                    }
                    Toggle("Fill Screen (Zoom Crop)", isOn: $fillMode)
                }
            }
            .navigationTitle("Quality & Playback")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { showQualityPicker = false }
                }
            }
        }
    }

    private var videoViewport: some View {
        ZStack {
            Color.black
            VideoSurfaceView(
                player: player.player,
                togglePiPTrigger: $togglePiP,
                videoGravity: fillMode ? .resizeAspectFill : .resizeAspect
            )
            if player.isLoading {
                ProgressView()
                    .tint(.white)
                    .scaleEffect(1.3)
            } else if let error = player.errorMessage {
                VStack(spacing: 10) {
                    Image(systemName: "exclamationmark.triangle.fill")
                        .font(.title)
                        .foregroundStyle(.yellow)
                    Text(error)
                        .font(.caption)
                        .foregroundStyle(.white)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal)
                }
            }

            if let skipSeg = player.activeSkipButtonSegment {
                Button {
                    player.seek(to: skipSeg.endSeconds + 0.1)
                    player.activeSkipButtonSegment = nil
                } label: {
                    Label("Skip \(skipSeg.label)", systemImage: "forward.end.fill")
                        .font(.subheadline.weight(.semibold))
                        .padding(.horizontal, 14)
                        .padding(.vertical, 8)
                }
                .flowGlassProminentButtonStyle()
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
                .padding(12)
            }
        }
        .aspectRatio(16.0 / 9.0, contentMode: .fit)
    }

    private var scrubBar: some View {
        VStack(spacing: 4) {
            ZStack(alignment: .leading) {
                if player.duration > 0 && !player.sponsorSegments.isEmpty {
                    GeometryReader { geo in
                        ForEach(player.sponsorSegments) { seg in
                            let startFrac = max(0, min(1, seg.startSeconds / player.duration))
                            let endFrac = max(startFrac, min(1, seg.endSeconds / player.duration))
                            Rectangle()
                                .fill(FlowPalette.sponsorColor(for: seg.category).opacity(0.85))
                                .frame(width: max(3, geo.size.width * (endFrac - startFrac)), height: 4)
                                .offset(x: geo.size.width * startFrac)
                        }
                    }
                    .frame(height: 4)
                }
            }
            Slider(
                value: Binding(
                    get: { isScrubbing ? scrubValue : player.currentTime },
                    set: { scrubValue = $0 }
                ),
                in: 0...max(1, player.duration),
                onEditingChanged: { editing in
                    isScrubbing = editing
                    if !editing {
                        player.seek(to: scrubValue)
                    }
                }
            )
            HStack {
                Text(FlowFormat.duration(isScrubbing ? scrubValue : player.currentTime))
                    .frame(minWidth: 44, alignment: .leading)
                Spacer()
                FlowGlassGroup(spacing: 10) {
                    HStack(spacing: 14) {
                        Button { player.skipBy(-10) } label: {
                            Image(systemName: "gobackward.10")
                                .font(.body.weight(.semibold))
                                .frame(width: 36, height: 36)
                        }
                        .buttonStyle(.plain)
                        .flowGlassCapsule(interactive: true)

                        Button { player.togglePlayPause() } label: {
                            Image(systemName: player.isPlaying ? "pause.fill" : "play.fill")
                                .font(.title3.weight(.bold))
                                .frame(width: 44, height: 36)
                        }
                        .buttonStyle(.plain)
                        .flowGlassCapsule(interactive: true)

                        Button { player.skipBy(10) } label: {
                            Image(systemName: "goforward.10")
                                .font(.body.weight(.semibold))
                                .frame(width: 36, height: 36)
                        }
                        .buttonStyle(.plain)
                        .flowGlassCapsule(interactive: true)
                    }
                }
                .foregroundStyle(.primary)
                Spacer()
                Button {
                    showQualityPicker = true
                } label: {
                    Text(player.currentQualityBadge)
                        .font(.caption2.weight(.bold))
                        .padding(.horizontal, 8)
                        .padding(.vertical, 4)
                }
                .buttonStyle(.plain)
                .flowGlassCapsule(interactive: true)
                Text(FlowFormat.duration(player.duration))
                    .frame(minWidth: 44, alignment: .trailing)
            }
            .font(.caption.monospacedDigit())
            .foregroundStyle(.secondary)
        }
        .padding(.horizontal)
        .padding(.vertical, 8)
    }

    private func titleAndMeta(_ video: VideoItem) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Button {
                showDescription = true
            } label: {
                Text(video.title)
                    .font(.headline)
                    .foregroundStyle(.primary)
                    .multilineTextAlignment(.leading)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            .buttonStyle(.plain)

            HStack(spacing: 8) {
                Text(video.channelName)
                    .font(.subheadline.weight(.semibold))
                if let votes = player.voteCounts {
                    Text("• \(FlowFormat.compactCount(votes.viewCount)) views")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                } else if !video.viewCountText.isEmpty {
                    Text("• \(video.viewCountText)")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                Spacer()
                if !video.channelId.isEmpty {
                    Button {
                        store.toggleSubscription(
                            ChannelInfo(
                                id: video.channelId,
                                name: video.channelName,
                                handle: "",
                                avatarURL: "",
                                bannerURL: "",
                                subscriberCountText: "",
                                descriptionText: ""
                            )
                        )
                    } label: {
                        Text(store.isSubscribed(video.channelId) ? "Subscribed" : "Subscribe")
                            .font(.caption.weight(.semibold))
                    }
                    .flowGlassProminentButtonStyle()
                }
            }
        }
    }

    private func actionBar(_ video: VideoItem) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            FlowGlassGroup(spacing: 8) {
                HStack(spacing: 8) {
                    Button {
                        store.toggleFavorite(video)
                        neuro.recordLike(video: video)
                    } label: {
                        Label(
                            player.voteCounts.map { FlowFormat.compactCount($0.likes) } ?? (store.isFavorite(video.id) ? "Liked" : "Like"),
                            systemImage: store.isFavorite(video.id) ? "hand.thumbsup.fill" : "hand.thumbsup"
                        )
                        .font(.caption.weight(.semibold))
                    }
                    .flowGlassButtonStyle()

                    if let votes = player.voteCounts, store.settings.returnYouTubeDislikeEnabled {
                        Label(FlowFormat.compactCount(votes.dislikes), systemImage: "hand.thumbsdown")
                            .font(.caption.weight(.semibold))
                            .padding(.horizontal, 12)
                            .padding(.vertical, 8)
                            .flowGlassCapsule()
                    }

                    Button {
                        showSummary = true
                    } label: {
                        Label("Summarize", systemImage: "sparkles")
                            .font(.caption.weight(.semibold))
                    }
                    .flowGlassButtonStyle()

                    Button {
                        showComments = true
                        Task { await player.loadCommentsIfNeeded() }
                    } label: {
                        Label("Comments", systemImage: "bubble.right")
                            .font(.caption.weight(.semibold))
                    }
                    .flowGlassButtonStyle()

                    Button {
                        player.isVideoSheetPresented = false
                        player.isAudioMode = true
                        player.isMusicSheetPresented = true
                        Task { await player.fetchLyricsForCurrent() }
                    } label: {
                        Label("Audio", systemImage: "headphones")
                            .font(.caption.weight(.semibold))
                    }
                    .flowGlassButtonStyle()

                    Button {
                        Task { await downloads.download(video: video, audioOnly: false) }
                    } label: {
                        Label(
                            downloads.activeDownloads.contains(video.id) ? "Saving…" : (store.download(for: video.id) != nil ? "Saved" : "Save"),
                            systemImage: store.download(for: video.id) != nil ? "checkmark.circle.fill" : "arrow.down.circle"
                        )
                        .font(.caption.weight(.semibold))
                    }
                    .flowGlassButtonStyle()
                }
            }
        }
    }

    private var chaptersStrip: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Chapters")
                .font(.subheadline.bold())
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 10) {
                    ForEach(player.chapters) { chapter in
                        Button {
                            player.seek(to: chapter.startSeconds)
                        } label: {
                            VStack(alignment: .leading, spacing: 3) {
                                Text(chapter.title)
                                    .font(.caption.weight(.semibold))
                                    .lineLimit(1)
                                Text(FlowFormat.duration(chapter.startSeconds))
                                    .font(.caption2.monospacedDigit())
                                    .foregroundStyle(.secondary)
                            }
                            .padding(.horizontal, 12)
                            .padding(.vertical, 8)
                            .flowGlassRounded(cornerRadius: 12, interactive: true)
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
    }

    private var relatedSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Up Next")
                .font(.subheadline.bold())
            ForEach(player.relatedVideos.prefix(20)) { rel in
                CompactVideoRow(video: rel)
            }
        }
    }

    private var descriptionSheet: some View {
        NavigationStack {
            ScrollView {
                Text(player.currentResolution?.descriptionText ?? video?.descriptionSnippet ?? "No description available.")
                    .font(.subheadline)
                    .padding()
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            .navigationTitle("Description")
            .navigationBarTitleDisplayMode(.inline)
        }
    }

    private var commentsSheet: some View {
        NavigationStack {
            Group {
                if player.isLoadingComments {
                    ProgressView("Loading comments…")
                } else if player.comments.isEmpty {
                    ContentUnavailableView("No Comments", systemImage: "bubble.right")
                } else {
                    List(player.comments) { comment in
                        VStack(alignment: .leading, spacing: 6) {
                            HStack {
                                Text(comment.author)
                                    .font(.caption.weight(.semibold))
                                Spacer()
                                Text(comment.publishedText)
                                    .font(.caption2)
                                    .foregroundStyle(.secondary)
                            }
                            Text(comment.text)
                                .font(.subheadline)
                            if !comment.likeCountText.isEmpty {
                                Label(comment.likeCountText, systemImage: "hand.thumbsup")
                                    .font(.caption2)
                                    .foregroundStyle(.secondary)
                            }
                        }
                        .padding(.vertical, 2)
                    }
                    .listStyle(.plain)
                }
            }
            .navigationTitle("Comments")
            .navigationBarTitleDisplayMode(.inline)
        }
    }
}

private struct VideoSummarySheet: View {
    let video: VideoItem
    let descriptionText: String
    let chapters: [ChapterItem]

    @State private var result: VideoSummaryResult?
    @State private var isLoading = true
    @State private var question = ""
    @State private var isAsking = false
    @State private var qaItems: [(q: String, a: String)] = []

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    if isLoading {
                        VStack(spacing: 12) {
                            ProgressView()
                                .scaleEffect(1.2)
                            Text("Summarizing with on-device AI…")
                                .font(.subheadline)
                                .foregroundStyle(.secondary)
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 48)
                    } else if let result {
                        HStack(spacing: 6) {
                            Image(systemName: "sparkles")
                                .foregroundStyle(.tint)
                            Text(result.engineName)
                                .font(.caption.weight(.bold))
                            Text("• \(result.sourceNote)")
                                .font(.caption2)
                                .foregroundStyle(.secondary)
                        }

                        VStack(alignment: .leading, spacing: 8) {
                            Text("Summary")
                                .font(.headline)
                            Text(result.summaryText)
                                .font(.subheadline)
                                .lineSpacing(3)
                        }
                        .padding(14)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .flowGlassRounded(cornerRadius: 16)

                        if !result.bulletPoints.isEmpty {
                            VStack(alignment: .leading, spacing: 8) {
                                Text("Key Takeaways")
                                    .font(.headline)
                                ForEach(Array(result.bulletPoints.enumerated()), id: \.offset) { _, point in
                                    HStack(alignment: .top, spacing: 8) {
                                        Text("•")
                                            .fontWeight(.bold)
                                            .foregroundStyle(.tint)
                                        Text(point)
                                            .font(.subheadline)
                                    }
                                }
                            }
                            .padding(14)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .flowGlassRounded(cornerRadius: 16)
                        }

                        VStack(alignment: .leading, spacing: 10) {
                            Text("Ask About This Video")
                                .font(.headline)

                            HStack(spacing: 8) {
                                TextField("Ask a question…", text: $question)
                                    .textFieldStyle(.roundedBorder)
                                    .submitLabel(.send)
                                    .onSubmit { submitQuestion() }

                                Button {
                                    submitQuestion()
                                } label: {
                                    if isAsking {
                                        ProgressView()
                                    } else {
                                        Image(systemName: "arrow.up.circle.fill")
                                            .font(.title2)
                                    }
                                }
                                .disabled(isAsking || question.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                            }

                            ForEach(Array(qaItems.enumerated()), id: \.offset) { _, pair in
                                VStack(alignment: .leading, spacing: 4) {
                                    Text(pair.q)
                                        .font(.caption.weight(.bold))
                                        .foregroundStyle(.secondary)
                                    Text(pair.a)
                                        .font(.subheadline)
                                }
                                .padding(10)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .flowGlassRounded(cornerRadius: 12)
                            }
                        }
                    }
                }
                .padding()
            }
            .navigationTitle("AI Summary")
            .navigationBarTitleDisplayMode(.inline)
            .task {
                isLoading = true
                result = await VideoSummarizerService.shared.summarize(
                    video: video,
                    description: descriptionText,
                    chapters: chapters
                )
                isLoading = false
            }
        }
    }

    private func submitQuestion() {
        let q = question.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !q.isEmpty, let ctx = result?.contextText else { return }
        question = ""
        isAsking = true
        Task {
            let answer = await VideoSummarizerService.shared.ask(question: q, videoTitle: video.title, context: ctx)
            qaItems.insert((q: q, a: answer), at: 0)
            isAsking = false
        }
    }
}
