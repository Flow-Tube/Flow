import Foundation
import AVFoundation
import MediaPlayer
import UIKit
import Combine

struct AudioTrackChoice: Identifiable, Equatable {
    let id: String
    let displayName: String
    let isOriginal: Bool
    let isSelected: Bool
    let isHLS: Bool
}

@MainActor
final class FlowPlayerManager: ObservableObject {
    static let shared = FlowPlayerManager()

    let player = AVPlayer()

    // MARK: - Published State

    @Published var currentVideo: VideoItem?
    @Published var currentResolution: StreamResolution?
    @Published var selectedQuality: StreamOption?
    @Published var activeQualityCap: VideoQualityCap = .auto
    @Published var isAudioMode: Bool = false
    @Published var isPlaying: Bool = false
    @Published var isLoading: Bool = false
    @Published var errorMessage: String?

    @Published var currentTime: Double = 0
    @Published var duration: Double = 0
    @Published var playbackSpeed: Double = 1.0
    @Published var isMutedBySponsorBlock: Bool = false

    @Published var queue: [VideoItem] = []
    @Published var queueIndex: Int = -1
    @Published var shuffleEnabled: Bool = false
    @Published var repeatMode: RepeatMode = .off

    @Published var relatedVideos: [VideoItem] = []
    @Published var chapters: [ChapterItem] = []
    @Published var comments: [CommentItem] = []
    @Published var isLoadingComments: Bool = false
    @Published var sponsorSegments: [SponsorBlockSegment] = []
    @Published var activeSponsorToast: String?
    @Published var activeSkipButtonSegment: SponsorBlockSegment?
    @Published var voteCounts: VoteCounts?
    @Published var lyrics: LyricsResult?
    @Published var isLoadingLyrics: Bool = false
    @Published var availableAudioTracks: [AudioTrackChoice] = []
    @Published var activeAudioTrackName: String = "Original"

    @Published var isVideoSheetPresented: Bool = false
    @Published var isMusicSheetPresented: Bool = false
    @Published var resumePromptSeconds: Double? = nil
    @Published var pendingShortID: String?
    @Published var pendingShortQueue: [VideoItem] = []
    @Published var shouldOpenShortsTab: Bool = false

    @Published var sleepTimerRemaining: Int? = nil

    private var timeObserver: Any?
    private var endObserver: NSObjectProtocol?
    private var statusObservation: NSKeyValueObservation?
    private var skippedSegmentIDs: Set<String> = []
    private var commentsToken: String?
    private var lastSavedHistoryAt: Date = .distantPast
    private var sleepTimerTask: Task<Void, Never>?
    private var toastTask: Task<Void, Never>?
    private var resumePromptTask: Task<Void, Never>?
    private var currentLoadToken = UUID()
    private var hlsAudioOptionMap: [String: AVMediaSelectionOption] = [:]
    private var m4aAudioOptionMap: [String: StreamOption] = [:]
    private var audibleGroup: AVMediaSelectionGroup?

    private init() {
        player.automaticallyWaitsToMinimizeStalling = true
        playbackSpeed = LocalStore.shared.settings.defaultPlaybackSpeed
        configureTimeObserver()
        configureRemoteCommands()
        configureEndObserver()
    }

    // MARK: - Playback Entry Points

    func playVideo(_ video: VideoItem, openPlayer: Bool = true, queue newQueue: [VideoItem]? = nil, startFromBeginning: Bool = false, forceVideoPlayer: Bool = false) {
        if video.isShort && openPlayer && !forceVideoPlayer {
            openShort(video, inQueue: newQueue ?? [video])
            return
        }
        if let newQueue {
            queue = newQueue
            queueIndex = newQueue.firstIndex(where: { $0.id == video.id }) ?? 0
        } else if !queue.contains(where: { $0.id == video.id }) {
            queue.append(video)
            queueIndex = queue.count - 1
        } else if let idx = queue.firstIndex(where: { $0.id == video.id }) {
            queueIndex = idx
        }

        isAudioMode = video.isMusic
        if openPlayer {
            if video.isMusic {
                isMusicSheetPresented = true
                isVideoSheetPresented = false
            } else {
                isVideoSheetPresented = true
                isMusicSheetPresented = false
            }
        }

        Task {
            await loadAndStart(video: video, audioOnly: video.isMusic, startFromBeginning: startFromBeginning)
        }
    }

