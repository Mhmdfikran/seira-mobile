import CompanionCore
import SwiftUI

/// Backup models and the prompt-cache keep-warm choice of one bot. Advanced mode and an admin
/// pairing only: the computer lets no other pairing change them.
struct BotBackupSections: View {
    let bot: Bot
    let instances: [Instance]
    let modelsLoaded: Bool
    /// The workspace's keep-warm setting; nil hides the choice on a computer without it.
    let workspaceKeepWarm: Bool?

    @EnvironmentObject private var session: Session
    @State private var saving = false
    @State private var choice: BackupChoice?

    /// The bot itself, not a thread's view of it: the main model is the bot's own.
    private var current: Bot { session.state.bot(bot.id) ?? bot }
    private var chain: [BackupModel] { BackupModels.chain(current) }
    private var available: [Instance] { BackupModels.available(current, instances) }

    var body: some View {
        if modelsLoaded {
            backupSection
        }
        if let workspaceKeepWarm {
            keepWarmSection(workspaceOn: workspaceKeepWarm)
        }
    }

    private var backupSection: some View {
        Section {
            ForEach(Array(chain.enumerated()), id: \.offset) { index, entry in
                backupRow(index: index, entry: entry)
            }
            if chain.count < BackupModels.max {
                addRow
            }
        } header: {
            Text("Backup models for this bot")
        } footer: {
            Text("Used in order, with no other setting, when this bot's AI is at its usage limit or the provider proves a request never started. Work that may have run is not replayed. Only that thread switches; bot defaults and other threads stay unchanged. Backup provider charges may apply.")
        }
        .sheet(item: $choice) { picked in
            BackupChoiceSheet(
                title: sheetTitle(picked),
                options: options(for: picked),
                onPick: { id in pick(id, for: picked) },
                onCancel: { choice = nil }
            )
        }
    }

