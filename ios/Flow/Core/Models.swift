import Foundation
import CoreGraphics

// MARK: - Core Media Models

struct VideoItem: Identifiable, Hashable, Codable {
    let id: String
    var title: String
    var channelName: String
    var channelId: String
    var channelAvatarURL: String
    var thumbnailURL: String
    var durationSeconds: Int
    var durationText: String
    var viewCountText: String
    var viewCount: Int64
    var publishedText: String
    var isShort: Bool
    var isLive: Bool
    var isMusic: Bool
    var descriptionSnippet: String
    var likeCount: Int64?

    init(
        id: String,
        title: String,
        channelName: String = "",
        channelId: String = "",
        channelAvatarURL: String = "",
        thumbnailURL: String = "",
        durationSeconds: Int = 0,
        durationText: String = "",
        viewCountText: String = "",
        viewCount: Int64 = 0,
        publishedText: String = "",
        isShort: Bool = false,
        isLive: Bool = false,
        isMusic: Bool = false,
        descriptionSnippet: String = "",
        likeCount: Int64? = nil
    ) {
        self.id = id
        self.title = title
        self.channelName = channelName
        self.channelId = channelId
        self.channelAvatarURL = channelAvatarURL
        self.thumbnailURL = thumbnailURL.isEmpty
            ? "https://i.ytimg.com/vi/\(id)/hqdefault.jpg"
            : thumbnailURL
        self.durationSeconds = durationSeconds
        self.durationText = durationText.isEmpty && durationSeconds > 0
            ? FlowFormat.duration(durationSeconds)
            : durationText
        self.viewCountText = viewCountText
        self.viewCount = viewCount
        self.publishedText = publishedText
        self.isShort = isShort
        self.isLive = isLive
        self.isMusic = isMusic
        self.descriptionSnippet = descriptionSnippet
        self.likeCount = likeCount
    }

    enum CodingKeys: String, CodingKey {
        case id, title, channelName, channelId, channelAvatarURL, thumbnailURL
        case durationSeconds, durationText, viewCountText, viewCount, publishedText
        case isShort, isLive, isMusic, descriptionSnippet, likeCount
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        title = try c.decode(String.self, forKey: .title)
        channelName = try c.decodeIfPresent(String.self, forKey: .channelName) ?? ""
        channelId = try c.decodeIfPresent(String.self, forKey: .channelId) ?? ""
        channelAvatarURL = try c.decodeIfPresent(String.self, forKey: .channelAvatarURL) ?? ""
        let rawThumb = try c.decodeIfPresent(String.self, forKey: .thumbnailURL) ?? ""
        thumbnailURL = rawThumb.isEmpty ? "https://i.ytimg.com/vi/\(id)/hqdefault.jpg" : rawThumb
        durationSeconds = try c.decodeIfPresent(Int.self, forKey: .durationSeconds) ?? 0
        let rawDur = try c.decodeIfPresent(String.self, forKey: .durationText) ?? ""
        durationText = rawDur.isEmpty && durationSeconds > 0 ? FlowFormat.duration(durationSeconds) : rawDur
        viewCountText = try c.decodeIfPresent(String.self, forKey: .viewCountText) ?? ""
        viewCount = try c.decodeIfPresent(Int64.self, forKey: .viewCount) ?? 0
        publishedText = try c.decodeIfPresent(String.self, forKey: .publishedText) ?? ""
        isShort = try c.decodeIfPresent(Bool.self, forKey: .isShort) ?? false
        isLive = try c.decodeIfPresent(Bool.self, forKey: .isLive) ?? false
        isMusic = try c.decodeIfPresent(Bool.self, forKey: .isMusic) ?? false
        descriptionSnippet = try c.decodeIfPresent(String.self, forKey: .descriptionSnippet) ?? ""
        likeCount = try c.decodeIfPresent(Int64.self, forKey: .likeCount)
    }

    var highResThumbnailURL: URL? {
        if !thumbnailURL.isEmpty, let url = URL(string: thumbnailURL) {
            return url
        }
        return URL(string: "https://i.ytimg.com/vi/\(id)/hqdefault.jpg")
    }
}

