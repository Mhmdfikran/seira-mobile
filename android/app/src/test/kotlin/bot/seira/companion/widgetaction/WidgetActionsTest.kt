package bot.seira.companion.widgetaction

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import bot.seira.companion.TestWaits
import bot.seira.companion.core.Fleet
import bot.seira.companion.core.GlanceBudget
import bot.seira.companion.core.OptionCard
import bot.seira.companion.core.Session
import bot.seira.companion.glance.GlanceActionHandler
import bot.seira.companion.glance.GlanceActions
import bot.seira.companion.glance.GlanceNotifier
import bot.seira.companion.notifications.NotificationFixture
import bot.seira.companion.notifications.NotificationFixture.BOT_ID
import bot.seira.companion.notifications.NotificationFixture.REQUEST_ID
import bot.seira.companion.notifications.NotificationFixture.THREAD_ID
import bot.seira.companion.notifications.NotificationFixture.answerDispatcher
import bot.seira.companion.notifications.NotificationFixture.liveSession
import bot.seira.companion.routine.RoutineAlarms
import bot.seira.companion.routine.RoutineCountdownObserver
import bot.seira.companion.widget.WidgetFeedback
import bot.seira.companion.widget.WidgetSnapshot
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WidgetActionsTest {
    private lateinit var server: MockWebServer
    private lateinit var context: Application
    private lateinit var feedback: WidgetFeedback
    private var refreshes = 0
    private val clock = 10_000L

    @BeforeTest
    fun setUp() {
        server = MockWebServer().apply { start() }
        context = RuntimeEnvironment.getApplication()
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        context.getSystemService(NotificationManager::class.java).cancelAll()
        feedback = WidgetFeedback(context, { clock }, { _, _, _ -> })
        refreshes = 0
    }

    @AfterTest
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `Deny answers deny and redraws`() = runTest {
        val dispatcher = server.answerDispatcher()
        server.enqueue(NotificationFixture.ok())
        val actions = actions(approvalFleet())

        assertTrue(actions.answer(request(GlanceActions.Choice.DENY), WIDE, TALL))

        assertEquals("deny", behaviorOf(dispatcher.answers.poll(TestWaits.ASYNC_MS, TimeUnit.MILLISECONDS)!!.body.readUtf8()))
        assertEquals(1, refreshes)
        assertNull(feedback.state(WidgetFeedback.ask(REQUEST_ID)))
    }

    @Test
    fun `Allow once answers allow when the whole text fits the widget`() = runTest {
        val dispatcher = server.answerDispatcher()
        server.enqueue(NotificationFixture.ok())
        val actions = actions(approvalFleet())

        assertTrue(actions.answer(request(GlanceActions.Choice.ALLOW), WIDE, TALL))

        val body = dispatcher.answers.poll(TestWaits.ASYNC_MS, TimeUnit.MILLISECONDS)!!.body.readUtf8()
        assertEquals("allow", behaviorOf(body))
        assertFalse(body.contains("always", ignoreCase = true))
    }

    @Test
    fun `Allow once is refused when the text does not fit the size the widget drew at`() = runTest {
        val dispatcher = server.answerDispatcher()
        val actions = actions(approvalFleet())

        assertFalse(actions.answer(request(GlanceActions.Choice.ALLOW), 60, 120))
        assertFalse(actions.answer(request(GlanceActions.Choice.ALLOW), WIDE, 90))

        assertEquals(0, dispatcher.answers.size)
        assertEquals(WidgetFeedback.State.FAILED, feedback.state(WidgetFeedback.ask(REQUEST_ID)))
    }

    @Test
    fun `an option answers the question in words`() = runTest {
        val dispatcher = server.answerDispatcher()
        server.enqueue(NotificationFixture.ok())
        val actions = actions(questionFleet())

        assertTrue(actions.answer(request(GlanceActions.Choice.ANSWER, "main"), WIDE, TALL))

        val body = dispatcher.answers.poll(TestWaits.ASYNC_MS, TimeUnit.MILLISECONDS)!!.body.readUtf8()
        assertEquals("main", Json.parseToJsonElement(body).jsonObject["message"]!!.jsonPrimitive.content)
    }

    @Test
    fun `a failed answer leaves Could not send for the widget and still redraws`() = runTest {
        server.enqueue(MockResponse().setResponseCode(500).setBody("{}"))
        val actions = actions(approvalFleet())

        assertFalse(actions.answer(request(GlanceActions.Choice.DENY), WIDE, TALL))

        assertEquals(WidgetFeedback.State.FAILED, feedback.state(WidgetFeedback.ask(REQUEST_ID)))
        assertEquals(1, refreshes)
    }

    @Test
    fun `an answer for a request that is gone sends nothing and leaves no note`() = runTest {
        val dispatcher = server.answerDispatcher()
        val actions = actions(approvalFleet(requestId = "other"))

        assertFalse(actions.answer(request(GlanceActions.Choice.DENY), WIDE, TALL))

        assertEquals(0, dispatcher.answers.size)
        assertNull(feedback.state(WidgetFeedback.ask(REQUEST_ID)))
    }

    @Test
    fun `a chip sends its words to its bot and shows Sent`() = runTest {
        val dispatcher = server.answerDispatcher()
        server.enqueue(NotificationFixture.ok())
        val actions = actions(Fleet(listOf(NotificationFixture.bot()), emptyList()))
        val prompt = WidgetSnapshot.Prompt("Fix the build", BOT_ID, "Scout")

        assertTrue(actions.sendPrompt(prompt))

        val sent = dispatcher.answers.poll(TestWaits.ASYNC_MS, TimeUnit.MILLISECONDS)!!
        assertEquals("POST", sent.method)
        assertTrue(sent.path!!.contains(BOT_ID))
        assertTrue(sent.body.readUtf8().contains("Fix the build"))
        assertEquals(WidgetFeedback.State.SENT, feedback.state(WidgetFeedback.chip(BOT_ID, prompt.text)))
        assertEquals(1, refreshes)
    }

    @Test
    fun `a chip of a long prompt sends the whole prompt`() = runTest {
        val dispatcher = server.answerDispatcher()
        server.enqueue(NotificationFixture.ok())
        val actions = actions(Fleet(listOf(NotificationFixture.bot()), emptyList()))
        val long = "abcdefghij".repeat(12)

        assertTrue(actions.sendPrompt(WidgetSnapshot.Prompt(long, BOT_ID, "Scout")))

        val sent = dispatcher.answers.poll(TestWaits.ASYNC_MS, TimeUnit.MILLISECONDS)!!
        assertTrue(sent.body.readUtf8().contains(long))
    }

    @Test
    fun `a chip that cannot be sent shows Could not send`() = runTest {
        server.enqueue(MockResponse().setResponseCode(500).setBody("{}"))
        val actions = actions(Fleet(listOf(NotificationFixture.bot()), emptyList()))
        val prompt = WidgetSnapshot.Prompt("Fix the build", BOT_ID, "Scout")

        assertFalse(actions.sendPrompt(prompt))

        assertEquals(WidgetFeedback.State.FAILED, feedback.state(WidgetFeedback.chip(BOT_ID, prompt.text)))
        assertEquals(1, refreshes)
    }

    @Test
    fun `a chip for a bot that is gone sends nothing`() = runTest {
        val dispatcher = server.answerDispatcher()
        val actions = actions(Fleet(listOf(NotificationFixture.bot()), emptyList()))

        assertFalse(actions.sendPrompt(WidgetSnapshot.Prompt("Hi", "other-bot", "Gone")))

        assertEquals(0, dispatcher.answers.size)
        assertEquals(WidgetFeedback.State.FAILED, feedback.state(WidgetFeedback.chip("other-bot", "Hi")))
    }

    @Test
    fun `Run now starts the routine and redraws the widgets`() = runTest {
        val requests = routineServer(runStatus = 200)
        val actions = actions(Fleet(listOf(NotificationFixture.bot()), emptyList()))

        assertTrue(actions.runRoutine("routine-1"))

        assertTrue(requests.contains("POST /api/routines/routine-1/run"))
        assertEquals(1, refreshes)
        assertNull(feedback.state(WidgetFeedback.routine("routine-1")))
    }

    @Test
    fun `a Run now that fails shows Could not send and still redraws`() = runTest {
        routineServer(runStatus = 500)
        val actions = actions(Fleet(listOf(NotificationFixture.bot()), emptyList()))

        assertFalse(actions.runRoutine("routine-1"))

        assertEquals(WidgetFeedback.State.FAILED, feedback.state(WidgetFeedback.routine("routine-1")))
        assertEquals(1, refreshes)
    }

    private fun routineServer(runStatus: Int): MutableList<String> {
        val requests = java.util.concurrent.CopyOnWriteArrayList<String>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests += "${request.method} ${request.path}"
                return when {
                    request.method == "GET" && request.path == "/api/routines" -> NotificationFixture.ok(
                        """{"routines":[{"id":"routine-1","name":"Nightly","prompt":"Go","botId":"bot-1","runOn":"maus","enabled":true,""" +
                            """"schedule":{"type":"daily","time":"09:00","weekdays":[0,1,2,3,4,5,6]},"durationMinutes":30,"createdAt":0,"updatedAt":0,"nextRunAt":3600000}],"runs":[]}""",
                    )
                    request.method == "POST" && request.path == "/api/routines/routine-1/run" ->
                        if (runStatus == 200) {
                            NotificationFixture.ok(
                                """{"run":{"id":"run-1","routineId":"routine-1","routineName":"Nightly","botId":"bot-1","runOn":"maus","scheduledFor":0,"status":"running","manual":true,"createdAt":0}}""",
                            )
                        } else {
                            MockResponse().setResponseCode(runStatus).setBody("{}")
                        }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        return requests
    }

    private suspend fun TestScope.actions(fleet: Fleet): WidgetActions {
        val session = liveSession(server, fleet)
        val notifier = GlanceNotifier(context, session.state, session.status, avatarFor = { null }, now = { testScheduler.currentTime })
            .also { it.start(backgroundScope) }
        runCurrent()
        val handler = GlanceActionHandler(context, session, notifier, { GlanceBudget(lineChars = 30, lines = 6) })
        val routines = RoutineCountdownObserver(context, session, RoutineAlarms(context), now = { testScheduler.currentTime })
        return WidgetActions(context, handler, session, routines, feedback) { refreshes++ }
    }

    private fun approvalFleet(requestId: String = REQUEST_ID) = fleet(NotificationFixture.permissionCard(requestId = requestId))

    private fun questionFleet() = fleet(
        NotificationFixture.permissionCard().copy(tool = null, requestType = "question", options = listOf("main", "dev")),
    )

    private fun fleet(card: OptionCard) = Fleet(
        listOf(NotificationFixture.bot(messages = listOf(NotificationFixture.cardMessage(card)))),
        emptyList(),
    )

    private fun request(choice: GlanceActions.Choice, option: String? = null) =
        GlanceActions.Request(choice, BOT_ID, THREAD_ID, REQUEST_ID, option)

    private fun behaviorOf(body: String): String =
        Json.parseToJsonElement(body).jsonObject["behavior"]!!.jsonPrimitive.content

    private companion object {
        const val WIDE = 300
        const val TALL = 200
    }
}
