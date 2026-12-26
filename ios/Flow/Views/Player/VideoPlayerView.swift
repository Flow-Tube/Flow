import SwiftUI
import AVKit
import UIKit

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

    // Phase 3 overlay controls & gestures
    @State private var controlsVisible: Bool = true
    @State private var hideControlsTask: Task<Void, Never>?
    @State private var seekFeedback: String?
    @State private var seekFeedbackTask: Task<Void, Never>?
    @State private var isHolding2x: Bool = false
    @State private var speedBeforeHold: Double = 1.0
    @State private var isFullscreen: Bool = false
    @State private var dragOffsetY: CGFloat = 0

    private var video: VideoItem? { player.currentVideo }

    var body: some View {
        NavigationStack {
            GeometryReader { geo in
                let isLandscape = geo.size.width > geo.size.height
                let showFull = isFullscreen || isLandscape

                VStack(spacing: 0) {
                    videoViewport(isFull: showFull, containerSize: geo.size)

                    if !showFull {
                        ScrollView {
                            VStack(alignment: .leading, spacing: 14) {
                                if let video {
                                    // Exact Phase 3 order: title → views & date → channel row → action pills → comments preview → Up Next
                                    titleAndMeta(video)
                                    channelRow(video)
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

                                    commentsPreviewCard

                                    if !player.relatedVideos.isEmpty {
                                        relatedSection
                                    }
                                }
                            }
                            .padding(.horizontal, 14)
                            .padding(.top, 12)
                            .padding(.bottom, 32)
                        }
                    }
                }
                .offset(y: max(0, dragOffsetY))
                .animation(.interactiveSpring(), value: dragOffsetY)
                .background(showFull ? Color.black : Color(.systemBackground))
                .statusBarHidden(showFull)
            }
            .toolbar(.hidden, for: .navigationBar)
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
            .onAppear {
                scheduleAutoHide()
                Task { await player.loadCommentsIfNeeded() }
            }
            .onDisappear {
                hideControlsTask?.cancel()
                seekFeedbackTask?.cancel()
                if isFullscreen {
                    setOrientation(.portrait)
                }
            }
            .onChange(of: player.isPlaying) { _, playing in
                if playing {
                    scheduleAutoHide()
                } else {
                    hideControlsTask?.cancel()
                    withAnimation(.easeInOut(duration: 0.2)) { controlsVisible = true }
                }
            }
        }
    }

    // MARK: - Video Viewport with Overlay Controls, Gestures & Thin Red Timeline

    private func videoViewport(isFull: Bool, containerSize: CGSize) -> some View {
        let content = ZStack {
            Color.black

            // Single kept-alive AVPlayerLayer surface
            VideoSurfaceView(
                player: player.player,
                togglePiPTrigger: $togglePiP,
                videoGravity: fillMode ? .resizeAspectFill : .resizeAspect
            )

            // Split gesture layer: single tap toggles controls, double tap seeks -10/+10, hold plays 2x
            HStack(spacing: 0) {
                Color.clear
                    .contentShape(Rectangle())
                    .onTapGesture(count: 2) {
                        player.skipBy(-10)
                        showSeekFeedback("-10s")
                    }
                    .onTapGesture(count: 1) {
                        toggleControls()
                    }
                    .onLongPressGesture(
                        minimumDuration: 0.35,
                        maximumDistance: 40,
                        pressing: { handleHold2x(pressing: $0) },
                        perform: {}
                    )

                Color.clear
                    .contentShape(Rectangle())
                    .onTapGesture(count: 2) {
                        player.skipBy(10)
                        showSeekFeedback("+10s")
                    }
                    .onTapGesture(count: 1) {
                        toggleControls()
                    }
                    .onLongPressGesture(
                        minimumDuration: 0.35,
                        maximumDistance: 40,
                        pressing: { handleHold2x(pressing: $0) },
                        perform: {}
                    )
            }

            // Hold-for-2x badge
            if isHolding2x {
                HStack(spacing: 5) {
                    Text("2x")
                        .font(.caption.weight(.bold))
                    Image(systemName: "forward.fill")
                        .font(.caption2)
                }
                .foregroundStyle(.white)
                .padding(.horizontal, 12)
                .padding(.vertical, 6)
                .background(Color.black.opacity(0.68), in: Capsule())
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
                .padding(.top, isFull ? 20 : 12)
                .allowsHitTesting(false)
            }

            // Double-tap seek feedback
            if let seekFeedback {
                Text(seekFeedback)
                    .font(.subheadline.weight(.bold))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 8)
                    .background(Color.black.opacity(0.68), in: Capsule())
                    .allowsHitTesting(false)
            }

            // Loading / Error states
            if player.isLoading {
                ProgressView()
                    .tint(.white)
                    .scaleEffect(1.3)
                    .allowsHitTesting(false)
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

            // Auto-hiding overlay controls
            if controlsVisible {
                overlayControls(isFull: isFull)
                    .transition(.opacity)
            }

            // SponsorBlock manual skip button (when category action = Skip Button)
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
                .padding(.trailing, 12)
                .padding(.bottom, 34)
            }

            // Thin red timeline with SponsorBlock colors & chapter breaks pinned to bottom edge
            thinRedTimeline
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
        }
        .gesture(
            DragGesture(minimumDistance: 24)
                .onChanged { value in
                    guard !isFull, value.translation.height > 0,
                          abs(value.translation.height) > abs(value.translation.width) else { return }
                    dragOffsetY = value.translation.height
                }
                .onEnded { value in
                    guard !isFull else { return }
                    if value.translation.height > 110 {
                        // Dismiss into mini player while keeping the single AVPlayer alive.
                        dismiss()
                    }
                    dragOffsetY = 0
                }
        )

        if isFull {
            return AnyView(content.frame(width: containerSize.width, height: containerSize.height))
        } else {
            return AnyView(content.aspectRatio(16.0 / 9.0, contentMode: .fit))
        }
    }

    private func overlayControls(isFull: Bool) -> some View {
        ZStack {
            Color.black.opacity(0.32)
                .allowsHitTesting(false)

            VStack {
                // Top bar: minimize, AirPlay, PiP, quality/settings
                HStack(spacing: 14) {
                    Button {
                        if isFull {
                            isFullscreen = false
                            setOrientation(.portrait)
                        } else {
                            dismiss()
                        }
                    } label: {
                        Image(systemName: "chevron.down")
                            .font(.body.weight(.bold))
                            .foregroundStyle(.white)
                            .frame(width: 34, height: 34)
                    }
                    .accessibilityLabel("Minimize player")

                    Spacer()

                    AirPlayButton(tintColor: .white)
                        .frame(width: 28, height: 28)

                    Button {
                        togglePiP = true
                        scheduleAutoHide()
                    } label: {
                        Image(systemName: "pip.enter")
                            .font(.body.weight(.semibold))
                            .foregroundStyle(.white)
                            .frame(width: 32, height: 32)
                    }
                    .accessibilityLabel("Picture in Picture")

                    Button {
                        showQualityPicker = true
                        hideControlsTask?.cancel()
                    } label: {
                        Image(systemName: "gearshape.fill")
                            .font(.body.weight(.semibold))
                            .foregroundStyle(.white)
                            .frame(width: 32, height: 32)
                    }
                    .accessibilityLabel("Quality and playback settings")
                }
                .padding(.horizontal, 12)
                .padding(.top, isFull ? 16 : 8)

                Spacer()

                // Center transport controls
                HStack(spacing: 38) {
                    Button {
                        player.skipBy(-10)
                        showSeekFeedback("-10s")
                        scheduleAutoHide()
                    } label: {
                        Image(systemName: "gobackward.10")
                            .font(.title2.weight(.semibold))
                            .foregroundStyle(.white)
                            .frame(width: 44, height: 44)
                            .background(Color.black.opacity(0.45), in: Circle())
                    }

                    Button {
                        player.togglePlayPause()
                        scheduleAutoHide()
                    } label: {
                        Image(systemName: player.isPlaying ? "pause.fill" : "play.fill")
                            .font(.title.weight(.bold))
                            .foregroundStyle(.white)
                            .frame(width: 58, height: 58)
                            .background(Color.black.opacity(0.55), in: Circle())
                    }

                    Button {
                        player.skipBy(10)
                        showSeekFeedback("+10s")
                        scheduleAutoHide()
                    } label: {
                        Image(systemName: "goforward.10")
                            .font(.title2.weight(.semibold))
                            .foregroundStyle(.white)
                            .frame(width: 44, height: 44)
                            .background(Color.black.opacity(0.45), in: Circle())
                    }
                }

                Spacer()

                // Bottom row: time + quality badge + fullscreen toggle
                HStack(spacing: 8) {
                    Text("\(FlowFormat.duration(isScrubbing ? scrubValue : player.currentTime)) / \(FlowFormat.duration(player.duration))")
                        .font(.caption.weight(.semibold).monospacedDigit())
                        .foregroundStyle(.white)

                    Spacer()

                    Button {
                        showQualityPicker = true
                        hideControlsTask?.cancel()
                    } label: {
                        Text(player.currentQualityBadge)
                            .font(.caption2.weight(.bold))
                            .foregroundStyle(.white)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(Color.black.opacity(0.5), in: Capsule())
                    }

                    Button {
                        isFullscreen.toggle()
                        setOrientation(isFullscreen ? .landscapeRight : .portrait)
                        scheduleAutoHide()
                    } label: {
                        Image(systemName: isFull ? "arrow.down.right.and.arrow.up.left" : "arrow.up.left.and.arrow.down.right")
                            .font(.caption.weight(.bold))
                            .foregroundStyle(.white)
                            .frame(width: 30, height: 30)
                    }
                    .accessibilityLabel(isFull ? "Exit fullscreen" : "Enter fullscreen")
                }
                .padding(.horizontal, 12)
                .padding(.bottom, 16)
            }
        }
    }

    private var thinRedTimeline: some View {
        let total = max(1.0, player.duration)
        let current = isScrubbing ? scrubValue : player.currentTime
        let progress = max(0.0, min(1.0, current / total))

        return GeometryReader { geo in
            let width = max(1, geo.size.width)
            ZStack(alignment: .leading) {
                // Track
                Rectangle()
                    .fill(Color.white.opacity(0.32))
                    .frame(height: isScrubbing ? 5 : 3)

                // Red progress bar
                Rectangle()
                    .fill(Color.red)
                    .frame(width: width * progress, height: isScrubbing ? 5 : 3)

                // SponsorBlock segments
                if !player.sponsorSegments.isEmpty && player.duration > 0 {
                    ForEach(player.sponsorSegments) { seg in
                        let startFrac = max(0, min(1, seg.startSeconds / total))
                        let endFrac = max(startFrac, min(1, seg.endSeconds / total))
                        Rectangle()
                            .fill(FlowPalette.sponsorColor(for: seg.category))
                            .frame(width: max(3, width * (endFrac - startFrac)), height: isScrubbing ? 5 : 3)
                            .offset(x: width * startFrac)
                    }
                }

                // Chapter break ticks
                if !player.chapters.isEmpty && player.duration > 0 {
                    ForEach(player.chapters) { chapter in
                        if chapter.startSeconds > 1 {
                            let frac = max(0, min(1, chapter.startSeconds / total))
                            Rectangle()
                                .fill(Color.black.opacity(0.85))
                                .frame(width: 2, height: isScrubbing ? 7 : 5)
                                .offset(x: width * frac)
                        }
                    }
                }

                // Scrub thumb
                Circle()
                    .fill(Color.red)
                    .frame(width: controlsVisible || isScrubbing ? 13 : 0, height: controlsVisible || isScrubbing ? 13 : 0)
                    .offset(x: max(0, min(width - 13, (width * progress) - 6.5)))
            }
            .frame(maxHeight: .infinity, alignment: .bottom)
            .contentShape(Rectangle())
            .gesture(
                DragGesture(minimumDistance: 0)
                    .onChanged { value in
                        isScrubbing = true
                        hideControlsTask?.cancel()
                        let frac = max(0, min(1, value.location.x / width))
                        scrubValue = frac * total
                    }
                    .onEnded { value in
                        let frac = max(0, min(1, value.location.x / width))
                        player.seek(to: frac * total)
                        isScrubbing = false
                        scheduleAutoHide()
                    }
            )
        }
        .frame(height: 18)
    }

    // MARK: - Below-Video Sections (YouTube order)

    private func titleAndMeta(_ video: VideoItem) -> some View {
        Button {
            showDescription = true
        } label: {
            VStack(alignment: .leading, spacing: 5) {
                Text(video.title)
                    .font(.headline)
                    .foregroundStyle(.primary)
                    .multilineTextAlignment(.leading)
                    .frame(maxWidth: .infinity, alignment: .leading)

                HStack(spacing: 6) {
                    if let votes = player.voteCounts {
                        Text("\(FlowFormat.compactCount(votes.viewCount)) views")
                    } else if !video.viewCountText.isEmpty {
                        Text(video.viewCountText)
                    }
                    if !video.publishedText.isEmpty {
                        Text("• \(video.publishedText)")
                    }
                    Text("...more")
                        .fontWeight(.semibold)
                        .foregroundStyle(.primary)
                }
                .font(.caption)
                .foregroundStyle(.secondary)
            }
        }
        .buttonStyle(.plain)
    }

    private func channelRow(_ video: VideoItem) -> some View {
        HStack(spacing: 10) {
            if !video.channelAvatarURL.isEmpty, let avatarURL = URL(string: video.channelAvatarURL) {
                AsyncThumbView(url: avatarURL, cornerRadius: 18, maxPixelSize: 120)
                    .frame(width: 36, height: 36)
                    .clipShape(Circle())
            } else {
                Circle()
                    .fill(Color.secondary.opacity(0.25))
                    .frame(width: 36, height: 36)
                    .overlay(
                        Text(String(video.channelName.prefix(1)).uppercased())
                            .font(.subheadline.bold())
                            .foregroundStyle(.primary)
                    )
            }

            Text(video.channelName)
                .font(.subheadline.weight(.semibold))
                .lineLimit(1)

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
                        .font(.caption.weight(.bold))
                        .padding(.horizontal, 14)
                        .padding(.vertical, 7)
                }
                .flowGlassProminentButtonStyle()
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

    private var commentsPreviewCard: some View {
        Button {
            showComments = true
            Task { await player.loadCommentsIfNeeded() }
        } label: {
            VStack(alignment: .leading, spacing: 6) {
                HStack {
                    Text("Comments")
                        .font(.subheadline.weight(.bold))
                        .foregroundStyle(.primary)
                    if !player.comments.isEmpty {
                        Text("\(player.comments.count)")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                    Spacer()
                    Image(systemName: "chevron.right")
                        .font(.caption2)
                        .foregroundStyle(.tertiary)
                }

                if let first = player.comments.first {
                    Text("\(first.author): \(first.text)")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                } else if player.isLoadingComments {
                    Text("Loading top comment…")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                } else {
                    Text("Tap to read comments")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            }
            .padding(12)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Color.secondary.opacity(0.10), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        }
        .buttonStyle(.plain)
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
                            .background(Color.secondary.opacity(0.10), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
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

    // MARK: - Sheets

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

    // MARK: - Gesture & Control Helpers

    private func toggleControls() {
        withAnimation(.easeInOut(duration: 0.2)) {
            controlsVisible.toggle()
        }
        if controlsVisible {
            scheduleAutoHide()
        } else {
            hideControlsTask?.cancel()
        }
    }

    private func scheduleAutoHide() {
        hideControlsTask?.cancel()
        guard player.isPlaying else { return }
        hideControlsTask = Task {
            try? await Task.sleep(nanoseconds: 3_500_000_000)
            guard !Task.isCancelled, player.isPlaying, !isScrubbing else { return }
            withAnimation(.easeInOut(duration: 0.25)) {
                controlsVisible = false
            }
        }
    }

    private func showSeekFeedback(_ text: String) {
        seekFeedbackTask?.cancel()
        seekFeedback = text
        seekFeedbackTask = Task {
            try? await Task.sleep(nanoseconds: 750_000_000)
            if !Task.isCancelled {
                seekFeedback = nil
            }
        }
    }

    private func handleHold2x(pressing: Bool) {
        if pressing {
            if !isHolding2x {
                speedBeforeHold = player.playbackSpeed
                isHolding2x = true
                player.setSpeed(2.0)
            }
        } else if isHolding2x {
            isHolding2x = false
            player.setSpeed(speedBeforeHold)
        }
    }

    private func setOrientation(_ mask: UIInterfaceOrientationMask) {
        guard let scene = UIApplication.shared.connectedScenes.first as? UIWindowScene else { return }
        scene.requestGeometryUpdate(.iOS(interfaceOrientations: mask)) { _ in }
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
                        .background(Color(.secondarySystemBackground), in: RoundedRectangle(cornerRadius: 14, style: .continuous))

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
                            .background(Color(.secondarySystemBackground), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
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