    func acceptResumePrompt() {
        guard let target = resumePromptSeconds else { return }
        dismissResumePrompt()
        seek(to: target)
        if !isPlaying {
            player.play()
            player.rate = Float(playbackSpeed)
            isPlaying = true
        }
        updateNowPlayingPlaybackState()
    }

    func dismissResumePrompt() {
        resumePromptTask?.cancel()
        resumePromptSeconds = nil
    }

    func saveProgressNow() {
        saveCurrentProgress()
    }

    private func resolveResumeBehavior(for videoId: String, isLive: Bool, startFromBeginning: Bool) -> Double {
        dismissResumePrompt()
        guard !isLive, !startFromBeginning else { return 0 }
        let saved = LocalStore.shared.resumePosition(for: videoId)
        guard saved >= 10 else { return 0 }

        switch LocalStore.shared.settings.resumePlaybackMode {
        case .auto:
            return saved
        case .ask:
            resumePromptSeconds = saved
            resumePromptTask = Task {
                try? await Task.sleep(nanoseconds: 10_000_000_000)
                if !Task.isCancelled {
                    resumePromptSeconds = nil
                }
            }
            return 0
        case .off:
            return 0
        }
    }

    /// Opens a Short directly inside the vertical full-screen Shorts tab player (never the 16:9 video player).
    func openShort(_ short: VideoItem, inQueue list: [VideoItem] = []) {
        var copy = short
        copy.isShort = true
        var ordered = list.filter { $0.id != copy.id }.map { item -> VideoItem in
            var s = item
            s.isShort = true
            return s
        }
        ordered.insert(copy, at: 0)
        // Pause main video/music playback cleanly while watching Shorts.
        player.pause()
        isPlaying = false
        isVideoSheetPresented = false
        isMusicSheetPresented = false
        pendingShortQueue = ordered
        pendingShortID = copy.id
        shouldOpenShortsTab = true
    }

    func playMusic(_ track: VideoItem, inQueue tracks: [VideoItem]) {
        var copy = track
        copy.isMusic = true
        let musicQueue = tracks.map { t -> VideoItem in
            var c = t
            c.isMusic = true
            return c
        }
        playVideo(copy, openPlayer: true, queue: musicQueue)
    }

    func addToQueue(_ video: VideoItem) {
        if !queue.contains(where: { $0.id == video.id }) {
            queue.append(video)
            showToast("Added to queue")
        }
    }

    func removeFromQueue(at offsets: IndexSet) {
        queue.remove(atOffsets: offsets)
        if let cur = currentVideo, let idx = queue.firstIndex(where: { $0.id == cur.id }) {
            queueIndex = idx
        }
    }

    func moveInQueue(from source: IndexSet, to destination: Int) {
        queue.move(fromOffsets: source, toOffset: destination)
        if let cur = currentVideo, let idx = queue.firstIndex(where: { $0.id == cur.id }) {
            queueIndex = idx
        }
    }