struct StreamOption: Identifiable, Hashable, Codable {
    let id: String
    let url: String
    let label: String
    let height: Int
    let bitrate: Int
    let mimeType: String
    let isAudioOnly: Bool
    let isHLS: Bool
    let userAgent: String
    let clientName: String
    var audioTrackId: String? = nil
    var audioTrackName: String? = nil
    var isDefaultAudioTrack: Bool = false

    var parsedURL: URL? { URL(string: url) }
}

struct StreamResolution: Codable {
    let videoId: String
    let title: String
    let channelName: String
    let channelId: String
    let durationSeconds: Int
    let viewCount: Int64
    let isLive: Bool
    let descriptionText: String
    let thumbnailURL: String
    let hlsURL: String?
    let videoOptions: [StreamOption]
    let audioOptions: [StreamOption]
    let chapters: [ChapterItem]
    let usedClient: String
    let clientUserAgent: String
}

struct ChannelInfo: Identifiable, Hashable, Codable {
    let id: String
    var name: String
    var handle: String
    var avatarURL: String
    var bannerURL: String
    var subscriberCountText: String
    var descriptionText: String
    var isSubscribed: Bool = false
}

struct ChannelPageData {
    let info: ChannelInfo
    let videos: [VideoItem]
    let shorts: [VideoItem]
    let playlists: [PlaylistSummary]
}

struct PlaylistSummary: Identifiable, Hashable, Codable {
    let id: String
    var title: String
    var author: String
    var thumbnailURL: String
    var videoCountText: String
    var isLocal: Bool = false
}

struct PlaylistDetail: Identifiable {
    let id: String
    let title: String
    let author: String
    let descriptionText: String
    let thumbnailURL: String
    let items: [VideoItem]
}

struct ChapterItem: Identifiable, Hashable, Codable {
    var id: String { "\(Int(startSeconds))_\(title)" }
    let title: String
    let startSeconds: Double
    let thumbnailURL: String
}

struct CommentItem: Identifiable, Hashable, Codable {
    let id: String
    let author: String
    let authorAvatarURL: String
    let text: String
    let publishedText: String
    let likeCountText: String
    let isPinned: Bool
    let isCreatorHearted: Bool
    let replyCount: Int
}

struct LyricLine: Identifiable, Hashable, Codable {
    var id: String { "\(Int(timeSeconds * 1000))_\(text.prefix(16))" }
    let timeSeconds: Double
    let text: String
}

struct LyricsResult: Codable {
    let source: String
    let lines: [LyricLine]
    let isSynced: Bool
}

// MARK: - SponsorBlock, DeArrow, RYD

enum SponsorBlockAction: String, Codable, CaseIterable, Identifiable {
    case skip
    case mute
    case skipButton
    case ignore
    case disabled

    var id: String { rawValue }

    var displayName: String {
        switch self {
        case .skip: return "Auto-skip"
        case .mute: return "Auto-mute"
        case .skipButton: return "Show skip button"
        case .ignore: return "Show on seek bar"
        case .disabled: return "Off"
        }
    }
}

enum SponsorBlockCategory: String, Codable, CaseIterable, Identifiable {
    case sponsor
    case intro
    case outro
    case selfpromo
    case interaction
    case poiHighlight = "poi_highlight"
    case musicOfftopic = "music_offtopic"
    case filler
    case preview
    case hook
    case exclusiveAccess = "exclusive_access"

    var id: String { rawValue }

    var displayName: String {
        switch self {
        case .sponsor: return "Sponsor"
        case .intro: return "Intro / Intermission"
        case .outro: return "Outro / Credits"
        case .selfpromo: return "Self-Promotion"
        case .interaction: return "Interaction Reminder"
        case .poiHighlight: return "Highlight"
        case .musicOfftopic: return "Non-Music Section"
        case .filler: return "Filler / Tangent"
        case .preview: return "Preview / Recap"
        case .hook: return "Hook / Cold Open"
        case .exclusiveAccess: return "Exclusive Access"
        }
    }