    private func backupRow(index: Int, entry: BackupModel) -> some View {
        let engine = name(entry.instanceId)
        return HStack {
            Button { choice = .model(index) } label: {
                VStack(alignment: .leading, spacing: 2) {
                    Text(verbatim: "\(index + 1). \(engine)")
                        .foregroundStyle(Color.primary)
                    Text(verbatim: modelLabel(index: index, entry: entry))
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .buttonStyle(.borderless)
            Button {
                Task { await save(BackupModels.removing(current, at: index)) }
            } label: {
                Image(systemName: "xmark")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(.secondary)
            }
            .buttonStyle(.borderless)
            .accessibilityLabel(Text("Remove \(engine) from the fallback list"))
        }
        .disabled(saving)
    }

    private var addRow: some View {
        let none = available.isEmpty
        let title: LocalizedStringKey = none ? "No other AI is available" : "Add an AI…"
        let color: Color = none ? .secondary : .accentColor
        return Button { choice = .engine } label: {
            Text(title).foregroundStyle(color)
        }
        .disabled(none || saving)
    }

    private func keepWarmSection(workspaceOn: Bool) -> some View {
        Section {
            ForEach(keepWarmOptions(workspaceOn: workspaceOn)) { option in
                keepWarmRow(option)
            }
        } header: {
            Text("Keep prompt cache warm")
        } footer: {
            Text("Idle Claude threads with a big context get one cache read every 50 minutes for the window set in Settings → You and your bots → Limits.")
        }
    }

    private func keepWarmRow(_ option: KeepWarmOption) -> some View {
        let chosen = option.value == current.cacheKeepWarm
        return Button {
            guard !chosen else { return }
            Task { await saveKeepWarm(option.value) }
        } label: {
            HStack {
                Text(verbatim: option.label)
                    .foregroundStyle(Color.primary)
                Spacer()
                if chosen {
                    Image(systemName: "checkmark")
                        .foregroundStyle(Color.accentColor)
                }
            }
        }
        .disabled(saving)
    }

    private func keepWarmOptions(workspaceOn: Bool) -> [KeepWarmOption] {
        let on = String(localized: "On")
        let off = String(localized: "Off")
        let workspace = workspaceOn ? on : off
        return [
            KeepWarmOption(value: nil, label: String(localized: "Same as Settings (\(workspace))")),
            KeepWarmOption(value: true, label: on),
            KeepWarmOption(value: false, label: off),
        ]
    }

    private func name(_ instanceId: String) -> String {
        instances.first { $0.instanceId == instanceId }?.displayName ?? instanceId
    }

    private func modelLabel(index: Int, entry: BackupModel) -> String {
        BackupModels.models(for: current, at: index, instances).first { $0.id == entry.model }?.label ?? entry.model
    }

    private func sheetTitle(_ picked: BackupChoice) -> Text {
        switch picked {
        case .engine:
            return Text("Add a backup AI")
        case let .model(index):
            let instanceId = chain.indices.contains(index) ? chain[index].instanceId : ""
            return Text("Model for \(name(instanceId))")
        }
    }

    private func options(for picked: BackupChoice) -> [BackupOption] {
        switch picked {
        case .engine:
            let main = instances.first { $0.instanceId == current.modelSelection.instanceId }
            return available.map { instance in
                BackupOption(
                    id: instance.instanceId,
                    label: instance.displayName ?? instance.instanceId,
                    note: noteText(BackupModels.note(main: main, backup: instance))
                )
            }
        case let .model(index):
            return BackupModels.models(for: current, at: index, instances).map {
                BackupOption(id: $0.id, label: $0.label, note: nil)
            }
        }
    }

    private func noteText(_ note: BackupModels.Note?) -> LocalizedStringKey? {
        switch note {
        case .sameAccount:
            return "Same account as the main AI: it shares the usage limit."
        case .otherSignIn:
            return "Another sign-in to the main AI: used only while the main one is signed out, never at its usage limit (provider terms)."
        case nil:
            return nil
        }
    }

    private func pick(_ id: String, for picked: BackupChoice) {
        choice = nil
        switch picked {
        case .engine:
            guard let updated = BackupModels.adding(current, instanceId: id, instances) else { return }
            Task { await save(updated) }
        case let .model(index):
            guard chain.indices.contains(index), id != chain[index].model else { return }
            Task { await save(BackupModels.withModel(current, at: index, model: id)) }
        }
    }

    private func save(_ updated: [BackupModel]) async {
        saving = true
        defer { saving = false }
        _ = await session.setBackupModels(updated, for: current)
    }

    private func saveKeepWarm(_ value: Bool?) async {
        saving = true
        defer { saving = false }
        _ = await session.setCacheKeepWarm(value, for: current)
    }
}

/// Picking a new backup's engine, or another model for backup `index`.
private enum BackupChoice: Identifiable, Hashable {
    case engine
    case model(Int)

    var id: String {
        switch self {
        case .engine: return "engine"
        case let .model(index): return "model-\(index)"
        }
    }
}

private struct BackupOption: Identifiable {
    let id: String
    let label: String
    let note: LocalizedStringKey?
}

/// `value` nil follows the workspace setting, as on desktop.
private struct KeepWarmOption: Identifiable {
    let value: Bool?
    let label: String

    var id: String { value.map { $0 ? "on" : "off" } ?? "follow" }
}

private struct BackupChoiceSheet: View {
    let title: Text
    let options: [BackupOption]
    let onPick: (String) -> Void
    let onCancel: () -> Void

    var body: some View {
        NavigationStack {
            List(options) { option in
                Button { onPick(option.id) } label: {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(verbatim: option.label)
                            .foregroundStyle(Color.primary)
                        if let note = option.note {
                            Text(note)
                                .font(.footnote)
                                .foregroundStyle(.secondary)
                        }
                    }
                }
            }
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel", action: onCancel) }
            }
        }
        .presentationDetents([.medium, .large])
    }
}
