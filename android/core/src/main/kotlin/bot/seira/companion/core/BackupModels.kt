package bot.seira.companion.core

/**
 * Desktop's backup-model rules (`FallbackChain` in `ModelSection.tsx`, `backupNote` in
 * `engine-rail.ts`). Backups may share an engine with the main model or each other, never a model.
 */
object BackupModels {
    /** The most backups a bot keeps; the computer refuses more. */
    const val MAX = 5

    /** Engines a person signs in to with a subscription (`shared/limit-backup.ts`). */
    private val SUBSCRIPTION_DRIVERS = setOf("claudeAgent", "codex", "grokAgent", "antigravityAgent", "opencodeGo")

    enum class Note { SAME_ACCOUNT, OTHER_SIGN_IN }

    fun chain(bot: Bot): List<BackupModel> = bot.fallback.orEmpty()

    private fun taken(bot: Bot, instanceId: String, model: String, except: Int? = null): Boolean =
        (bot.modelSelection.instanceId == instanceId && bot.modelSelection.model == model) ||
            chain(bot).withIndex().any { (at, entry) -> at != except && entry.instanceId == instanceId && entry.model == model }

    /** Models an engine offers now: not blocked, not waiting for a tool update, and signed in unless custom. */
    fun offered(instance: Instance?): List<ModelOption> =
        instance?.models?.options.orEmpty().filter { model ->
            model.orgBlocked != true && model.needsCliUpdate != true &&
                (instance?.snapshot?.authenticated != false || model.custom == true)
        }

    private fun defaultOffered(instance: Instance): Boolean {
        val listed = instance.models.options.firstOrNull { it.id == instance.models.defaultModel }
        return if (listed != null) listed in offered(instance) else instance.snapshot.authenticated != false
    }

    /** The model a new backup on [instance] starts with: its default first, else its first free model. */
    fun freeModel(bot: Bot, instance: Instance): String? =
        (listOfNotNull(instance.models.defaultModel.takeIf { defaultOffered(instance) }) + offered(instance).map { it.id })
            .firstOrNull { it.isNotBlank() && !taken(bot, instance.instanceId, it) }

    /** Engines that can still give a backup. */
    fun available(bot: Bot, instances: List<Instance>): List<Instance> =
        instances.filter { it.snapshot.isAvailable && it.models.defaultModel.isNotBlank() && freeModel(bot, it) != null }

    /** The models backup [index] may switch to; its own model stays listed even when no longer offered. */
    fun modelsFor(bot: Bot, index: Int, instances: List<Instance>): List<ModelOption> {
        val entry = chain(bot).getOrNull(index) ?: return emptyList()
        val choices = offered(instances.firstOrNull { it.instanceId == entry.instanceId })
            .filterNot { taken(bot, entry.instanceId, it.id, except = index) }
        return if (choices.any { it.id == entry.model }) choices else listOf(ModelOption(entry.model, entry.model)) + choices
    }

    /** The chain with a backup on [instanceId] added at the end; null when there is no room or no free model. */
    fun add(bot: Bot, instanceId: String, instances: List<Instance>): List<BackupModel>? {
        if (chain(bot).size >= MAX) return null
        val instance = available(bot, instances).firstOrNull { it.instanceId == instanceId } ?: return null
        val model = freeModel(bot, instance) ?: return null
        return chain(bot) + BackupModel(instanceId, model)
    }

    fun remove(bot: Bot, index: Int): List<BackupModel> = chain(bot).filterIndexed { at, _ -> at != index }

    fun withModel(bot: Bot, index: Int, model: String): List<BackupModel> =
        chain(bot).mapIndexed { at, entry -> if (at == index) entry.copy(model = model) else entry }

    /** Why a backup engine may not help at the main model's usage limit; null when it can. */
    fun note(main: Instance?, backup: Instance): Note? {
        if (main == null) return null
        if (backup.instanceId == main.instanceId) return Note.SAME_ACCOUNT
        val otherSignIn = backup.driverKind == main.driverKind && main.driverKind in SUBSCRIPTION_DRIVERS
        return if (otherSignIn && backup.access != "api") Note.OTHER_SIGN_IN else null
    }
}
