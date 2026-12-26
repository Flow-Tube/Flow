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
                Toggle("Prefer Adaptive HLS (up to 1080p)", isOn: $store.settings.preferHLS)
                Toggle("Autoplay Next Video", isOn: $store.settings.autoplayEnabled)
                Toggle("Background Audio", isOn: $store.settings.backgroundAudioEnabled)
                Picker("Default Speed", selection: $store.settings.defaultPlaybackSpeed) {
                    ForEach([0.75, 1.0, 1.25, 1.5, 2.0], id: \.self) { speed in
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

            Section("FlowNeuro Recommendations") {
                Toggle("On-Device Learning", isOn: $store.settings.neuroEnabled)
                NavigationLink(value: AppRoute.tasteDashboard) {
                    Label("Your Taste Dashboard", systemImage: "sparkles")
                }
            }

            Section("Privacy & Backup") {
                Toggle("Face ID App Lock", isOn: $store.settings.faceIDLockEnabled)
                Button("Export Full Backup (JSON)") {
                    if let data = store.exportBackupJSON() {
                        backupDocument = FlowJSONDocument(data: data)
                        showExporter = true
                    }
                }
                Button("Import Backup (JSON)") {
                    showImporter = true
                }
                Button("Wipe All Local Data", role: .destructive) {
                    showWipeConfirm = true
                }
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
        .fileImporter(isPresented: $showImporter, allowedContentTypes: [.json]) { result in
            switch result {
            case .success(let url):
                let access = url.startAccessingSecurityScopedResource()
                defer { if access { url.stopAccessingSecurityScopedResource() } }
                if let data = try? Data(contentsOf: url), store.importBackupJSON(data) {
                    statusMessage = "Backup imported successfully."
                } else {
                    statusMessage = "Could not read backup file."
                }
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
