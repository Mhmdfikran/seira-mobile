package bot.seira.companion.ui.profile

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import bot.seira.companion.core.BackupModel
import bot.seira.companion.core.Bot
import bot.seira.companion.core.CompanionJson
import bot.seira.companion.core.Instance
import bot.seira.companion.ui.CompanionTheme
import bot.seira.companion.ui.LocalCompanion
import bot.seira.companion.ui.WiringScene
import bot.seira.companion.ui.theme.ThemeMode
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BackupModelsGroupTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val scene by lazy { WiringScene() }

    private fun bot(fallback: String = "") = CompanionJson.decodeFromString<Bot>(
        """{"id":"b1","threadId":"t1","name":"Scout","title":"","description":"","notifications":true,
        "color":"#000000","unread":false,"createdAt":1.0,"modelSelection":{"instanceId":"claude","model":"opus"}$fallback}""",
    )

    private fun instance(id: String, driver: String, models: String) = CompanionJson.decodeFromString<Instance>(
        """{"instanceId":"$id","driverKind":"$driver","displayName":"${id.uppercase()}","snapshot":{"state":"available","authenticated":true},
        "models":{"default":"${models.substringBefore(',')}","options":[${models.split(',').joinToString(",") { """{"id":"$it","label":"${it.uppercase()}"}""" }}]}}""",
    )

    private val instances = listOf(instance("claude", "claudeAgent", "opus,sonnet"), instance("codex", "codex", "gpt"))

    private fun show(bot: Bot, list: List<Instance> = instances, onSave: (List<BackupModel>) -> Unit = {}) = compose.setContent {
        CompositionLocalProvider(LocalCompanion provides scene.environment) {
            CompanionTheme(mode = ThemeMode.LIGHT, darkTheme = false) {
                BackupModelsGroup(bot = bot, instances = list, saving = false, onSave = onSave)
            }
        }
    }

    @Test
    fun `adding a backup picks the engine's first free model and notes a shared account`() {
        val saved = mutableListOf<List<BackupModel>>()
        show(bot(), onSave = { saved += it })

        compose.onNodeWithText("Backup models for this bot").assertIsDisplayed()
        compose.onNodeWithTag("backup-model-add").performClick()
        compose.onNodeWithText("Same account as the main AI: it shares the usage limit.").assertIsDisplayed()
        compose.onNodeWithTag("backup-choice-claude").performClick()

        assertEquals(listOf(listOf(BackupModel("claude", "sonnet"))), saved)
    }

    @Test
    fun `a backup can change model or be removed`() {
        val saved = mutableListOf<List<BackupModel>>()
        show(bot(""","fallback":[{"instanceId":"claude","model":"sonnet"},{"instanceId":"codex","model":"gpt"}]"""), onSave = { saved += it })

        compose.onNodeWithText("1. CLAUDE").assertIsDisplayed()
        compose.onNodeWithText("SONNET").assertIsDisplayed()
        compose.onNodeWithTag("backup-model-remove-0").performClick()
        assertEquals(listOf(BackupModel("codex", "gpt")), saved.last())
    }

    @Test
    fun `no other engine means nothing to add`() {
        show(bot(""","fallback":[{"instanceId":"claude","model":"sonnet"}]"""), list = listOf(instance("claude", "claudeAgent", "opus,sonnet")))
        compose.onNodeWithText("No other AI is available").assertIsDisplayed()
        compose.onNodeWithTag("backup-model-add").assertIsNotEnabled()
    }

    @Test
    fun `keep warm follows the workspace until set`() {
        val chosen = mutableListOf<Boolean?>()
        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides scene.environment) {
                CompanionTheme(mode = ThemeMode.LIGHT, darkTheme = false) {
                    KeepWarmGroup(value = null, workspaceOn = true, saving = false, onChange = { chosen += it })
                }
            }
        }
        compose.onNodeWithText("Same as Settings (On)").assertIsDisplayed()
        compose.onNodeWithTag("keep-warm-false").performClick()
        compose.onNodeWithTag("keep-warm-follow").performClick()
        assertEquals(listOf<Boolean?>(false), chosen)
    }
}