    var defaultAction: SponsorBlockAction {
        switch self {
        case .filler, .preview, .hook, .poiHighlight:
            return .ignore
        default:
            return .skip
        }
    }
}

struct SponsorBlockSegment: Identifiable, Hashable, Codable {
    var id: String { uuid.isEmpty ? "\(category)_\(startSeconds)_\(endSeconds)" : uuid }
    let category: String
    let startSeconds: Double
    let endSeconds: Double
    let uuid: String
    let actionType: String

    var typedCategory: SponsorBlockCategory? {
        SponsorBlockCategory(rawValue: category)
    }

    var label: String {
        typedCategory?.displayName ?? category.capitalized
    }
}

struct DeArrowBranding: Codable, Hashable {
    let title: String?
    let thumbnailTimestamp: Double?
    let thumbnailURL: String?
}

struct VoteCounts: Codable, Hashable {
    let videoId: String
    let likes: Int64
    let dislikes: Int64
    let viewCount: Int64
    let rating: Double
}

// MARK: - Library & Storage Models

struct HistoryEntry: Identifiable, Hashable, Codable {
    var id: String { video.id }
    var video: VideoItem
    var lastWatchedAt: Date
    var positionSeconds: Double
    var completionRatio: Double
    var watchCount: Int
}

struct UserPlaylist: Identifiable, Hashable, Codable {
    var id: String
    var name: String
    var items: [VideoItem]
    var createdAt: Date

    init(id: String = UUID().uuidString, name: String, items: [VideoItem] = [], createdAt: Date = Date()) {
        self.id = id
        self.name = name
        self.items = items
        self.createdAt = createdAt
    }
}

struct OfflineDownload: Identifiable, Hashable, Codable {
    var id: String { video.id }
    var video: VideoItem
    var localFileName: String
    var isAudioOnly: Bool
    var qualityLabel: String
    var byteSize: Int64
    var downloadedAt: Date
    var sponsorSegments: [SponsorBlockSegment]
}

// MARK: - Search & Navigation

enum SearchFilter: String, CaseIterable, Identifiable {
    case all = "All"
    case videos = "Videos"
    case music = "Music"
    case channels = "Channels"
    case playlists = "Playlists"

    var id: String { rawValue }
}

struct SearchResultsBundle {
    var videos: [VideoItem]
    var channels: [ChannelInfo]
    var playlists: [PlaylistSummary]
}

enum RepeatMode: String, Codable, CaseIterable {
    case off
    case all
    case one
}

struct NotificationItem: Identifiable, Hashable, Codable {
    var id: String { video.id }
    let video: VideoItem
    let channelName: String
    let receivedAt: Date
    var isRead: Bool = false
}

enum HomeCategoryTab: String, CaseIterable, Identifiable {
    case home = "Home"
    case subs = "Subs"
    case music = "Music"
    case live = "Live"
    case podcasts = "Podcasts"
    case gaming = "Gaming"
    case tech = "Tech"
    case sports = "Sports"

    var id: String { rawValue }
}

enum AppRoute: Hashable {
    case channel(String, String)
    case playlist(String, String)
    case localPlaylist(String)
    case subscriptions
    case tasteDashboard
    case settings
    case downloads
    case history
    case favorites
    case bookmarkedShorts
    case notifications
    case search
}

// MARK: - Settings

enum FlowThemeID: String, Codable, CaseIterable, Identifiable {
    case system
    case light
    case dark
    case oled
    case oceanBlue
    case forestGreen
    case sunsetOrange
    case purpleNebula
    case midnightBlack
    case roseGold
    case arcticIce
    case crimsonRed

    var id: String { rawValue }

    var displayName: String {
        switch self {
        case .system: return "System"
        case .light: return "Light"
        case .dark: return "Dark"
        case .oled: return "OLED Black"
        case .oceanBlue: return "Ocean Blue"
        case .forestGreen: return "Forest Green"
        case .sunsetOrange: return "Sunset Orange"
        case .purpleNebula: return "Purple Nebula"
        case .midnightBlack: return "Midnight Black"
        case .roseGold: return "Rose Gold"
        case .arcticIce: return "Arctic Ice"
        case .crimsonRed: return "Crimson Red"
        }
    }
}