    private func loadAndStart(video: VideoItem, audioOnly: Bool, startFromBeginning: Bool = false) async {
        let token = UUID()
        currentLoadToken = token

        evaluateSwitchOutcome()
        saveCurrentProgress()
        dismissResumePrompt()
        currentVideo = video
        currentResolution = nil
        selectedQuality = nil
        errorMessage = nil
        isLoading = true
        currentTime = 0
        duration = Double(video.durationSeconds)
        relatedVideos = []
        chapters = []
        comments = []
        commentsToken = nil
        sponsorSegments = []
        skippedSegmentIDs = []
        voteCounts = nil
        lyrics = nil
        availableAudioTracks = []
        activeAudioTrackName = "Original"
        hlsAudioOptionMap = [:]
        m4aAudioOptionMap = [:]
        audibleGroup = nil
        isMutedBySponsorBlock = false
        player.isMuted = false

        // 1) Check offline download first (100% instant, zero network).
        if let offline = LocalStore.shared.download(for: video.id) {
            let localURL = LocalStore.shared.localURL(for: offline)
            sponsorSegments = offline.sponsorSegments
            let resume = resolveResumeBehavior(for: video.id, isLive: false, startFromBeginning: startFromBeginning)
            startAsset(url: localURL, userAgent: nil, resumeSeconds: resume)
            isLoading = false
            updateNowPlaying(video: video)
            return
        }

        // 2) Resolve InnerTube stream + extras in parallel.
        let settings = LocalStore.shared.settings
        async let streamTask = InnerTubeService.shared.resolveStreams(videoId: video.id, preferHLS: settings.preferHLS)
        async let nextTask: (related: [VideoItem], chapters: [ChapterItem], commentsToken: String?)? = try? InnerTubeService.shared.fetchWatchNext(videoId: video.id)
        async let sbTask = fetchSponsorSegmentsIfEnabled(videoId: video.id, enabled: settings.sponsorBlockEnabled)
        async let rydTask = fetchVotesIfEnabled(videoId: video.id, enabled: settings.returnYouTubeDislikeEnabled)

        do {
            let resolution = try await streamTask
            guard currentLoadToken == token else { return }

            currentResolution = resolution
            var updatedVideo = video
            if updatedVideo.title.isEmpty || updatedVideo.title == "Short" {
                updatedVideo.title = resolution.title
            }
            if updatedVideo.channelName.isEmpty {
                updatedVideo.channelName = resolution.channelName
            }
            if updatedVideo.channelId.isEmpty {
                updatedVideo.channelId = resolution.channelId
            }
            if updatedVideo.durationSeconds == 0 {
                updatedVideo.durationSeconds = resolution.durationSeconds
            }
            currentVideo = updatedVideo
            duration = Double(max(video.durationSeconds, resolution.durationSeconds))

            let picked: StreamOption?
            let preferredCap = settings.preferredQuality
            activeQualityCap = preferredCap
            if audioOnly || preferredCap == .audioOnly {
                picked = resolution.audioOptions.first ?? resolution.videoOptions.first
            } else if preferredCap != .auto, let hls = resolution.videoOptions.first(where: { $0.isHLS }), settings.preferHLS {
                picked = hls
            } else if preferredCap != .auto,
                      let matchedMP4 = resolution.videoOptions.first(where: { !$0.isHLS && $0.height <= preferredCap.maxHeight }) {
                picked = matchedMP4
            } else {
                picked = resolution.videoOptions.first ?? resolution.audioOptions.first
            }

            guard let option = picked, let streamURL = option.parsedURL else {
                errorMessage = "No AVPlayer-compatible stream found for this item."
                isLoading = false
                return
            }

            selectedQuality = option
            let resume = resolveResumeBehavior(for: video.id, isLive: resolution.isLive, startFromBeginning: startFromBeginning)
            startAsset(url: streamURL, userAgent: option.userAgent, resumeSeconds: resume, qualityCap: preferredCap)
            isLoading = false
            updateNowPlaying(video: updatedVideo)
            if resume > 0 || startFromBeginning {
                LocalStore.shared.recordHistory(video: updatedVideo, positionSeconds: resume, durationSeconds: duration)
            }

            // Fetch auxiliary metadata cleanly
            if let next = await nextTask, currentLoadToken == token {
                relatedVideos = next.related
                chapters = next.chapters
                commentsToken = next.commentsToken
            }
            let sb = await sbTask
            if currentLoadToken == token {
                sponsorSegments = sb
            }
            let votes = await rydTask
            if currentLoadToken == token {
                voteCounts = votes
            }

            if audioOnly || video.isMusic {
                await fetchLyricsForCurrent()
            }
        } catch {
            guard currentLoadToken == token else { return }
            errorMessage = error.localizedDescription
            isLoading = false
        }
    }

    private func fetchSponsorSegmentsIfEnabled(videoId: String, enabled: Bool) async -> [SponsorBlockSegment] {
        guard enabled else { return [] }
        return await SponsorBlockService.shared.fetchSegments(videoId: videoId)
    }

