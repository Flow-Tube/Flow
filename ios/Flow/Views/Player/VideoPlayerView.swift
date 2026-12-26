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

                    if let resumeSecs = player.resumePromptSeconds, !showFull {
                        HStack(spacing: 10) {
                            Image(systemName: "clock.arrow.circlepath")
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(.white)
                            Text("Resume from \(FlowFormat.duration(resumeSecs))?")
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(.white)
                            Spacer()
                            Button("Resume") {
                                player.acceptResumePrompt()
                            }
                            .font(.caption.weight(.bold))
                            .foregroundStyle(.black)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 6)
                            .background(Color.white, in: Capsule())
                            .buttonStyle(.plain)

                            Button {
                                player.dismissResumePrompt()
                            } label: {
                                Image(systemName: "xmark")
                                    .font(.caption.weight(.bold))
                                    .foregroundStyle(.white.opacity(0.8))
                                    .frame(width: 26, height: 26)
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel("Dismiss resume prompt")
                        }
                        .padding(.horizontal, 14)
                        .padding(.vertical, 10)
                        .background(Color.black.opacity(0.88))
                        .transition(.move(edge: .top).combined(with: .opacity))
                    }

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
                        chapters: player.chapters,
                        topComments: Array(player.comments.prefix(8))
                    )
                    .environmentObject(player)
                    .environmentObject(store)
                    .presentationDetents([.medium, .large])
                    .presentationDragIndicator(.visible)
                    .presentationBackground(Color(.systemBackground))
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
                videoGravity: fillMode ? .resizeAspectFill : .resizeAspect,
                autoPiPEnabled: store.settings.autoPiPEnabled,
                onRestoreFromPiP: {
                    player.isVideoSheetPresented = true
                }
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
        let resolvedName = store.resolvedChannelName(channelId: video.channelId, current: video.channelName)
        let resolvedAvatar = store.resolvedChannelAvatar(channelId: video.channelId, current: video.channelAvatarURL)
        return HStack(spacing: 10) {
            ChannelAvatarView(
                channelId: video.channelId,
                channelName: resolvedName,
                avatarURL: resolvedAvatar,
                size: 36
            )

            Text(resolvedName)
                .font(.subheadline.weight(.semibold))
                .lineLimit(1)

            Spacer()

            if !video.channelId.isEmpty {
                Button {
                    store.toggleSubscription(
                        ChannelInfo(
                            id: video.channelId,
                            name: resolvedName,
                            handle: "",
                            avatarURL: resolvedAvatar,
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
                        Task { await player.loadCommentsIfNeeded() }
                    } label: {
                        Label("Summarize", systemImage: "sparkles")
                            .font(.caption.weight(.semibold))
                    }
                    .flowGlassButtonStyle()

                    if player.availableAudioTracks.count > 1 {
                        Menu {
                            ForEach(player.availableAudioTracks) { track in
                                Button {
                                    player.selectAudioTrack(id: track.id)
                                } label: {
                                    HStack {
                                        Text(track.displayName)
                                        if track.isSelected {
                                            Image(systemName: "checkmark")
                                        }
                                    }
                                }
                            }
                        } label: {
                            Label(player.activeAudioTrackName, systemImage: "waveform")
                                .font(.caption.weight(.semibold))
                                .lineLimit(1)
                        }
                        .flowGlassButtonStyle()
                    }

                    Button {
                        player.isVideoSheetPresented = false
                        player.isAudioMode = true
                        player.isMusicSheetPresented = true
                        Task { await player.fetchLyricsForCurrent() }
                    } label: {
                        Label("Listen", systemImage: "headphones")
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

                Section("Audio Track") {
                    if player.availableAudioTracks.isEmpty {
                        HStack {
                            Text("Original (Default)")
                                .foregroundStyle(.primary)
                            Spacer()
                            Image(systemName: "checkmark")
                                .foregroundStyle(.tint)
                                .fontWeight(.semibold)
                        }
                    } else {
                        ForEach(player.availableAudioTracks) { track in
                            Button {
                                player.selectAudioTrack(id: track.id)
                            } label: {
                                HStack {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(track.displayName)
                                            .foregroundStyle(.primary)
                                        if track.isOriginal {
                                            Text("Original audio")
                                                .font(.caption2)
                                                .foregroundStyle(.secondary)
                                        }
                                    }
                                    Spacer()
                                    if track.isSelected {
                                        Image(systemName: "checkmark")
                                            .foregroundStyle(.tint)
                                            .fontWeight(.semibold)
                                    }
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
                    Toggle("Auto PiP on Exit", isOn: $store.settings.autoPiPEnabled)
                        .onChange(of: store.settings.autoPiPEnabled) { _, _ in
                            store.save()
                        }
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
    let topComments: [CommentItem]

    @EnvironmentObject private var player: FlowPlayerManager
    @EnvironmentObject private var store: LocalStore
    @Environment(\.dismiss) private var dismiss

    @State private var result: VideoSummaryResult?
    @State private var messages: [SummaryChatMessage] = []
    @State private var isLoading = true
    @State private var question = ""
    @State private var isAsking = false

    var body: some View {
        VStack(spacing: 0) {
            // Solid opaque YouTube Ask-style header (no Liquid Glass)
            HStack(spacing: 10) {
                ZStack {
                    Circle()
                        .fill(Color.red.opacity(0.14))
                        .frame(width: 30, height: 30)
                    Image(systemName: "sparkles")
                        .font(.system(size: 14, weight: .bold))
                        .foregroundStyle(.red)
                }

                VStack(alignment: .leading, spacing: 1) {
                    Text("Ask")
                        .font(.headline.weight(.bold))
                        .foregroundStyle(.primary)
                    Text(result.map { "\($0.engineName) • \($0.sourceNote)" } ?? "Reading full video context…")
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }

                Spacer()

                Button {
                    dismiss()
                } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 13, weight: .bold))
                        .foregroundStyle(.primary)
                        .frame(width: 30, height: 30)
                        .background(Color(.tertiarySystemBackground), in: Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Close chat")
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .background(Color(.secondarySystemBackground))

            Divider()

            // Solid chat transcript
            ScrollViewReader { proxy in
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 14) {
                        if isLoading {
                            VStack(spacing: 12) {
                                ProgressView()
                                    .scaleEffect(1.1)
                                Text("Reading full transcript, chapters & description…")
                                    .font(.subheadline)
                                    .foregroundStyle(.secondary)
                                    .multilineTextAlignment(.center)
                            }
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 48)
                        } else {
                            // Video context card
                            HStack(spacing: 10) {
                                AsyncThumbView(url: video.highResThumbnailURL, cornerRadius: 8, maxPixelSize: 220)
                                    .frame(width: 72, height: 40)
                                    .clipped()
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(video.title)
                                        .font(.caption.weight(.semibold))
                                        .foregroundStyle(.primary)
                                        .lineLimit(2)
                                    if video.durationSeconds > 0 {
                                        Text(FlowFormat.duration(video.durationSeconds))
                                            .font(.caption2.monospacedDigit())
                                            .foregroundStyle(.secondary)
                                    }
                                }
                                Spacer(minLength: 0)
                            }
                            .padding(10)
                            .background(Color(.secondarySystemBackground), in: RoundedRectangle(cornerRadius: 12, style: .continuous))

                            ForEach(messages) { message in
                                chatBubble(message)
                                    .id(message.id)
                            }

                            if isAsking {
                                HStack(spacing: 8) {
                                    ProgressView()
                                        .scaleEffect(0.85)
                                    Text("Thinking…")
                                        .font(.subheadline)
                                        .foregroundStyle(.secondary)
                                }
                                .padding(.horizontal, 14)
                                .padding(.vertical, 10)
                                .background(Color(.secondarySystemBackground), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                                .id("typing-indicator")
                            }
                        }
                    }
                    .padding(14)
                }
                .background(Color(.systemBackground))
                .onChange(of: messages.count) { _, _ in
                    if let last = messages.last {
                        withAnimation(.easeOut(duration: 0.2)) {
                            proxy.scrollTo(last.id, anchor: .bottom)
                        }
                    }
                }
                .onChange(of: isAsking) { _, asking in
                    if asking {
                        withAnimation(.easeOut(duration: 0.2)) {
                            proxy.scrollTo("typing-indicator", anchor: .bottom)
                        }
                    }
                }
            }

            Divider()

            // Suggested prompt chips + solid pinned chat input bar
            VStack(spacing: 8) {
                if let suggestions = result?.promptSuggestions, !suggestions.isEmpty, !isLoading {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(suggestions, id: \.self) { prompt in
                                Button {
                                    submitQuestion(prompt)
                                } label: {
                                    Text(prompt)
                                        .font(.caption.weight(.medium))
                                        .foregroundStyle(.primary)
                                        .padding(.horizontal, 12)
                                        .padding(.vertical, 7)
                                        .background(Color(.tertiarySystemBackground), in: Capsule())
                                }
                                .buttonStyle(.plain)
                                .disabled(isAsking)
                            }
                        }
                        .padding(.horizontal, 14)
                    }
                }

                HStack(spacing: 10) {
                    TextField("Ask about this video…", text: $question, axis: .vertical)
                        .lineLimit(1...4)
                        .font(.subheadline)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 10)
                        .background(Color(.tertiarySystemBackground), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
                        .submitLabel(.send)
                        .onSubmit { submitQuestion() }

                    Button {
                        submitQuestion()
                    } label: {
                        Image(systemName: "arrow.up")
                            .font(.system(size: 15, weight: .bold))
                            .foregroundStyle(canSend ? Color(.systemBackground) : Color.secondary)
                            .frame(width: 36, height: 36)
                            .background(canSend ? Color.primary : Color(.tertiarySystemBackground), in: Circle())
                    }
                    .buttonStyle(.plain)
                    .disabled(!canSend)
                    .accessibilityLabel("Send message")
                }
                .padding(.horizontal, 14)
            }
            .padding(.top, 10)
            .padding(.bottom, 12)
            .background(Color(.secondarySystemBackground))
        }
        .background(Color(.systemBackground))
        .task {
            isLoading = true
            let summary = await VideoSummarizerService.shared.summarize(
                video: video,
                description: descriptionText,
                chapters: chapters,
                topComments: topComments,
                appleAIEnabled: store.settings.appleAIEnabled
            )
            result = summary

            var initialText = summary.summaryText
            if !summary.bulletPoints.isEmpty {
                initialText += "\n\n" + summary.bulletPoints.map { "• \($0)" }.joined(separator: "\n")
            }
            let chips = VideoSummarizerService.extractTimestamps(from: initialText)
            messages = [
                SummaryChatMessage(isUser: false, text: initialText, timestamps: chips)
            ]
            isLoading = false
        }
    }

    private var canSend: Bool {
        !isLoading && !isAsking && !question.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    @ViewBuilder
    private func chatBubble(_ message: SummaryChatMessage) -> some View {
        HStack {
            if message.isUser { Spacer(minLength: 44) }

            VStack(alignment: .leading, spacing: 8) {
                if !message.isUser {
                    HStack(spacing: 5) {
                        Image(systemName: "sparkles")
                            .font(.system(size: 10, weight: .bold))
                            .foregroundStyle(.red)
                        Text("Flow AI")
                            .font(.caption2.weight(.bold))
                            .foregroundStyle(.secondary)
                    }
                }

                TimestampedMessageText(
                    text: message.text,
                    isUser: message.isUser
                ) { seconds in
                    player.seek(to: seconds)
                    if !player.isPlaying {
                        player.player.play()
                        player.isPlaying = true
                    }
                }

                if !message.isUser && !message.timestamps.isEmpty {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 6) {
                            ForEach(message.timestamps.prefix(10)) { chip in
                                Button {
                                    player.seek(to: chip.seconds)
                                    if !player.isPlaying {
                                        player.player.play()
                                        player.isPlaying = true
                                    }
                                } label: {
                                    HStack(spacing: 4) {
                                        Image(systemName: "play.fill")
                                            .font(.system(size: 8))
                                        Text(chip.label)
                                            .font(.caption2.weight(.bold).monospacedDigit())
                                    }
                                    .foregroundStyle(.blue)
                                    .padding(.horizontal, 9)
                                    .padding(.vertical, 5)
                                    .background(Color.blue.opacity(0.12), in: Capsule())
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 11)
            .background(
                message.isUser ? Color.primary : Color(.secondarySystemBackground),
                in: RoundedRectangle(cornerRadius: 16, style: .continuous)
            )

            if !message.isUser { Spacer(minLength: 20) }
        }
    }

    private func submitQuestion(_ override: String? = nil) {
        let q = (override ?? question).trimmingCharacters(in: .whitespacesAndNewlines)
        guard !q.isEmpty, let ctx = result?.contextText, !isAsking else { return }
        if override == nil { question = "" }

        let historyTurns = messages.map { (isUser: $0.isUser, text: $0.text) }
        messages.append(SummaryChatMessage(isUser: true, text: q, timestamps: []))
        isAsking = true

        Task {
            let answer = await VideoSummarizerService.shared.ask(
                question: q,
                videoTitle: video.title,
                context: ctx,
                history: historyTurns,
                appleAIEnabled: store.settings.appleAIEnabled
            )
            let chips = VideoSummarizerService.extractTimestamps(from: answer)
            messages.append(SummaryChatMessage(isUser: false, text: answer, timestamps: chips))
            isAsking = false
        }
    }
}

/// Renders assistant text with inline clickable `[M:SS]` / `[H:MM:SS]` timestamp links
/// that seek the active AVPlayer directly.
private struct TimestampedMessageText: View {
    let text: String
    let isUser: Bool
    let onSeek: (Double) -> Void

    var body: some View {
        Text(attributedText)
            .font(.subheadline)
            .lineSpacing(3)
            .foregroundStyle(isUser ? Color(.systemBackground) : Color.primary)
            .tint(isUser ? Color(.systemBackground) : Color.blue)
            .environment(\.openURL, OpenURLAction { url in
                if url.scheme == "flowseek",
                   let host = url.host,
                   let secs = Double(host) {
                    onSeek(secs)
                    return .handled
                }
                return .systemAction
            })
    }

    private var attributedText: AttributedString {
        var result = AttributedString(text)
        guard !isUser else { return result }
        let pattern = #"\[?(\d{1,2}:\d{2}(?::\d{2})?)\]?"#
        guard let regex = try? NSRegularExpression(pattern: pattern) else { return result }
        let nsText = text as NSString
        let matches = regex.matches(in: text, range: NSRange(location: 0, length: nsText.length))
        for match in matches.reversed() {
            let label = nsText.substring(with: match.range(at: 1))
            let secs = FlowFormat.parseDuration(label)
            guard secs >= 0,
                  let swiftRange = Range(match.range, in: text),
                  let attrRange = Range(swiftRange, in: result),
                  let url = URL(string: "flowseek://\(secs)") else { continue }
            result[attrRange].link = url
            result[attrRange].foregroundColor = .blue
            result[attrRange].font = .subheadline.weight(.semibold).monospacedDigit()
        }
        return result
    }
}