enum VideoQualityCap: String, Codable, CaseIterable, Identifiable {
    case auto
    case q2160p
    case q1440p
    case q1080p
    case q720p
    case q480p
    case q360p
    case audioOnly

    var id: String { rawValue }

    var displayName: String {
        switch self {
        case .auto: return "Auto (Best)"
        case .q2160p: return "2160p (4K)"
        case .q1440p: return "1440p (2K)"
        case .q1080p: return "1080p HD"
        case .q720p: return "720p HD"
        case .q480p: return "480p SD"
        case .q360p: return "360p (Saver)"
        case .audioOnly: return "Audio Only"
        }
    }

    var shortLabel: String {
        switch self {
        case .auto: return "Auto"
        case .q2160p: return "4K"
        case .q1440p: return "1440p"
        case .q1080p: return "1080p"
        case .q720p: return "720p"
        case .q480p: return "480p"
        case .q360p: return "360p"
        case .audioOnly: return "Audio"
        }
    }

    var maxResolution: CGSize {
        switch self {
        case .auto: return .zero
        case .q2160p: return CGSize(width: 3840, height: 2160)
        case .q1440p: return CGSize(width: 2560, height: 1440)
        case .q1080p: return CGSize(width: 1920, height: 1080)
        case .q720p: return CGSize(width: 1280, height: 720)
        case .q480p: return CGSize(width: 854, height: 480)
        case .q360p: return CGSize(width: 640, height: 360)
        case .audioOnly: return .zero
        }
    }

    var maxHeight: Int {
        switch self {
        case .auto: return 4320
        case .q2160p: return 2160
        case .q1440p: return 1440
        case .q1080p: return 1080
        case .q720p: return 720
        case .q480p: return 480
        case .q360p: return 360
        case .audioOnly: return 0
        }
    }

    var peakBitRate: Double {
        switch self {
        case .auto: return 0
        case .q2160p: return 22_000_000
        case .q1440p: return 12_000_000
        case .q1080p: return 6_500_000
        case .q720p: return 3_200_000
        case .q480p: return 1_500_000
        case .q360p: return 800_000
        case .audioOnly: return 192_000
        }
    }
}

enum ResumePlaybackMode: String, Codable, CaseIterable, Identifiable {
    case ask
    case auto
    case off

    var id: String { rawValue }

    var displayName: String {
        switch self {
        case .ask: return "Ask to Resume"
        case .auto: return "Always Resume"
        case .off: return "Start from Beginning"
        }
    }
}

struct AppSettings: Codable, Equatable {
    var theme: FlowThemeID = .system
    var regionCode: String = Locale.current.region?.identifier ?? "US"
    var languageCode: String = Locale.current.language.languageCode?.identifier ?? "en"
    var sponsorBlockEnabled: Bool = true
    var sponsorBlockActions: [String: SponsorBlockAction] = {
        var map: [String: SponsorBlockAction] = [:]
        for cat in SponsorBlockCategory.allCases {
            map[cat.rawValue] = cat.defaultAction
        }
        return map
    }()
    var deArrowEnabled: Bool = true
    var returnYouTubeDislikeEnabled: Bool = true
    var backgroundAudioEnabled: Bool = true
    var autoPiPEnabled: Bool = true
    var autoplayEnabled: Bool = true
    var defaultPlaybackSpeed: Double = 1.0
    var preferHLS: Bool = true
    var preferredQuality: VideoQualityCap = .auto
    var resumePlaybackMode: ResumePlaybackMode = .ask
    var faceIDLockEnabled: Bool = false
    var neuroEnabled: Bool = true
    var appleAIEnabled: Bool = true
    var subscriptionNotificationsEnabled: Bool = false

    func action(for category: String) -> SponsorBlockAction {
        sponsorBlockActions[category] ?? SponsorBlockCategory(rawValue: category)?.defaultAction ?? .skip
    }

