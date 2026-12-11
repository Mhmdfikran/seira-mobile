package bot.seira.companion.ui.profile

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import bot.seira.companion.R
import bot.seira.companion.core.BackupModel
import bot.seira.companion.core.BackupModels
import bot.seira.companion.core.Bot
import bot.seira.companion.core.Instance
import bot.seira.companion.ui.LocalCompanion
import bot.seira.companion.ui.theme.Seira
import bot.seira.companion.ui.theme.SeiraIcons
import kotlinx.coroutines.launch

/** Picking a new backup's engine, or another model for backup [index]. */
private sealed interface BackupChoice {
    data object Engine : BackupChoice
    data class Model(val index: Int) : BackupChoice
}

/** Advanced, admin pairing only: the computer lets no other pairing change these. */
@Composable
internal fun BackupModelsSection(bot: Bot, instances: List<Instance>, loaded: Boolean) {
    val session = LocalCompanion.current.session
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var keepWarmShown by remember { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(Unit) {
        keepWarmShown = session.configStatus()?.cacheKeepWarm?.enabled
    }

    if (loaded) {
        BackupModelsGroup(
            bot = bot,
            instances = instances,
            saving = saving,
            onSave = { chain ->
                saving = true
                scope.launch {
                    try {
                        session.setBackupModels(bot, chain)
                    } finally {
                        saving = false
                    }
                }
            },
        )
    }
    keepWarmShown?.let { workspaceOn ->
        KeepWarmGroup(
            value = bot.cacheKeepWarm,
            workspaceOn = workspaceOn,
            saving = saving,
            onChange = { value ->
                saving = true
                scope.launch {
                    try {
                        session.setCacheKeepWarm(bot, value)
                    } finally {
                        saving = false
                    }
                }
            },
        )
    }
}

@Composable
internal fun BackupModelsGroup(
    bot: Bot,
    instances: List<Instance>,
    saving: Boolean,
    onSave: (List<BackupModel>) -> Unit,
) {
    val colors = Seira.colors
    val chain = BackupModels.chain(bot)
    val available = BackupModels.available(bot, instances)
    val nameOf = { id: String -> instances.firstOrNull { it.instanceId == id }?.displayName ?: id }
    var choosing by remember { mutableStateOf<BackupChoice?>(null) }

    ProfileGroup(
        title = stringResource(R.string.backup_models_title),
        note = stringResource(R.string.backup_models_uses),
        modifier = Modifier.testTag("backup-models"),
    ) {
        chain.forEachIndexed { index, entry ->
            if (index > 0) CardDivider()
            val label = BackupModels.modelsFor(bot, index, instances).firstOrNull { it.id == entry.model }?.label ?: entry.model
            ProfileRow(
                title = "${index + 1}. ${nameOf(entry.instanceId)}",
                subtitle = label,
                enabled = !saving,
                modifier = Modifier.testTag("backup-model-$index"),
                onClick = { choosing = BackupChoice.Model(index) },
                trailing = {
                    val removeLabel = stringResource(R.string.backup_models_remove, nameOf(entry.instanceId))
                    IconButton(
                        enabled = !saving,
                        onClick = { onSave(BackupModels.remove(bot, index)) },
                        modifier = Modifier.testTag("backup-model-remove-$index"),
                    ) {
                        Icon(SeiraIcons.X, contentDescription = removeLabel, tint = colors.ink3, modifier = Modifier.size(16.dp))
                    }
                },
            )
        }
        if (chain.size < BackupModels.MAX) {
            if (chain.isNotEmpty()) CardDivider()
            ProfileRow(
                title = stringResource(if (available.isEmpty()) R.string.backup_models_none else R.string.backup_models_add_option),
                titleColor = if (available.isEmpty()) colors.ink3 else colors.accent,
                enabled = available.isNotEmpty() && !saving,
                modifier = Modifier.testTag("backup-model-add"),
                onClick = { choosing = BackupChoice.Engine },
            )
        }
    }

    when (val choice = choosing) {
        null -> Unit
        BackupChoice.Engine -> {
            val main = instances.firstOrNull { it.instanceId == bot.modelSelection.instanceId }
            ChoiceDialog(
                title = stringResource(R.string.backup_models_add),
                options = available.map { instance ->
                    val note = when (BackupModels.note(main, instance)) {
                        BackupModels.Note.SAME_ACCOUNT -> stringResource(R.string.backup_models_same_account)
                        BackupModels.Note.OTHER_SIGN_IN -> stringResource(R.string.backup_models_other_sign_in)
                        null -> null
                    }
                    Triple(instance.instanceId, instance.displayName ?: instance.instanceId, note)
                },
                onPick = { id ->
                    choosing = null
                    BackupModels.add(bot, id, instances)?.let(onSave)
                },
                onDismiss = { choosing = null },
            )
        }
        is BackupChoice.Model -> {
            val entry = chain.getOrNull(choice.index)
            ChoiceDialog(
                title = stringResource(R.string.backup_models_model, nameOf(entry?.instanceId.orEmpty())),
                options = BackupModels.modelsFor(bot, choice.index, instances).map { Triple(it.id, it.label, null) },
                onPick = { model ->
                    choosing = null
                    if (model != entry?.model) onSave(BackupModels.withModel(bot, choice.index, model))
                },
                onDismiss = { choosing = null },
            )
        }
    }
}

@Composable
private fun ChoiceDialog(
    title: String,
    options: List<Triple<String, String, String?>>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { (id, label, note) ->
                    ProfileRow(
                        title = label,
                        subtitle = note,
                        modifier = Modifier.testTag("backup-choice-$id"),
                        onClick = { onPick(id) },
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_models_cancel)) } },
    )
}

/** `null` follows the workspace setting, as on desktop. */
@Composable
internal fun KeepWarmGroup(value: Boolean?, workspaceOn: Boolean, saving: Boolean, onChange: (Boolean?) -> Unit) {
    val colors = Seira.colors
    val on = stringResource(R.string.keep_warm_on)
    val off = stringResource(R.string.keep_warm_off)
    val options = listOf(
        null to stringResource(R.string.keep_warm_follow, if (workspaceOn) on else off),
        true to on,
        false to off,
    )
    ProfileGroup(
        title = stringResource(R.string.keep_warm_title),
        note = stringResource(R.string.keep_warm_help),
        modifier = Modifier.testTag("keep-warm"),
    ) {
        options.forEachIndexed { index, (choice, label) ->
            if (index > 0) CardDivider()
            ProfileRow(
                title = label,
                enabled = !saving,
                modifier = Modifier.testTag("keep-warm-${choice ?: "follow"}"),
                onClick = { if (choice != value) onChange(choice) },
                trailing = if (choice == value) {
                    { Icon(SeiraIcons.Check, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp)) }
                } else {
                    null
                },
            )
        }
    }
}
