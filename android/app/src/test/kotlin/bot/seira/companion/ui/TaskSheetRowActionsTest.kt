package bot.seira.companion.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import bot.seira.companion.core.Bot
import bot.seira.companion.core.BotTask
import bot.seira.companion.core.Chat
import bot.seira.companion.core.Connection
import bot.seira.companion.core.Fleet
import bot.seira.companion.core.Frame
import bot.seira.companion.core.StreamFrame
import bot.seira.companion.waitFor
import kotlin.test.assertTrue
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class TaskSheetRowActionsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>(
        effectContext = object : MotionDurationScale { override val scaleFactor = 0f },
    )

    private lateinit var server: MockWebServer
    private lateinit var scene: WiringScene
    private val longTitle = "Quarterly planning notes for the whole marketing team and the agency"
    private val fixture = bot().copy(
        threadId = "first",
        messages = emptyList(),
        tasks = listOf(
            BotTask(threadId = "first", title = "First thread", createdAt = 0.0),
            BotTask(threadId = "long", title = longTitle, createdAt = 0.0),
        ),
    )

    @Before
    fun startServer() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path == "/api/instances" ->
                    MockResponse().setHeader("Content-Type", "application/json").setBody("""{"instances":[]}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.start()
    }

    @After
    fun stopServer() {
        if (::scene.isInitialized) scene.session.disconnect()
        server.shutdown()
    }

    @Test
    fun `a long thread title keeps at least 200 dp on a 360 dp phone`() {
        mount()
        val width = compose.onNodeWithText(longTitle).getBoundsInRoot().width
        assertTrue(width >= 200.dp, "title width was $width")
    }

    @Test
    fun `the row menu offers the thread actions`() {
        mount()
        compose.onNodeWithContentDescription("Actions for First thread").performClick()
        compose.onNodeWithText("Pin").assertIsDisplayed()
        compose.onNodeWithText("Archive").assertIsDisplayed()
        compose.onNodeWithText("Rename thread").assertIsDisplayed()
        compose.onNodeWithText("Snooze").assertIsDisplayed()
        compose.onNodeWithText("Delete").assertIsDisplayed()
    }

    @Test
    fun `Delete in the row menu asks to confirm that thread`() {
        mount()
        compose.onNodeWithContentDescription("Actions for $longTitle").performClick()
        compose.onNodeWithText("Delete").performClick()
        compose.onNodeWithText("Delete $longTitle?").assertIsDisplayed()
    }

    @Test
    fun `the row action button is named after its thread`() {
        mount()
        compose.onNodeWithContentDescription("Actions for $longTitle").assertIsDisplayed()
        compose.onNodeWithContentDescription("Actions for First thread").assertIsDisplayed()
    }

    @Test
    fun `a working thread cannot be snoozed from the menu`() {
        val working = fixture.copy(tasks = fixture.tasks!!.map {
            if (it.threadId == "first") it.copy(busy = true, activity = "working") else it
        })
        mount(working)
        compose.onNodeWithContentDescription("Actions for First thread").performClick()
        compose.onNodeWithText("Snooze").assertIsNotEnabled()
    }

    private fun mount(bot: Bot = fixture) {
        scene = WiringScene(
            connection = Connection(id = "row-fixture", name = "Offline fixture", host = "127.0.0.1", port = server.port),
            fleet = Fleet(listOf(bot), emptyList()),
            events = {
                flow {
                    emit(StreamFrame(Frame.Hello(cursor = "fixture:1", resumed = false), seq = 1))
                    awaitCancellation()
                }
            },
        )
        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides scene.environment) {
                CompanionTheme(darkTheme = false) {
                    val state by scene.session.state.collectAsState()
                    if (state.bot(bot.id) != null) {
                        TaskSheet(Chat.BotChat(bot), onDismiss = {}, onSelectTask = {})
                    }
                }
            }
        }
        compose.runOnIdle { scene.session.connect() }
        compose.waitFor { scene.session.state.value.bot(bot.id) != null }
    }
}
