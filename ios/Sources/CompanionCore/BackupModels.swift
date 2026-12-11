import Foundation

/// Desktop's backup-model rules (`FallbackChain` in `ModelSection.tsx`, `backupNote` in
/// `engine-rail.ts`). Backups may share an engine with the main model or each other, never a model.
public enum BackupModels {
    /// The most backups a bot keeps; the computer refuses more.
    public static let max = 5

    /// Engines a person signs in to with a subscription (`shared/limit-backup.ts`).
    private static let subscriptionDrivers: Set<String> = ["claudeAgent", "codex", "grokAgent", "antigravityAgent", "opencodeGo"]

    public enum Note: Hashable, Sendable { case sameAccount, otherSignIn }

    public static func chain(_ bot: Bot) -> [BackupModel] { bot.fallback ?? [] }

    private static func taken(_ bot: Bot, _ instanceId: String, _ model: String, except: Int? = nil) -> Bool {
        (bot.modelSelection.instanceId == instanceId && bot.modelSelection.model == model)
            || chain(bot).enumerated().contains { at, entry in at != except && entry.instanceId == instanceId && entry.model == model }
    }

    /// Models an engine offers now: not blocked, not waiting for a tool update, and signed in unless custom.
    public static func offered(_ instance: Instance?) -> [ModelOption] {
        guard let instance else { return [] }
        return instance.models.options.filter { model in
            model.orgBlocked != true && model.needsCliUpdate != true
                && (instance.snapshot.authenticated != false || model.custom == true)
        }
    }

    private static func defaultOffered(_ instance: Instance) -> Bool {
        if let listed = instance.models.options.first(where: { $0.id == instance.models.default }) {
            return offered(instance).contains(listed)
        }
        return instance.snapshot.authenticated != false
    }

    /// The model a new backup on `instance` starts with: its default first, else its first free model.
    public static func freeModel(_ bot: Bot, _ instance: Instance) -> String? {
        let candidates = (defaultOffered(instance) ? [instance.models.default] : []) + offered(instance).map(\.id)
        return candidates.first { !$0.trimmingCharacters(in: .whitespaces).isEmpty && !taken(bot, instance.instanceId, $0) }
    }

    /// Engines that can still give a backup.
    public static func available(_ bot: Bot, _ instances: [Instance]) -> [Instance] {
        instances.filter {
            $0.snapshot.isAvailable && !$0.models.default.trimmingCharacters(in: .whitespaces).isEmpty && freeModel(bot, $0) != nil
        }
    }

    /// The models backup `index` may switch to; its own model stays listed even when no longer offered.
    public static func models(for bot: Bot, at index: Int, _ instances: [Instance]) -> [ModelOption] {
        let entries = chain(bot)
        guard entries.indices.contains(index) else { return [] }
        let entry = entries[index]
        let choices = offered(instances.first { $0.instanceId == entry.instanceId })
            .filter { !taken(bot, entry.instanceId, $0.id, except: index) }
        return choices.contains { $0.id == entry.model } ? choices : [ModelOption(id: entry.model, label: entry.model)] + choices
    }

    /// The chain with a backup on `instanceId` added at the end; nil when there is no room or no free model.
    public static func adding(_ bot: Bot, instanceId: String, _ instances: [Instance]) -> [BackupModel]? {
        guard chain(bot).count < max,
              let instance = available(bot, instances).first(where: { $0.instanceId == instanceId }),
              let model = freeModel(bot, instance)
        else { return nil }
        return chain(bot) + [BackupModel(instanceId: instanceId, model: model)]
    }

    /// The chain without backup `index`.
    public static func removing(_ bot: Bot, at index: Int) -> [BackupModel] {
        chain(bot).enumerated().filter { $0.offset != index }.map(\.element)
    }

    /// The chain with backup `index` switched to `model`.
    public static func withModel(_ bot: Bot, at index: Int, model: String) -> [BackupModel] {
        chain(bot).enumerated().map { at, entry in
            at == index ? BackupModel(instanceId: entry.instanceId, model: model) : entry
        }
    }

    /// Why a backup engine may not help at the main model's usage limit; nil when it can.
    public static func note(main: Instance?, backup: Instance) -> Note? {
        guard let main else { return nil }
        if backup.instanceId == main.instanceId { return .sameAccount }
        let otherSignIn = backup.driverKind == main.driverKind && subscriptionDrivers.contains(main.driverKind)
        return otherSignIn && backup.access != "api" ? .otherSignIn : nil
    }
}