    private func fetchVotesIfEnabled(videoId: String, enabled: Bool) async -> VoteCounts? {
        guard enabled else { return nil }
        return await ReturnYouTubeDislikeService.shared.fetchVotes(videoId: videoId)
    }

    private func startAsset(
        url: URL,
        userAgent: String?,
        resumeSeconds: Double,
        qualityCap: VideoQualityCap = .auto
    ) {
        statusObservation?.invalidate()
        var options: [String: Any] = [:]
        if let userAgent, !userAgent.isEmpty, !url.isFileURL {
            options["AVURLAssetHTTPHeaderFieldsKey"] = ["User-Agent": userAgent]
        }
        let asset = AVURLAsset(url: url, options: options.isEmpty ? nil : options)
        let item = AVPlayerItem(asset: asset)
        applyQualityCap(qualityCap, to: item)

        statusObservation = item.observe(\.status, options: [.new]) { [weak self] observedItem, _ in
            Task { @MainActor in
                guard let self else { return }
                if observedItem.status == .readyToPlay {
                    let secs = observedItem.duration.seconds
                    if secs.isFinite && secs > 0 {
                        self.duration = secs
                    }
                    if resumeSeconds > 5 && resumeSeconds < self.duration - 5 {
                        self.seek(to: resumeSeconds)
                    }
                    self.player.play()
                    self.player.rate = Float(self.playbackSpeed)
                    self.isPlaying = true
                    self.updateNowPlayingPlaybackState()
                    Task { @MainActor in
                        await self.refreshAvailableAudioTracks(for: observedItem)
                    }
                } else if observedItem.status == .failed {
                    self.errorMessage = observedItem.error?.localizedDescription ?? "Playback failed."
                    self.isPlaying = false
                }
            }
        }

        player.replaceCurrentItem(with: item)
        player.play()
        player.rate = Float(playbackSpeed)
        isPlaying = true
    }

    private func applyQualityCap(_ cap: VideoQualityCap, to item: AVPlayerItem) {
        if cap == .auto {
            item.preferredMaximumResolution = .zero
            item.preferredPeakBitRate = 0
        } else {
            item.preferredMaximumResolution = cap.maxResolution
            item.preferredPeakBitRate = cap.peakBitRate
        }
    }

    func setQualityCap(_ cap: VideoQualityCap) {
        activeQualityCap = cap
        LocalStore.shared.settings.preferredQuality = cap
        LocalStore.shared.save()

        guard let resolution = currentResolution else { return }
        if cap == .audioOnly, let audioOpt = resolution.audioOptions.first {
            switchQuality(audioOpt, cap: cap)
            showToast("Quality: Audio Only")
            return
        }
        if let selected = selectedQuality, selected.isHLS, let item = player.currentItem {
            applyQualityCap(cap, to: item)
            showToast("HLS capped to \(cap.shortLabel)")
            return
        }
        if let hls = resolution.videoOptions.first(where: { $0.isHLS }), LocalStore.shared.settings.preferHLS {
            switchQuality(hls, cap: cap)
            showToast("Quality: \(cap.shortLabel)")
        } else if cap != .auto, let mp4 = resolution.videoOptions.first(where: { !$0.isHLS && $0.height <= cap.maxHeight }) {
            switchQuality(mp4, cap: cap)
            showToast("Quality: \(mp4.label)")
        } else if let first = resolution.videoOptions.first {
            switchQuality(first, cap: cap)
            showToast("Quality: \(first.label)")
        }
    }

    func switchQuality(_ option: StreamOption, cap: VideoQualityCap = .auto) {
        guard let url = option.parsedURL else { return }
        let position = currentTime
        selectedQuality = option
        activeQualityCap = cap
        startAsset(url: url, userAgent: option.userAgent, resumeSeconds: position, qualityCap: cap)
        showToast("Switched to \(option.label)")
    }

