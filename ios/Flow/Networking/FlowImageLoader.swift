import Foundation
import UIKit
import ImageIO
import CryptoKit

/// Bounded memory + disk thumbnail loader with off-main-thread ImageIO downsampling,
/// in-flight request coalescing, and prefetch support.
actor FlowImageLoader {
    static let shared = FlowImageLoader()

    /// Synchronous memory lookup used by views to avoid a placeholder flash on scroll.
    static let memoryCache: NSCache<NSString, UIImage> = {
        let cache = NSCache<NSString, UIImage>()
        cache.countLimit = 140
        cache.totalCostLimit = 64 * 1024 * 1024 // 64 MB
        return cache
    }()

    private static let maxDiskBytes: Int64 = 120 * 1024 * 1024 // 120 MB

    private let diskDirectory: URL
    private let session: URLSession
    private var inFlight: [String: Task<UIImage?, Never>] = [:]
    private var writeCount = 0

    private init() {
        let caches = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first!
        let dir = caches.appendingPathComponent("FlowThumbnails", isDirectory: true)
        if !FileManager.default.fileExists(atPath: dir.path) {
            try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        }
        self.diskDirectory = dir

        let cfg = URLSessionConfiguration.default
        cfg.timeoutIntervalForRequest = 10
        cfg.timeoutIntervalForResource = 20
        cfg.httpMaximumConnectionsPerHost = 6
        cfg.requestCachePolicy = .returnCacheDataElseLoad
        self.session = URLSession(configuration: cfg)
    }

    static func cacheKey(for url: URL, maxPixelSize: Int) -> String {
        "\(url.absoluteString)@\(maxPixelSize)"
    }

    static func cachedMemoryImage(for url: URL, maxPixelSize: Int) -> UIImage? {
        memoryCache.object(forKey: cacheKey(for: url, maxPixelSize: maxPixelSize) as NSString)
    }

    func image(for url: URL, maxPixelSize: Int = 640) async -> UIImage? {
        let key = Self.cacheKey(for: url, maxPixelSize: maxPixelSize)

        if let mem = Self.memoryCache.object(forKey: key as NSString) {
            return mem
        }

        if let existing = inFlight[key] {
            return await existing.value
        }

        let diskURL = diskFileURL(for: key)
        let session = self.session

        let task = Task.detached(priority: .userInitiated) { [diskURL] () -> UIImage? in
            // 1) Try disk cache
            if let diskData = try? Data(contentsOf: diskURL),
               let downsampled = Self.downsample(data: diskData, maxPixelSize: maxPixelSize) {
                try? FileManager.default.setAttributes(
                    [.modificationDate: Date()],
                    ofItemAtPath: diskURL.path
                )
                return downsampled
            }

            // 2) Fetch from network
            guard !Task.isCancelled else { return nil }
            guard let (data, response) = try? await session.data(from: url),
                  let http = response as? HTTPURLResponse,
                  (200...299).contains(http.statusCode),
                  !data.isEmpty else {
                return nil
            }

            try? data.write(to: diskURL, options: [.atomic])
            return Self.downsample(data: data, maxPixelSize: maxPixelSize)
        }

        inFlight[key] = task
        let result = await task.value
        inFlight[key] = nil

        if let img = result {
            Self.memoryCache.setObject(img, forKey: key as NSString, cost: Self.estimatedByteCost(img))
            writeCount += 1
            if writeCount % 25 == 0 {
                pruneDiskCacheIfNeeded()
            }
        }
        return result
    }

    func prefetch(urls: [URL], maxPixelSize: Int = 640) {
        for url in urls.prefix(6) {
            let key = Self.cacheKey(for: url, maxPixelSize: maxPixelSize)
            if Self.memoryCache.object(forKey: key as NSString) != nil || inFlight[key] != nil {
                continue
            }
            Task.detached(priority: .utility) {
                _ = await FlowImageLoader.shared.image(for: url, maxPixelSize: maxPixelSize)
            }
        }
    }

    private func diskFileURL(for key: String) -> URL {
        let hash = SHA256.hash(data: Data(key.utf8))
            .map { String(format: "%02x", $0) }
            .joined()
        return diskDirectory.appendingPathComponent(hash)
    }

    private func pruneDiskCacheIfNeeded() {
        let fm = FileManager.default
        let keys: [URLResourceKey] = [.fileSizeKey, .contentModificationDateKey]
        guard let urls = try? fm.contentsOfDirectory(at: diskDirectory, includingPropertiesForKeys: keys, options: [.skipsHiddenFiles]) else {
            return
        }

        var entries: [(url: URL, size: Int64, date: Date)] = []
        var totalSize: Int64 = 0
        for file in urls {
            guard let values = try? file.resourceValues(forKeys: Set(keys)) else { continue }
            let size = Int64(values.fileSize ?? 0)
            let date = values.contentModificationDate ?? .distantPast
            entries.append((file, size, date))
            totalSize += size
        }

        guard totalSize > Self.maxDiskBytes else { return }
        let targetSize = (Self.maxDiskBytes * 3) / 4
        for entry in entries.sorted(by: { $0.date < $1.date }) {
            guard totalSize > targetSize else { break }
            try? fm.removeItem(at: entry.url)
            totalSize -= entry.size
        }
    }

    nonisolated private static func downsample(data: Data, maxPixelSize: Int) -> UIImage? {
        let sourceOptions = [kCGImageSourceShouldCache: false] as CFDictionary
        guard let source = CGImageSourceCreateWithData(data as CFData, sourceOptions) else {
            return UIImage(data: data)
        }
        let downsampleOptions = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceShouldCacheImmediately: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: max(64, maxPixelSize)
        ] as CFDictionary
        guard let cgImage = CGImageSourceCreateThumbnailAtIndex(source, 0, downsampleOptions) else {
            return UIImage(data: data)
        }
        return UIImage(cgImage: cgImage)
    }

    nonisolated private static func estimatedByteCost(_ image: UIImage) -> Int {
        guard let cg = image.cgImage else { return 64 * 1024 }
        return cg.bytesPerRow * cg.height
    }
}