    enum CodingKeys: String, CodingKey {
        case theme, regionCode, languageCode, sponsorBlockEnabled, sponsorBlockActions
        case deArrowEnabled, returnYouTubeDislikeEnabled, backgroundAudioEnabled, autoPiPEnabled
        case autoplayEnabled, defaultPlaybackSpeed, preferHLS, preferredQuality, resumePlaybackMode
        case faceIDLockEnabled, neuroEnabled, appleAIEnabled, subscriptionNotificationsEnabled
    }

    init() {}

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        theme = try c.decodeIfPresent(FlowThemeID.self, forKey: .theme) ?? .system
        regionCode = try c.decodeIfPresent(String.self, forKey: .regionCode) ?? (Locale.current.region?.identifier ?? "US")
        languageCode = try c.decodeIfPresent(String.self, forKey: .languageCode) ?? (Locale.current.language.languageCode?.identifier ?? "en")
        sponsorBlockEnabled = try c.decodeIfPresent(Bool.self, forKey: .sponsorBlockEnabled) ?? true
        sponsorBlockActions = try c.decodeIfPresent([String: SponsorBlockAction].self, forKey: .sponsorBlockActions) ?? AppSettings().sponsorBlockActions
        deArrowEnabled = try c.decodeIfPresent(Bool.self, forKey: .deArrowEnabled) ?? true
        returnYouTubeDislikeEnabled = try c.decodeIfPresent(Bool.self, forKey: .returnYouTubeDislikeEnabled) ?? true
        backgroundAudioEnabled = try c.decodeIfPresent(Bool.self, forKey: .backgroundAudioEnabled) ?? true
        autoPiPEnabled = try c.decodeIfPresent(Bool.self, forKey: .autoPiPEnabled) ?? true
        autoplayEnabled = try c.decodeIfPresent(Bool.self, forKey: .autoplayEnabled) ?? true
        defaultPlaybackSpeed = try c.decodeIfPresent(Double.self, forKey: .defaultPlaybackSpeed) ?? 1.0
        preferHLS = try c.decodeIfPresent(Bool.self, forKey: .preferHLS) ?? true
        preferredQuality = try c.decodeIfPresent(VideoQualityCap.self, forKey: .preferredQuality) ?? .auto
        resumePlaybackMode = try c.decodeIfPresent(ResumePlaybackMode.self, forKey: .resumePlaybackMode) ?? .ask
        faceIDLockEnabled = try c.decodeIfPresent(Bool.self, forKey: .faceIDLockEnabled) ?? false
        neuroEnabled = try c.decodeIfPresent(Bool.self, forKey: .neuroEnabled) ?? true
        appleAIEnabled = try c.decodeIfPresent(Bool.self, forKey: .appleAIEnabled) ?? true
        subscriptionNotificationsEnabled = try c.decodeIfPresent(Bool.self, forKey: .subscriptionNotificationsEnabled) ?? false
    }
}

// MARK: - Local Profiles

struct FlowProfile: Identifiable, Hashable, Codable {
    static let defaultID = "default"
    static let paletteNames = ["teal", "red", "blue", "purple", "orange", "green", "pink", "indigo"]

    let id: String
    var name: String
    var colorName: String
    var createdAt: Date = Date()

    static var defaultProfile: FlowProfile {
        FlowProfile(id: defaultID, name: "Personal", colorName: "teal")
    }

    var initial: String {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        return String(trimmed.prefix(1)).uppercased().isEmpty ? "F" : String(trimmed.prefix(1)).uppercased()
    }
}

// MARK: - Backup Bundle

struct FlowBackupBundle: Codable {
    var version: Int = 1
    var exportedAt: Date = Date()
    var history: [HistoryEntry]
    var favorites: [VideoItem]
    var subscriptions: [ChannelInfo]
    var playlists: [UserPlaylist]
    var bookmarkedShorts: [VideoItem]
    var settings: AppSettings
    var neuroProfileJSON: String?
}
