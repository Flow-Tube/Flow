import SwiftUI

struct NotificationsView: View {
    @EnvironmentObject private var store: LocalStore
    @EnvironmentObject private var player: FlowPlayerManager
    @EnvironmentObject private var notifier: SubscriptionNotificationManager

    var body: some View {
        List {
            if !notifier.isAuthorized {
                Section {
                    HStack(spacing: 12) {
                        Image(systemName: "bell.badge.fill")
                            .font(.title2)
                            .foregroundStyle(.red)
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Enable Upload Alerts")
                                .font(.subheadline.weight(.semibold))
                            Text("Get notified locally when subscribed channels post new videos.")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                        Spacer()
                        Button("Allow") {
                            Task {
                                let ok = await notifier.requestPermissionAndEnable()
                                if ok {
                                    await notifier.checkForNewUploads(sendLocalAlerts: false)
                                }
                            }
                        }
                        .flowGlassProminentButtonStyle()
                    }
                    .padding(.vertical, 4)
                }
            }

            if store.notifications.isEmpty {
                ContentUnavailableView(
                    "No New Uploads",
                    systemImage: "bell.slash",
                    description: Text(store.subscriptions.isEmpty
                        ? "Subscribe to channels or import your YouTube Takeout to get upload alerts."
                        : "Pull down or tap Check Now to fetch the latest uploads.")
                )
                .listRowBackground(Color.clear)
            } else {
                ForEach(store.notifications) { item in
                    Button {
                        player.playVideo(item.video)
                    } label: {
                        HStack(alignment: .top, spacing: 12) {
                            Circle()
                                .fill(item.isRead ? Color.clear : Color.blue)
                                .frame(width: 8, height: 8)
                                .padding(.top, 20)

                            VStack(alignment: .leading, spacing: 4) {
                                Text(item.channelName)
                                    .font(.caption.weight(.bold))
                                    .foregroundStyle(.secondary)
                                Text(item.video.title)
                                    .font(.subheadline.weight(.medium))
                                    .foregroundStyle(.primary)
                                    .lineLimit(2)
                                Text(item.receivedAt, style: .relative)
                                    .font(.caption2)
                                    .foregroundStyle(.tertiary)
                            }
                            Spacer(minLength: 6)
                            AsyncThumbView(url: item.video.highResThumbnailURL, cornerRadius: 8)
                                .frame(width: 104, height: 58)
                                .clipped()
                        }
                        .padding(.vertical, 2)
                    }
                    .buttonStyle(.plain)
                }
            }
        }
        .listStyle(.plain)
        .navigationTitle("Notifications")
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button {
                    Task { await notifier.checkForNewUploads(sendLocalAlerts: true) }
                } label: {
                    if notifier.isChecking {
                        ProgressView()
                    } else {
                        Image(systemName: "arrow.clockwise")
                    }
                }
            }
        }
        .refreshable {
            await notifier.checkForNewUploads(sendLocalAlerts: true)
        }
        .onAppear {
            store.markAllNotificationsRead()
        }
    }
}
