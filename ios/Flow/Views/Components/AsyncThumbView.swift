import SwiftUI
import UIKit

struct AsyncThumbView: View {
    let url: URL?
    var contentMode: ContentMode = .fill
    var cornerRadius: CGFloat = 12
    var maxPixelSize: Int = 640

    @State private var image: UIImage?
    @State private var loadedURL: URL?

    private var immediateImage: UIImage? {
        if let image, loadedURL == url { return image }
        if let url {
            return FlowImageLoader.cachedMemoryImage(for: url, maxPixelSize: maxPixelSize)
        }
        return nil
    }

    var body: some View {
        ZStack {
            Color.secondary.opacity(0.14)
            if let shown = immediateImage {
                Image(uiImage: shown)
                    .resizable()
                    .aspectRatio(contentMode: contentMode)
            } else {
                Image(systemName: "play.rectangle.fill")
                    .font(.title3)
                    .foregroundStyle(.secondary.opacity(0.35))
            }
        }
        .clipShape(RoundedRectangle(cornerRadius: cornerRadius, style: .continuous))
        .task(id: url) {
            await load()
        }
    }

    private func load() async {
        guard let url else {
            image = nil
            loadedURL = nil
            return
        }
        if loadedURL == url && image != nil { return }
        if let mem = FlowImageLoader.cachedMemoryImage(for: url, maxPixelSize: maxPixelSize) {
            image = mem
            loadedURL = url
            return
        }
        if let fetched = await FlowImageLoader.shared.image(for: url, maxPixelSize: maxPixelSize) {
            guard !Task.isCancelled else { return }
            image = fetched
            loadedURL = url
        }
    }
}

/// Shared circular channel avatar with automatic LocalStore hydration fallback and initial letter badge.
struct ChannelAvatarView: View {
    let channelId: String
    let channelName: String
    let avatarURL: String
    var size: CGFloat = 36

    @EnvironmentObject private var store: LocalStore

    private var resolvedURL: URL? {
        let raw = store.resolvedChannelAvatar(channelId: channelId, current: avatarURL)
        guard !raw.isEmpty else { return nil }
        return URL(string: raw)
    }

    private var resolvedName: String {
        store.resolvedChannelName(channelId: channelId, current: channelName)
    }

    var body: some View {
        if let url = resolvedURL {
            AsyncThumbView(url: url, contentMode: .fill, cornerRadius: size / 2, maxPixelSize: 160)
                .frame(width: size, height: size)
                .clipShape(Circle())
                .accessibilityHidden(true)
        } else {
            Circle()
                .fill(Color.secondary.opacity(0.24))
                .frame(width: size, height: size)
                .overlay(
                    Text(String(resolvedName.trimmingCharacters(in: .whitespaces).prefix(1)).uppercased().ifEmpty("F"))
                        .font(.system(size: max(11, size * 0.40), weight: .bold))
                        .foregroundStyle(.primary)
                )
                .accessibilityHidden(true)
        }
    }
}

private extension String {
    func ifEmpty(_ fallback: String) -> String {
        isEmpty ? fallback : self
    }
}
