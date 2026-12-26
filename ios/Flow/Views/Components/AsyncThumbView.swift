import SwiftUI
import UIKit

final class FlowImageCache {
    static let shared = NSCache<NSURL, UIImage>()
}

struct AsyncThumbView: View {
    let url: URL?
    var contentMode: ContentMode = .fill
    var cornerRadius: CGFloat = 12

    @State private var image: UIImage?
    @State private var loadedURL: URL?

    var body: some View {
        ZStack {
            Color.secondary.opacity(0.16)
            if let image {
                Image(uiImage: image)
                    .resizable()
                    .aspectRatio(contentMode: contentMode)
            } else {
                Image(systemName: "play.rectangle.fill")
                    .font(.title3)
                    .foregroundStyle(.secondary.opacity(0.45))
            }
        }
        .clipShape(RoundedRectangle(cornerRadius: cornerRadius, style: .continuous))
        .task(id: url) {
            await load()
        }
    }

    private func load() async {
        guard let url else { return }
        if loadedURL == url && image != nil { return }
        if let cached = FlowImageCache.shared.object(forKey: url as NSURL) {
            image = cached
            loadedURL = url
            return
        }
        do {
            let (data, _) = try await URLSession.shared.data(from: url)
            if let decoded = UIImage(data: data) {
                FlowImageCache.shared.setObject(decoded, forKey: url as NSURL)
                image = decoded
                loadedURL = url
            }
        } catch {
            // Keep placeholder silently.
        }
    }
}
