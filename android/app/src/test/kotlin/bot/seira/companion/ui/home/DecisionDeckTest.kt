package bot.seira.companion.ui.home

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import bot.seira.companion.core.Bot
import bot.seira.companion.core.Chat
import bot.seira.companion.core.ModelSelection
import bot.seira.companion.core.OptionCard
import bot.seira.companion.ui.CARD_SWIPE_CONFIRM_BUTTON_TAG
import bot.seira.companion.ui.CARD_SWIPE_CONFIRM_TAG
import bot.seira.companion.ui.CARD_SWIPE_FRAME_TAG
import bot.seira.companion.ui.ChatUpdate
import bot.seira.companion.ui.CompanionTheme
import bot.seira.companion.ui.LocalCompanion
import bot.seira.companion.ui.UpdateKind
import bot.seira.companion.ui.WiringScene
import bot.seira.companion.ui.captureDesign
import bot.seira.companion.ui.home.inbox.DecisionDeck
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
class DecisionDeckTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val scene by lazy { WiringScene() }
    private val sent = mutableListOf<String>()

    private fun update(name: String, title: String, requestId: String, tool: String? = "Bash", options: List<String> = listOf("Allow", "Deny")) =
        ChatUpdate(
            Chat.BotChat(
                Bot(
                    name.lowercase(), "${name.lowercase()}-t", name, "Role", "", true, "blue", false,
                    ModelSelection("default", "default"), 0.0,
                ),
            ),
            UpdateKind.NEEDS_YOU,
            "npm test",
            OptionCard(
                title = title, subtitle = "npm test", options = options, requestId = requestId, tool = tool,
                requestType = if (tool == null) "question" else "permission",
            ),
        )

    private val rhea = update("Rhea", "Open the bank export", "r1")
    private val pippa = update("Pippa", "Read the inbox", "r2")
    private val felix = update("Felix", "Which list?", "r3", tool = null, options = listOf("Warm leads", "All leads"))

    private var decisions by mutableStateOf(listOf(rhea, pippa, felix))

    private fun show() = compose.setContent {
        CompositionLocalProvider(LocalCompanion provides scene.environment) {
            CompanionTheme(mode = ThemeMode.DARK, darkTheme = true) { Deck() }
        }
    }

    @Composable
    private fun Deck() = DecisionDeck(
        decisions = decisions,
        onAnswer = { update, card, choice ->
            sent += "${card.requestId}:$choice"
            decisions = decisions - update
        },
        onOpenChat = {},
        modifier = Modifier.padding(16.dp),
    )

    private fun swipeTop(right: Boolean) {
        compose.onNodeWithTag(CARD_SWIPE_FRAME_TAG).performTouchInput {
            if (right) swipeRight(startX = width * 0.2f, endX = width * 0.9f) else swipeLeft(startX = width * 0.8f, endX = width * 0.1f)
        }
        compose.waitForIdle()
    }

    @Test
    fun `a swipe sends nothing until Confirm`() {
        show()
        swipeTop(right = true)
        assertEquals(emptyList(), sent)
        compose.onNodeWithText("Rhea · Open the bank export").assertIsDisplayed()
        compose.onNodeWithText("Read the inbox").assertIsDisplayed()
        compose.onNodeWithTag(CARD_SWIPE_CONFIRM_BUTTON_TAG).performClick()
        compose.waitForIdle()
        assertEquals(listOf("r1:Allow"), sent)
        compose.onNodeWithTag(CARD_SWIPE_CONFIRM_TAG).assertDoesNotExist()
    }

    @Test
    fun `a swipe left confirms the card's own Deny`() {
        show()
        swipeTop(right = false)
        compose.onNodeWithTag(CARD_SWIPE_CONFIRM_BUTTON_TAG).performClick()
        compose.waitForIdle()
        assertEquals(listOf("r1:Deny"), sent)
    }

    @Test
    fun `Cancel brings the card back`() {
        show()
        swipeTop(right = true)
        compose.onNodeWithText("Cancel").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Open the bank export").assertIsDisplayed()
        assertEquals(emptyList(), sent)
    }

    @Test
    fun `a second swipe brings the unconfirmed card back unsent`() {
        show()
        swipeTop(right = true)
        swipeTop(right = true)
        compose.onNodeWithText("Pippa · Read the inbox").assertIsDisplayed()
        compose.onNodeWithText("Open the bank export").assertIsDisplayed()
        assertEquals(emptyList(), sent)
    }

    @Test
    fun `a request settled elsewhere takes its confirm row with it`() {
        show()
        swipeTop(right = true)
        decisions = decisions - rhea
        compose.waitForIdle()
        compose.onNodeWithTag(CARD_SWIPE_CONFIRM_TAG).assertDoesNotExist()
        assertEquals(emptyList(), sent)
    }

    @Test
    fun `a replaced request is not answered by the old swipe`() {
        show()
        swipeTop(right = true)
        decisions = listOf(update("Rhea", "Delete the export", "r9"), pippa)
        compose.waitForIdle()
        compose.onNodeWithTag(CARD_SWIPE_CONFIRM_TAG).assertDoesNotExist()
        assertEquals(emptyList(), sent)
    }

    @Test
    fun `Not now moves the card to the back and the last card has no Not now`() {
        show()
        compose.onNodeWithTag("decision-not-now").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Read the inbox").assertIsDisplayed()
        decisions = listOf(felix)
        compose.waitForIdle()
        compose.onNodeWithText("Which list?").assertIsDisplayed()
        compose.onNodeWithTag("decision-not-now").assertDoesNotExist()
        compose.onNodeWithTag(CARD_SWIPE_FRAME_TAG).assertDoesNotExist()
    }

    @Test
    fun `the buttons answer at once`() {
        show()
        compose.onNodeWithText("Allow").performClick()
        compose.waitForIdle()
        assertEquals(listOf("r1:Allow"), sent)
    }

    @Test fun deckDark() = capture(ThemeMode.DARK)

    @Test fun deckLight() = capture(ThemeMode.LIGHT)

    @Test fun askedDark() = capture(ThemeMode.DARK, "inbox-deck-asked") { swipeTop(right = true) }

    private fun capture(mode: ThemeMode, name: String = "inbox-deck", before: () -> Unit = {}) {
        compose.captureDesign(name, mode, before) {
            CompositionLocalProvider(LocalCompanion provides scene.environment) { Deck() }
        }
    }
}
