import SwiftUI

extension FlowProfile {
    static func swiftUIColor(for name: String) -> Color {
        switch name.lowercased() {
        case "red": return .red
        case "blue": return .blue
        case "purple": return .purple
        case "orange": return .orange
        case "green": return .green
        case "pink": return .pink
        case "indigo": return .indigo
        default: return .teal
        }
    }
}

/// Solid YouTube-style local account/profile switcher with Incognito toggle.
struct ProfileSwitcherSheet: View {
    @EnvironmentObject private var store: LocalStore
    @Environment(\.dismiss) private var dismiss

    @State private var showCreateForm = false
    @State private var newName = ""
    @State private var selectedColor = "blue"
    @State private var editingProfile: FlowProfile?
    @State private var editName = ""
    @State private var editColor = "teal"

    var body: some View {
        NavigationStack {
            List {
                Section {
                    Button {
                        store.setIncognito(!store.isIncognito)
                        dismiss()
                    } label: {
                        HStack(spacing: 12) {
                            ZStack {
                                Circle()
                                    .fill(Color.secondary.opacity(0.22))
                                    .frame(width: 42, height: 42)
                                Image(systemName: "eyeglasses")
                                    .font(.title3.weight(.semibold))
                                    .foregroundStyle(.primary)
                            }
                            VStack(alignment: .leading, spacing: 2) {
                                Text(store.isIncognito ? "Turn off Incognito" : "Turn on Incognito")
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(.primary)
                                Text(store.isIncognito
                                     ? "Resume your profile and history"
                                     : "Pause watch history, searches & taste learning")
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                            Spacer()
                            if store.isIncognito {
                                Image(systemName: "checkmark.circle.fill")
                                    .foregroundStyle(.green)
                            }
                        }
                        .padding(.vertical, 2)
                    }
                }

                Section("Local Profiles") {
                    ForEach(store.profiles) { profile in
                        let isActive = !store.isIncognito && store.activeProfileId == profile.id
                        Button {
                            store.switchProfile(to: profile.id)
                            dismiss()
                        } label: {
                            HStack(spacing: 12) {
                                ZStack {
                                    Circle()
                                        .fill(FlowProfile.swiftUIColor(for: profile.colorName))
                                        .frame(width: 42, height: 42)
                                    Text(profile.initial)
                                        .font(.headline.bold())
                                        .foregroundStyle(.white)
                                }
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(profile.name)
                                        .font(.subheadline.weight(.semibold))
                                        .foregroundStyle(.primary)
                                    Text(isActive ? "Active profile" : "Tap to switch")
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                }
                                Spacer()
                                if isActive {
                                    Image(systemName: "checkmark.circle.fill")
                                        .foregroundStyle(.red)
                                }
                            }
                            .padding(.vertical, 2)
                        }
                        .swipeActions(edge: .trailing) {
                            if store.profiles.count > 1 {
                                Button(role: .destructive) {
                                    store.deleteProfile(id: profile.id)
                                } label: {
                                    Label("Delete", systemImage: "trash")
                                }
                            }
                            Button {
                                editingProfile = profile
                                editName = profile.name
                                editColor = profile.colorName
                            } label: {
                                Label("Edit", systemImage: "pencil")
                            }
                            .tint(.blue)
                        }
                    }

                    Button {
                        newName = ""
                        selectedColor = FlowProfile.paletteNames.randomElement() ?? "blue"
                        showCreateForm = true
                    } label: {
                        Label("Create New Profile", systemImage: "plus.circle.fill")
                            .font(.subheadline.weight(.semibold))
                    }
                }
            }
            .listStyle(.insetGrouped)
            .navigationTitle("Profiles")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { dismiss() }
                }
            }
            .sheet(isPresented: $showCreateForm) {
                profileEditorSheet(
                    title: "New Profile",
                    name: $newName,
                    colorName: $selectedColor,
                    confirmLabel: "Create"
                ) {
                    store.createProfile(name: newName, colorName: selectedColor, switchImmediately: true)
                    showCreateForm = false
                    dismiss()
                }
                .presentationDetents([.height(300)])
                .presentationDragIndicator(.visible)
            }
            .sheet(item: $editingProfile) { profile in
                profileEditorSheet(
                    title: "Edit Profile",
                    name: $editName,
                    colorName: $editColor,
                    confirmLabel: "Save"
                ) {
                    store.updateProfile(id: profile.id, name: editName, colorName: editColor)
                    editingProfile = nil
                }
                .presentationDetents([.height(300)])
                .presentationDragIndicator(.visible)
            }
        }
        .presentationBackground(Color(.systemBackground))
    }

    private func profileEditorSheet(
        title: String,
        name: Binding<String>,
        colorName: Binding<String>,
        confirmLabel: String,
        onSave: @escaping () -> Void
    ) -> some View {
        NavigationStack {
            Form {
                Section("Profile Name") {
                    TextField("e.g. Work, Music, Kids", text: name)
                }
                Section("Avatar Color") {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 14) {
                            ForEach(FlowProfile.paletteNames, id: \.self) { cname in
                                Button {
                                    colorName.wrappedValue = cname
                                } label: {
                                    ZStack {
                                        Circle()
                                            .fill(FlowProfile.swiftUIColor(for: cname))
                                            .frame(width: 34, height: 34)
                                        if colorName.wrappedValue == cname {
                                            Image(systemName: "checkmark")
                                                .font(.caption.bold())
                                                .foregroundStyle(.white)
                                        }
                                    }
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        .padding(.vertical, 4)
                    }
                }
            }
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button("Cancel") {
                        showCreateForm = false
                        editingProfile = nil
                    }
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button(confirmLabel) { onSave() }
                        .fontWeight(.bold)
                        .disabled(name.wrappedValue.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
        }
    }
}
