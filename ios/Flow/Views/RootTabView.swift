import SwiftUI
import LocalAuthentication

enum FlowTab: Hashable {
    case home
    case music
    case shorts
    case library
    case search
}

struct RootTabView: View {
    @EnvironmentObject private var store: LocalStore
    @EnvironmentObject private var player: FlowPlayerManager
    @Environment(\.scenePhase) private var scenePhase

    @State private var selectedTab: FlowTab = .home
    @State private var isUnlocked: Bool = true
    @State private var authError: String?

    var body: some View {
        ZStack {
            tabContent
                .opacity(store.settings.faceIDLockEnabled && !isUnlocked ? 0 : 1)

            if store.settings.faceIDLockEnabled && !isUnlocked {
                lockOverlay
            }
        }
        .fullScreenCover(isPresented: $player.isVideoSheetPresented) {
            VideoPlayerView()
                .environmentObject(store)
                .environmentObject(player)
                .environmentObject(FlowNeuroEngine.shared)
                .environmentObject(DownloadManager.shared)
        }
        .sheet(isPresented: $player.isMusicSheetPresented) {
            MusicPlayerSheet()
                .environmentObject(store)
                .environmentObject(player)
                .environmentObject(FlowNeuroEngine.shared)
                .presentationDragIndicator(.visible)
        }
        .onAppear {
            if store.settings.faceIDLockEnabled {
                isUnlocked = false
                authenticate()
            }
        }
        .onChange(of: scenePhase) { _, newPhase in
            if newPhase == .background && store.settings.faceIDLockEnabled {
                isUnlocked = false
            } else if newPhase == .active && store.settings.faceIDLockEnabled && !isUnlocked {
                authenticate()
            }
        }
    }

    @ViewBuilder
    private var tabContent: some View {
        if #available(iOS 26.0, *) {
            TabView(selection: $selectedTab) {
                Tab("Home", systemImage: "house.fill", value: FlowTab.home) {
                    NavigationStack {
                        HomeView()
                            .navigationDestination(for: AppRoute.self) { route in
                                RouteDestinationView(route: route)
                            }
                    }
                }
                Tab("Music", systemImage: "music.note", value: FlowTab.music) {
                    NavigationStack {
                        MusicView()
                            .navigationDestination(for: AppRoute.self) { route in
                                RouteDestinationView(route: route)
                            }
                    }
                }
                Tab("Shorts", systemImage: "play.square.stack.fill", value: FlowTab.shorts) {
                    ShortsView()
                }
                Tab("Library", systemImage: "books.vertical.fill", value: FlowTab.library) {
                    NavigationStack {
                        LibraryView()
                            .navigationDestination(for: AppRoute.self) { route in
                                RouteDestinationView(route: route)
                            }
                    }
                }
                Tab(value: FlowTab.search, role: .search) {
                    NavigationStack {
                        SearchView()
                            .navigationDestination(for: AppRoute.self) { route in
                                RouteDestinationView(route: route)
                            }
                    }
                }
            }
            .flowTabBarMinimize()
            .tabViewBottomAccessory(isEnabled: player.currentVideo != nil) {
                MiniPlayerBar()
            }
        } else {
            ZStack(alignment: .bottom) {
                TabView(selection: $selectedTab) {
                    Tab("Home", systemImage: "house.fill", value: FlowTab.home) {
                        NavigationStack {
                            HomeView()
                                .navigationDestination(for: AppRoute.self) { route in
                                    RouteDestinationView(route: route)
                                }
                        }
                    }
                    Tab("Music", systemImage: "music.note", value: FlowTab.music) {
                        NavigationStack {
                            MusicView()
                                .navigationDestination(for: AppRoute.self) { route in
                                    RouteDestinationView(route: route)
                                }
                        }
                    }
                    Tab("Shorts", systemImage: "play.square.stack.fill", value: FlowTab.shorts) {
                        ShortsView()
                    }
                    Tab("Library", systemImage: "books.vertical.fill", value: FlowTab.library) {
                        NavigationStack {
                            LibraryView()
                                .navigationDestination(for: AppRoute.self) { route in
                                    RouteDestinationView(route: route)
                                }
                        }
                    }
                    Tab(value: FlowTab.search, role: .search) {
                        NavigationStack {
                            SearchView()
                                .navigationDestination(for: AppRoute.self) { route in
                                    RouteDestinationView(route: route)
                                }
                        }
                    }
                }
                if player.currentVideo != nil && selectedTab != .shorts {
                    MiniPlayerBar()
                        .padding(.horizontal, 12)
                        .padding(.bottom, 58)
                }
            }
        }
    }

    private var lockOverlay: some View {
        VStack(spacing: 20) {
            Image(systemName: "lock.shield.fill")
                .font(.system(size: 54))
                .foregroundStyle(.tint)
            Text("Flow is Locked")
                .font(.title2.bold())
            if let authError {
                Text(authError)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 32)
            }
            Button {
                authenticate()
            } label: {
                Label("Unlock with Face ID", systemImage: "faceid")
                    .padding(.horizontal, 12)
                    .padding(.vertical, 6)
            }
            .flowGlassProminentButtonStyle()
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(.background)
    }

    private func authenticate() {
        let context = LAContext()
        var error: NSError?
        guard context.canEvaluatePolicy(.deviceOwnerAuthentication, error: &error) else {
            isUnlocked = true
            return
        }
        context.evaluatePolicy(.deviceOwnerAuthentication, localizedReason: "Unlock Flow") { success, evalError in
            Task { @MainActor in
                if success {
                    isUnlocked = true
                    authError = nil
                } else {
                    authError = evalError?.localizedDescription
                }
            }
        }
    }
}

struct RouteDestinationView: View {
    let route: AppRoute

    var body: some View {
        switch route {
        case .channel(let id, let name):
            ChannelView(channelId: id, fallbackName: name)
        case .playlist(let id, let title):
            PlaylistView(playlistId: id, fallbackTitle: title, localPlaylistId: nil)
        case .localPlaylist(let id):
            PlaylistView(playlistId: nil, fallbackTitle: "Playlist", localPlaylistId: id)
        case .subscriptions:
            SubscriptionsView()
        case .tasteDashboard:
            TasteDashboardView()
        case .settings:
            SettingsView()
        case .downloads:
            LibraryCollectionView(kind: .downloads)
        case .history:
            LibraryCollectionView(kind: .history)
        case .favorites:
            LibraryCollectionView(kind: .favorites)
        case .bookmarkedShorts:
            LibraryCollectionView(kind: .shorts)
        }
    }
}