    /// Discovers multi-language / dubbed / Original audio tracks from HLS (`AVMediaSelectionGroup`)
    /// and falls back to distinct `audioTrack` adaptive M4A streams from InnerTube.
    private func refreshAvailableAudioTracks(for item: AVPlayerItem) async {
        guard item === player.currentItem else { return }

        // 1) Native HLS audio track group (zero-reload instant switching!)
        if let group = try? await item.asset.loadMediaSelectionGroup(for: .audible),
           !group.options.isEmpty {
            let selectedOpt = item.currentMediaSelection.selectedMediaOption(in: group)
            var map: [String: AVMediaSelectionOption] = [:]
            var choices: [AudioTrackChoice] = []

            for (idx, opt) in group.options.enumerated() {
                let rawName = opt.displayName.trimmingCharacters(in: .whitespacesAndNewlines)
                let label = rawName.isEmpty ? "Track \(idx + 1)" : rawName
                let lower = label.lowercased()
                let isOrig = lower.contains("original") || opt.hasMediaCharacteristic(.describesMusicAndSoundForAccessibility) == false && group.defaultOption == opt && !lower.contains("dub")
                let key = "hls_\(idx)_\(opt.extendedLanguageTag ?? label)"
                map[key] = opt
                choices.append(
                    AudioTrackChoice(
                        id: key,
                        displayName: label,
                        isOriginal: lower.contains("original") || isOrig,
                        isSelected: (selectedOpt == opt) || (selectedOpt == nil && group.defaultOption == opt),
                        isHLS: true
                    )
                )
            }

            // Sort explicit "Original" first, then selected, then alphabetical.
            choices.sort { a, b in
                let aOrig = a.displayName.lowercased().contains("original")
                let bOrig = b.displayName.lowercased().contains("original")
                if aOrig != bOrig { return aOrig }
                return a.displayName.localizedCaseInsensitiveCompare(b.displayName) == .orderedAscending
            }

            audibleGroup = group
            hlsAudioOptionMap = map
            m4aAudioOptionMap = [:]
            availableAudioTracks = choices
            activeAudioTrackName = choices.first(where: { $0.isSelected })?.displayName ?? choices.first?.displayName ?? "Original"
            return
        }

        // 2) Fallback: distinct audioTrack languages on progressive M4A streams
        if let audioOpts = currentResolution?.audioOptions {
            var bestByTrack: [String: StreamOption] = [:]
            for opt in audioOpts {
                let key = (opt.audioTrackId ?? opt.audioTrackName ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                guard !key.isEmpty else { continue }
                if let existing = bestByTrack[key] {
                    if opt.bitrate > existing.bitrate { bestByTrack[key] = opt }
                } else {
                    bestByTrack[key] = opt
                }
            }
            if bestByTrack.count > 1 {
                var map: [String: StreamOption] = [:]
                var choices: [AudioTrackChoice] = []
                for (key, opt) in bestByTrack {
                    let id = "m4a_\(key)"
                    let label = opt.audioTrackName ?? opt.label
                    map[id] = opt
                    choices.append(
                        AudioTrackChoice(
                            id: id,
                            displayName: label,
                            isOriginal: label.lowercased().contains("original") || opt.isDefaultAudioTrack,
                            isSelected: selectedQuality?.id == opt.id || (selectedQuality?.audioTrackId == opt.audioTrackId && opt.audioTrackId != nil),
                            isHLS: false
                        )
                    )
                }
                choices.sort { a, b in
                    if a.isOriginal != b.isOriginal { return a.isOriginal }
                    return a.displayName.localizedCaseInsensitiveCompare(b.displayName) == .orderedAscending
                }
                audibleGroup = nil
                hlsAudioOptionMap = [:]
                m4aAudioOptionMap = map
                availableAudioTracks = choices
                activeAudioTrackName = choices.first(where: { $0.isSelected })?.displayName ?? choices.first?.displayName ?? "Original"
                return
            }
        }

        audibleGroup = nil
        hlsAudioOptionMap = [:]
        m4aAudioOptionMap = [:]
        availableAudioTracks = []
        activeAudioTrackName = "Original"
    }

    func selectAudioTrack(id: String) {
        if let hlsOpt = hlsAudioOptionMap[id], let group = audibleGroup, let item = player.currentItem {
            item.select(hlsOpt, in: group)
            availableAudioTracks = availableAudioTracks.map { ch in
                AudioTrackChoice(
                    id: ch.id,
                    displayName: ch.displayName,
                    isOriginal: ch.isOriginal,
                    isSelected: ch.id == id,
                    isHLS: ch.isHLS
                )
            }
            if let picked = availableAudioTracks.first(where: { $0.id == id }) {
                activeAudioTrackName = picked.displayName
                showToast("Audio: \(picked.displayName)")
            }
            return
        }

        if let m4aOpt = m4aAudioOptionMap[id] {
            switchQuality(m4aOpt, cap: .audioOnly)
            availableAudioTracks = availableAudioTracks.map { ch in
                AudioTrackChoice(
                    id: ch.id,
                    displayName: ch.displayName,
                    isOriginal: ch.isOriginal,
                    isSelected: ch.id == id,
                    isHLS: ch.isHLS
                )
            }
            if let picked = availableAudioTracks.first(where: { $0.id == id }) {
                activeAudioTrackName = picked.displayName
                showToast("Audio: \(picked.displayName)")
            }
        }
    }

    var currentQualityBadge: String {
        if let opt = selectedQuality {
            if opt.isAudioOnly { return "Audio" }
            if opt.isHLS {
                return activeQualityCap == .auto ? "HLS Auto" : activeQualityCap.shortLabel
            }
            if opt.height > 0 { return "\(opt.height)p" }
        }
        return activeQualityCap.shortLabel
    }

    func togglePlayPause() {
        if isPlaying {
            player.pause()
            isPlaying = false
            saveCurrentProgress()
        } else {
            player.play()
            player.rate = Float(playbackSpeed)
            isPlaying = true
        }
        updateNowPlayingPlaybackState()
    }

    func seek(to seconds: Double) {
        let clamped = max(0, duration > 0 ? min(duration, seconds) : seconds)
        let target = CMTime(seconds: clamped, preferredTimescale: 600)
        player.seek(to: target, toleranceBefore: .zero, toleranceAfter: .zero)
        currentTime = clamped
        updateNowPlayingPlaybackState()
    }

    func skipBy(_ delta: Double) {
        seek(to: currentTime + delta)
    }

    func setSpeed(_ speed: Double) {
        playbackSpeed = speed
        if isPlaying {
            player.rate = Float(speed)
        }
        updateNowPlayingPlaybackState()
    }

    func toggleShuffle() {
        shuffleEnabled.toggle()
        showToast(shuffleEnabled ? "Shuffle on" : "Shuffle off")
    }

    func cycleRepeatMode() {
        switch repeatMode {
        case .off: repeatMode = .all
        case .all: repeatMode = .one
        case .one: repeatMode = .off
        }
    }

    func playNext() {
        if repeatMode == .one, let current = currentVideo {
            seek(to: 0)
            player.play()
            isPlaying = true
            updateNowPlaying(video: current)
            return
        }
        if shuffleEnabled && queue.count > 1 {
            let next = queue.indices.filter { $0 != queueIndex }.randomElement() ?? 0
            queueIndex = next
            Task { await loadAndStart(video: queue[next], audioOnly: isAudioMode) }
            return
        }
        if queueIndex + 1 < queue.count {
            queueIndex += 1
            Task { await loadAndStart(video: queue[queueIndex], audioOnly: isAudioMode) }
        } else if repeatMode == .all, !queue.isEmpty {
            queueIndex = 0
            Task { await loadAndStart(video: queue[0], audioOnly: isAudioMode) }
        } else if LocalStore.shared.settings.autoplayEnabled, let nextRelated = relatedVideos.first {
            playVideo(nextRelated, openPlayer: false)
        }
    }

    func playPrevious() {
        if currentTime > 4 {
            seek(to: 0)
            return
        }
        if queueIndex > 0 && queueIndex - 1 < queue.count {
            queueIndex -= 1
            Task { await loadAndStart(video: queue[queueIndex], audioOnly: isAudioMode) }
        } else {
            seek(to: 0)
        }
    }

    func stop() {
        saveCurrentProgress()
        player.pause()
        player.replaceCurrentItem(with: nil)
        currentVideo = nil
        isPlaying = false
        isVideoSheetPresented = false
        isMusicSheetPresented = false
        MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
    }

    func startSleepTimer(minutes: Int) {
        sleepTimerTask?.cancel()
        guard minutes > 0 else {
            sleepTimerRemaining = nil
            return
        }
        sleepTimerRemaining = minutes * 60
        sleepTimerTask = Task {
            while let remaining = sleepTimerRemaining, remaining > 0 {
                try? await Task.sleep(nanoseconds: 1_000_000_000)
                if Task.isCancelled { return }
                sleepTimerRemaining = remaining - 1
            }
            if !Task.isCancelled {
                player.pause()
                isPlaying = false
                sleepTimerRemaining = nil
                showToast("Sleep timer paused playback")
            }
        }
    }

    // MARK: - Auxiliary Loads

    func loadCommentsIfNeeded() async {
        guard comments.isEmpty, let token = commentsToken, !isLoadingComments else { return }
        isLoadingComments = true
        defer { isLoadingComments = false }
        if let fetched = try? await InnerTubeService.shared.fetchComments(token: token) {
            comments = fetched
        }
    }

    func fetchLyricsForCurrent() async {
        guard let video = currentVideo, !isLoadingLyrics else { return }
        isLoadingLyrics = true
        defer { isLoadingLyrics = false }
        lyrics = await LyricsService.shared.fetchLyrics(
            title: video.title,
            artist: video.channelName,
            durationSeconds: Int(duration > 0 ? duration : Double(video.durationSeconds))
        )
    }

    // MARK: - SponsorBlock Observer

    private func evaluateSponsorBlock(at time: Double) {
        guard LocalStore.shared.settings.sponsorBlockEnabled, !sponsorSegments.isEmpty else {
            if isMutedBySponsorBlock {
                player.isMuted = false
                isMutedBySponsorBlock = false
            }
            activeSkipButtonSegment = nil
            return
        }

        var shouldMute = false
        var buttonSeg: SponsorBlockSegment?
        for seg in sponsorSegments {
            let action = LocalStore.shared.settings.action(for: seg.category)
            guard action != .disabled, action != .ignore else { continue }
            guard time >= seg.startSeconds && time < seg.endSeconds else { continue }

            if action == .skip && !skippedSegmentIDs.contains(seg.id) {
                skippedSegmentIDs.insert(seg.id)
                seek(to: seg.endSeconds + 0.1)
                showToast("Skipped \(seg.label)")
                activeSkipButtonSegment = nil
                return
            } else if action == .mute {
                shouldMute = true
            } else if action == .skipButton {
                buttonSeg = seg
            }
        }

        activeSkipButtonSegment = buttonSeg
        if shouldMute != isMutedBySponsorBlock {
            player.isMuted = shouldMute
            isMutedBySponsorBlock = shouldMute
            if shouldMute {
                showToast("Muted sponsor segment")
            }
        }
    }

    private func showToast(_ message: String) {
        toastTask?.cancel()
        activeSponsorToast = message
        toastTask = Task {
            try? await Task.sleep(nanoseconds: 2_600_000_000)
            if !Task.isCancelled {
                activeSponsorToast = nil
            }
        }
    }

    // MARK: - Observers & Lock Screen

    private func configureTimeObserver() {
        let interval = CMTime(seconds: 0.5, preferredTimescale: 600)
        timeObserver = player.addPeriodicTimeObserver(forInterval: interval, queue: .main) { [weak self] time in
            Task { @MainActor in
                guard let self else { return }
                let secs = time.seconds
                guard secs.isFinite else { return }
                self.currentTime = secs
                self.evaluateSponsorBlock(at: secs)
                if Date().timeIntervalSince(self.lastSavedHistoryAt) > 10 {
                    self.saveCurrentProgress()
                }
            }
        }
    }

    private func configureEndObserver() {
        endObserver = NotificationCenter.default.addObserver(
            forName: .AVPlayerItemDidPlayToEndTime,
            object: nil,
            queue: .main
        ) { [weak self] notification in
            guard let self,
                  let endedItem = notification.object as? AVPlayerItem,
                  endedItem === self.player.currentItem else { return }
            Task { @MainActor in
                if let video = self.currentVideo {
                    FlowNeuroEngine.shared.recordWatch(video: video, completionRatio: 1.0)
                    LocalStore.shared.recordHistory(video: video, positionSeconds: self.duration, durationSeconds: self.duration)
                }
                self.playNext()
            }
        }
    }

    private func evaluateSwitchOutcome() {
        guard let previous = currentVideo else { return }
        let ratio = duration > 0 ? min(1.0, currentTime / duration) : 0
        if currentTime >= 2 && currentTime < 20 && ratio < 0.15 {
            FlowNeuroEngine.shared.recordEarlySkip(video: previous, watchedSeconds: currentTime)
        } else if currentTime >= 60 || ratio >= 0.5 {
            FlowNeuroEngine.shared.recordWatch(video: previous, completionRatio: max(ratio, 0.5))
        }
    }

    private func saveCurrentProgress() {
        guard let video = currentVideo, currentTime > 3 else { return }
        lastSavedHistoryAt = Date()
        let ratio = duration > 0 ? min(1.0, currentTime / duration) : 0
        LocalStore.shared.recordHistory(video: video, positionSeconds: currentTime, durationSeconds: duration)
        if ratio >= 0.2 {
            FlowNeuroEngine.shared.recordWatch(video: video, completionRatio: ratio)
        }
    }

    private func configureRemoteCommands() {
        let center = MPRemoteCommandCenter.shared()
        center.playCommand.addTarget { [weak self] _ in
            Task { @MainActor in
                guard let self else { return }
                if !self.isPlaying { self.togglePlayPause() }
            }
            return .success
        }
        center.pauseCommand.addTarget { [weak self] _ in
            Task { @MainActor in
                guard let self else { return }
                if self.isPlaying { self.togglePlayPause() }
            }
            return .success
        }
        center.nextTrackCommand.addTarget { [weak self] _ in
            Task { @MainActor in self?.playNext() }
            return .success
        }
        center.previousTrackCommand.addTarget { [weak self] _ in
            Task { @MainActor in self?.playPrevious() }
            return .success
        }
        center.changePlaybackPositionCommand.addTarget { [weak self] event in
            guard let posEvent = event as? MPChangePlaybackPositionCommandEvent else { return .commandFailed }
            Task { @MainActor in self?.seek(to: posEvent.positionTime) }
            return .success
        }
    }

    private func updateNowPlaying(video: VideoItem) {
        let info: [String: Any] = [
            MPMediaItemPropertyTitle: video.title,
            MPMediaItemPropertyArtist: video.channelName,
            MPNowPlayingInfoPropertyElapsedPlaybackTime: currentTime,
            MPNowPlayingInfoPropertyPlaybackRate: isPlaying ? playbackSpeed : 0.0,
            MPMediaItemPropertyPlaybackDuration: duration
        ]
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info

        let videoID = video.id
        if let url = video.highResThumbnailURL {
            Task.detached(priority: .utility) {
                guard let (data, _) = try? await URLSession.shared.data(from: url),
                      let image = UIImage(data: data) else { return }
                let artwork = MPMediaItemArtwork(boundsSize: image.size) { _ in image }
                await MainActor.run { [weak self] in
                    guard let self, self.currentVideo?.id == videoID else { return }
                    var updated = MPNowPlayingInfoCenter.default().nowPlayingInfo ?? [:]
                    updated[MPMediaItemPropertyArtwork] = artwork
                    MPNowPlayingInfoCenter.default().nowPlayingInfo = updated
                }
            }
        }
    }

    private func updateNowPlayingPlaybackState() {
        guard var info = MPNowPlayingInfoCenter.default().nowPlayingInfo else { return }
        info[MPNowPlayingInfoPropertyElapsedPlaybackTime] = currentTime
        info[MPNowPlayingInfoPropertyPlaybackRate] = isPlaying ? playbackSpeed : 0.0
        info[MPMediaItemPropertyPlaybackDuration] = duration
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
    }
}
