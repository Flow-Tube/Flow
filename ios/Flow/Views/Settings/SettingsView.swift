import SwiftUI
import UniformTypeIdentifiers

struct SettingsView: View {
    @EnvironmentObject private var store: LocalStore
    @EnvironmentObject private var neuro: FlowNeuroEngine

    @State private var showExporter = false
    @State private var showImporter = false
    @State private var showWipeConfirm = false
    @State private var backupDocument: FlowJSONDocument?
    @State private var statusMessage: String?

    private var appVersionText: String {
        let short = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "3.0.0"
        let build = Bundle.main.infoDictionary?["CFBundleVersion"] as? String ?? "0"
        return "\(short) (build \(build))"
    }

    var body: some View {
        Form {
            Section("Appearance") {
                Picker("Theme", selection: $store.settings.theme) {
                    ForEach(FlowThemeID.allCases) { theme in
                        Text(theme.displayName).tag(theme)
                    }
                }
            }

            Section("Playback") {
                Picker("Default Video Quality", selection: $store.settings.preferredQuality) {
                    ForEach(VideoQualityCap.allCases) { cap in
                        Text(cap.displayName).tag(cap)
                    }
                }
                Toggle("Prefer Adaptive HLS (up to 1080p+)", isOn: $store.settings.preferHLS)
                Toggle("Autoplay Next Video", isOn: $store.settings.autoplayEnabled)
                Toggle("Background Audio", isOn: $store.settings.backgroundAudioEnabled)
                Picker("Default Speed", selection: $store.settings.defaultPlaybackSpeed) {
                    ForEach([0.5, 0.75, 1.0, 1.25, 1.5, 1.75, 2.0], id: \.self) { speed in
                        Text(String(format: "%.2gx", speed)).tag(speed)
                    }
                }
            }

            Section("Integrations (Ad-Free & Community)") {
                Toggle("SponsorBlock", isOn: $store.settings.sponsorBlockEnabled)
                if store.settings.sponsorBlockEnabled {
                    ForEach(SponsorBlockCategory.allCases) { cat in
                        Picker(cat.displayName, selection: Binding(
                            get: { store.settings.action(for: cat.rawValue) },
                            set: { newAction in
                                store.settings.sponsorBlockActions[cat.rawValue] = newAction
                                store.save()
                            }
                        )) {
                            ForEach(SponsorBlockAction.allCases) { act in
                                Text(act.displayName).tag(act)
                            }
                        }
                    }
                }
                Toggle("DeArrow Titles & Thumbnails", isOn: $store.settings.deArrowEnabled)
                Toggle("Return YouTube Dislike", isOn: $store.settings.returnYouTubeDislikeEnabled)
            }

            Section("FlowNeuro & Apple AI") {
                Toggle("On-Device Learning (FlowNeuro)", isOn: $store.settings.neuroEnabled)
                Toggle("Apple On-Device AI Ranking", isOn: $store.settings.appleAIEnabled)
                Toggle("Subscription Upload Alerts", isOn: Binding(
                    get: { store.settings.subscriptionNotificationsEnabled },
                    set: { enabled in
                        store.settings.subscriptionNotificationsEnabled = enabled
                        store.save()
                        if enabled {
                            Task {
                                let granted = await SubscriptionNotificationManager.shared.requestPermissionAndEnable()
                                statusMessage = granted
                                    ? "Upload alerts enabled. Checking subscriptions…"
                                    : "Notification permission denied in iOS Settings."
                                if granted {
                                    await SubscriptionNotificationManager.shared.checkForNewUploads(sendLocalAlerts: false)
                                }
                            }
                        }
                    }
                ))
                NavigationLink(value: AppRoute.tasteDashboard) {
                    Label("Your Taste Dashboard", systemImage: "sparkles")
                }
                NavigationLink(value: AppRoute.notifications) {
                    Label("Upload Notifications", systemImage: "bell.badge")
                }
            }

            Section {
                Toggle(isOn: $store.settings.faceIDLockEnabled) {
                    Label("Face ID App Lock", systemImage: "faceid")
                }
                Button {
                    showImporter = true
                } label: {
                    Label("Import Google Takeout (.zip) / File", systemImage: "square.and.arrow.down")
                }
                Button {
                    if let data = store.exportBackupJSON() {
                        backupDocument = FlowJSONDocument(data: data)
                        showExporter = true
                    }
                } label: {
                    Label("Export Full Backup (JSON)", systemImage: "square.and.arrow.up")
                }
                Button(role: .destructive) {
                    showWipeConfirm = true
                } label: {
                    Label("Wipe All Local Data", systemImage: "trash")
                }
            } header: {
                Text("Privacy & Data Import")
            } footer: {
                Text("Drop your entire Google Takeout .zip (YouTube and YouTube Music) to import subscriptions, watch history, search history, and playlists in one go — also supports standalone .csv/.json, NewPipe, and Flow backups.")
            }

            Section("About") {
                LabeledContent("Version", value: appVersionText)
                LabeledContent("Engine", value: "SwiftUI + AVPlayer + InnerTube")
                LabeledContent("Distribution", value: "Sideloadly (Unsigned IPA)")
                LabeledContent("License", value: "GPL-3.0")
            }

            if let statusMessage {
                Section {
                    Text(statusMessage)
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
            }
        }
        .navigationTitle("Settings")
        .onChange(of: store.settings) { _, _ in
            store.save()
        }
        .fileExporter(
            isPresented: $showExporter,
            document: backupDocument,
            contentType: .json,
            defaultFilename: "flow-ios-backup.json"
        ) { result in
            if case .success = result {
                statusMessage = "Backup exported successfully."
            }
        }
        .fileImporter(
            isPresented: $showImporter,
            allowedContentTypes: [.zip, .json, .commaSeparatedText, .plainText]
        ) { result in
            switch result {
            case .success(let url):
                let access = url.startAccessingSecurityScopedResource()
                defer { if access { url.stopAccessingSecurityScopedResource() } }
                guard let data = try? Data(contentsOf: url) else {
                    statusMessage = "Could not read selected file."
                    return
                }
                let summary = YouTubeDataImporter.importFile(
                    data: data,
                    fileName: url.lastPathComponent,
                    store: store,
                    neuro: neuro
                )
                statusMessage = summary.message
            case .failure(let error):
                statusMessage = error.localizedDescription
            }
        }
        .confirmationDialog("Wipe all local history, playlists, downloads, and taste data?", isPresented: $showWipeConfirm, titleVisibility: .visible) {
            Button("Wipe Everything", role: .destructive) {
                store.wipeAllData()
                statusMessage = "All local data deleted."
            }
            Button("Cancel", role: .cancel) {}
        }
    }
}

struct FlowJSONDocument: FileDocument {
    static var readableContentTypes: [UTType] { [.json] }
    var data: Data

    init(data: Data) {
        self.data = data
    }

    init(configuration: ReadConfiguration) throws {
        self.data = configuration.file.regularFileContents ?? Data()
    }

    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
        FileWrapper(regularFileWithContents: data)
    }
}
