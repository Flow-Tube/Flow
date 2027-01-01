import Foundation

/// Exact InnerTube client definitions mirrored from Flow Android's `YouTubeClient.kt`.
struct YouTubeClientConfig {
    let clientName: String
    let clientVersion: String
    let clientId: String
    let userAgent: String
    var osName: String? = nil
    var osVersion: String? = nil
    var deviceMake: String? = nil
    var deviceModel: String? = nil
    var androidSdkVersion: String? = nil
    var platform: String? = nil
    var sendsTimeZone: Bool = false

    static let originYouTube = "https://www.youtube.com"
    static let originYouTubeMusic = "https://music.youtube.com"
    static let apiYouTube = "https://www.youtube.com/youtubei/v1/"
    static let apiYouTubeMusic = "https://music.youtube.com/youtubei/v1/"

    static let webUserAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"

    static let web = YouTubeClientConfig(
        clientName: "WEB",
        clientVersion: "2.20261123.08.00",
        clientId: "1",
        userAgent: webUserAgent,
        platform: "DESKTOP",
        sendsTimeZone: true
    )

    static let webRemix = YouTubeClientConfig(
        clientName: "WEB_REMIX",
        clientVersion: "1.20261122.17.00",
        clientId: "67",
        userAgent: webUserAgent
    )

    /// Primary direct-URL client (from Flow's InnerTubeVideoStreamExtractor):
    /// serves direct URLs and live HLS without a PO token or `n` cipher decode.
    static let visionOS = YouTubeClientConfig(
        clientName: "VISIONOS",
        clientVersion: "1.02",
        clientId: "101",
        userAgent: "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15",
        osName: "visionOS",
        osVersion: "26.5.23O471",
        deviceMake: "Apple",
        deviceModel: "RealityDevice17,1"
    )

    static let visionOS106 = YouTubeClientConfig(
        clientName: "VISIONOS",
        clientVersion: "1.06",
        clientId: "101",
        userAgent: "com.google.visionosyoutube/1.06 (RealityDevice14,1; U; CPU visionOS 27_2 like Mac OS X; en_US) gzip",
        osName: "visionOS",
        osVersion: "27.2",
        deviceMake: "Apple",
        deviceModel: "RealityDevice14,1"
    )

    static let iPadOS = YouTubeClientConfig(
        clientName: "IOS",
        clientVersion: "21.03.3",
        clientId: "5",
        userAgent: "com.google.ios.youtube/21.03.3 (iPad7,6; U; CPU iPadOS 17_7_10 like Mac OS X; en-US)",
        osName: "iPadOS",
        osVersion: "17.7.10.21H450",
        deviceMake: "Apple",
        deviceModel: "iPad7,6"
    )

    static let iOS = YouTubeClientConfig(
        clientName: "IOS",
        clientVersion: "21.03.1",
        clientId: "5",
        userAgent: "com.google.ios.youtube/21.03.1 (iPhone16,2; U; CPU iOS 18_2 like Mac OS X;)",
        osVersion: "18.2.22C152"
    )

    static let androidVR165 = YouTubeClientConfig(
        clientName: "ANDROID_VR",
        clientVersion: "1.65.10",
        clientId: "28",
        userAgent: "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
        osName: "Android",
        osVersion: "12L",
        deviceMake: "Oculus",
        deviceModel: "Quest 3",
        androidSdkVersion: "32"
    )

    static let androidMobile = YouTubeClientConfig(
        clientName: "ANDROID",
        clientVersion: "21.03.38",
        clientId: "3",
        userAgent: "com.google.android.youtube/21.03.38 (Linux; U; Android 14) gzip",
        osName: "Android",
        osVersion: "14",
        deviceMake: "Google",
        deviceModel: "Pixel 6 Pro",
        androidSdkVersion: "34"
    )

    static let androidMusic = YouTubeClientConfig(
        clientName: "ANDROID_MUSIC",
        clientVersion: "7.21.50",
        clientId: "21",
        userAgent: "com.google.android.apps.youtube.music/7.21.50 (Linux; U; Android 14) gzip",
        osName: "Android",
        osVersion: "14",
        androidSdkVersion: "34"
    )

    /// Stream extraction ladder ordered for AVPlayer compatibility (HLS & direct MP4/M4A without cipher).
    static let streamLadder: [YouTubeClientConfig] = [
        .visionOS,
        .iPadOS,
        .iOS,
        .visionOS106,
        .androidVR165,
        .androidMobile
    ]

    func contextDictionary(gl: String, hl: String, visitorData: String?) -> [String: Any] {
        var client: [String: Any] = [
            "clientName": clientName,
            "clientVersion": clientVersion,
            "gl": gl,
            "hl": hl
        ]
        if let osName { client["osName"] = osName }
        if let osVersion { client["osVersion"] = osVersion }
        if let deviceMake { client["deviceMake"] = deviceMake }
        if let deviceModel { client["deviceModel"] = deviceModel }
        if let androidSdkVersion { client["androidSdkVersion"] = androidSdkVersion }
        if let platform { client["platform"] = platform }
        if let visitorData, !visitorData.isEmpty { client["visitorData"] = visitorData }
        if sendsTimeZone {
            let tz = TimeZone.current
            client["timeZone"] = tz.identifier
            client["utcOffsetMinutes"] = tz.secondsFromGMT() / 60
        }
        return [
            "client": client,
            "user": ["lockedSafetyMode": false]
        ]
    }
}
