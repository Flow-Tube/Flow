import Foundation
import Combine

@MainActor
final class DownloadManager: ObservableObject {
    static let shared = DownloadManager()

    @Published private(set) var activeDownloads: Set<String> = []
    @Published var lastError: String?

    private init() {}

    func download(video: VideoItem, audioOnly: Bool) async {
        guard !activeDownloads.contains(video.id) else { return }
        activeDownloads.insert(video.id)
        defer { activeDownloads.remove(video.id) }

        do {
            let resolution = try await InnerTubeService.shared.resolveStreams(videoId: video.id, preferHLS: false)
            let chosen: StreamOption?
            if audioOnly {
                chosen = resolution.audioOptions.first
            } else {
                chosen = resolution.videoOptions.first(where: { !$0.isHLS }) ?? resolution.audioOptions.first
            }
            guard let option = chosen, let remoteURL = option.parsedURL else {
                lastError = "No downloadable MP4/M4A stream available for this video."
                return
            }

            let sponsorSegments = await SponsorBlockService.shared.fetchSegments(videoId: video.id)

            var request = URLRequest(url: remoteURL)
            request.setValue(option.userAgent, forHTTPHeaderField: "User-Agent")

            let (tempURL, response) = try await URLSession.shared.download(for: request)
            guard let http = response as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
                lastError = "Download failed (HTTP \((response as? HTTPURLResponse)?.statusCode ?? -1))."
                return
            }

            let ext = option.isAudioOnly ? "m4a" : "mp4"
            let fileName = "\(video.id)_\(option.isAudioOnly ? "audio" : "video").\(ext)"
            let dest = LocalStore.shared.downloadsDirectory.appendingPathComponent(fileName)
            let fm = FileManager.default
            if fm.fileExists(atPath: dest.path) {
                try? fm.removeItem(at: dest)
            }
            try fm.moveItem(at: tempURL, to: dest)

            let attrs = try? fm.attributesOfItem(atPath: dest.path)
            let size = (attrs?[.size] as? Int64) ?? 0

            let item = OfflineDownload(
                video: video,
                localFileName: fileName,
                isAudioOnly: option.isAudioOnly,
                qualityLabel: option.label,
                byteSize: size,
                downloadedAt: Date(),
                sponsorSegments: sponsorSegments
            )
            LocalStore.shared.addDownload(item)
        } catch {
            lastError = error.localizedDescription
        }
    }
}
